package com.madmax.player.engine.managers

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.DeviceInfo
import androidx.media3.common.util.UnstableApi
import com.madmax.player.core.dsp.EqHeadroom
import com.madmax.player.core.playback.SleepFade
import com.madmax.player.engine.processors.VolumeFadeProcessor
import com.madmax.player.engine.services.detectActiveOutputDevice
import com.madmax.player.shared.models.ParsedBand
import com.madmax.player.preferences.EqualizerPreferences
import com.madmax.player.preferences.OutputProfilePreferences
import com.madmax.player.preferences.PlaybackPreferences
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Owns the global [VolumeFadeProcessor] and drives it for Direct Volume Control (DVC),
 * play/pause/seek fades and manual ducking.
 *
 * DVC: while active, the system STREAM_MUSIC volume is pinned to its maximum and the app volume
 * (0..100 steps, -60 dB .. +boost dB) is applied as digital gain. Android keeps one system volume
 * per output, so the index DVC replaced is saved per output and each output gets its own back
 * (the one in use at once, any other the next time it is used without DVC). The DVC step is also
 * remembered per output. Switching DVC on, or moving to another output, sets the digital gain
 * first, without smoothing, and raises the system volume only [PIN_DELAY_MS] later, once audio
 * at that gain has reached the output, so nothing plays loud in between. The media session reports itself as a remote playback device with a
 * 0..100 volume range (see `CrossfadePlayerManager.SessionPlayer`), so the hardware volume keys
 * and the system volume panel drive [setVolumeStep] / [adjustVolumeStep] even in the background.
 *
 * All public functions are main-thread unless noted otherwise.
 */
@OptIn(UnstableApi::class)
object PlaybackVolumeManager {

    private const val TAG = "PlaybackVolumeManager"

    /** Gain at volume step 1; step 0 is a hard mute. */
    private const val MIN_DB = -60.0

    /** Volume steps per hardware key press. */
    const val KEY_STEP = 5

    /**
     * Silence kept after a fade-out has reached zero before the player is actually paused, so
     * the audio still queued in the output buffer (already faded) plays out.
     */
    private const val PAUSE_TAIL_MS = 250L

    /** How fast the volume comes back when a sleep timer is stopped during its fade. */
    private const val SLEEP_FADE_CANCEL_MS = 400

    /** Extra wait after the nominal fade length in case the processor never reports back. */
    private const val PAUSE_SAFETY_MS = 1000L

    /** Time for audio at a new DVC gain to pass the output buffer before the system volume goes up. */
    private const val PIN_DELAY_MS = 400L

    /** Remote device info reported to the media session while DVC is active. */
    val dvcDeviceInfo: DeviceInfo = DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE)
        .setMinVolume(0)
        .setMaxVolume(100)
        .build()

    /** Run by MadMaxAudioSink's post-mix chain on every route, right before the native DSP. */
    val processor = VolumeFadeProcessor()

    private val mainHandler = Handler(Looper.getMainLooper())
    private var audioManager: AudioManager? = null
    private var outputCategory: String = OutputProfilePreferences.CATEGORY_SPEAKER

    /** Whether DVC is currently applied (enabled and not bypassed for the current output). */
    @Volatile
    var isDvcActive: Boolean = false
        private set

    /** Step to go back to when the session un-mutes. */
    private var preMuteStep = PlaybackPreferences.DEFAULT_DVC_VOLUME

    /**
     * Called on the main thread whenever the DVC state or volume changed, so the session can
     * tell its controllers (and the system volume UI) about the new device info/volume.
     */
    var onDeviceVolumeStateChanged: (() -> Unit)? = null

    // ---- fade-out bookkeeping ----------------------------------------------------------------- //

    private var pendingAction: (() -> Unit)? = null
    private var pendingFadeId = -1

    private val runPendingAction: Runnable = Runnable {
        val action = pendingAction
        pendingAction = null
        pendingFadeId = -1
        mainHandler.removeCallbacks(safetyRunnable)
        action?.invoke()
        onPaused()
    }

    private val pinRunnable: Runnable = Runnable { pinSystemVolume() }

    private val safetyRunnable: Runnable = Runnable {
        if (pendingAction != null) {
            Log.w(TAG, "Fade-out did not report completion, running the pending action anyway")
            runPendingAction.run()
        }
    }

    // ------------------------------------------------------------------------------------------ //
    // Lifecycle
    // ------------------------------------------------------------------------------------------ //

    fun attach(context: Context) {
        audioManager = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        processor.onFadeFinished = { id -> mainHandler.post { onFadeFinished(id) } }
        processor.setDuckGain(1.0)
        outputCategory = OutputProfileManager.categoryOf(context.detectActiveOutputDevice())
        PlaybackPreferences.currentOutputCategory = outputCategory
        // Older versions kept one saved index for every output; it belongs to this one at best.
        val legacy = PlaybackPreferences.getDvcSavedSystemVolume()
        if (legacy >= 0) {
            if (PlaybackPreferences.getDvcSavedSystemVolumeFor(outputCategory) < 0) {
                PlaybackPreferences.setDvcSavedSystemVolumeFor(outputCategory, legacy)
            }
            PlaybackPreferences.setDvcSavedSystemVolume(-1)
        }
        refreshDvc(seedFromSystem = false)
    }

    /** Restores the system volume if DVC had pinned it and drops every pending action. */
    fun detach() {
        cancelPendingFadeOut()
        mainHandler.removeCallbacks(pinRunnable)
        if (isDvcActive) {
            isDvcActive = false
            restoreSystemVolume(outputCategory)
        }
        processor.setVolumeGain(1.0)
        processor.setDuckGain(1.0)
        processor.requestFade(1.0, 0, PlaybackPreferences.CURVE_LINEAR)
        processor.onFadeFinished = null
        onDeviceVolumeStateChanged = null
        audioManager = null
    }

    fun onOutputDeviceChanged(device: AudioDeviceInfo?) {
        val category = OutputProfileManager.categoryOf(device)
        val changed = category != outputCategory
        outputCategory = category
        PlaybackPreferences.currentOutputCategory = category
        if (changed) {
            // Each output keeps its own DVC step, as Android keeps its own system volume.
            val remembered = PlaybackPreferences.getDvcVolumeFor(category)
            if (remembered >= 0) PlaybackPreferences.setDvcVolume(remembered)
        }
        refreshDvc(seedFromSystem = false, outputChanged = changed)
    }

    /** Forwarded from the service's preference listener for every [PlaybackPreferences.isDvcKey]. */
    fun onPreferenceChanged(key: String?) {
        when (key) {
            PlaybackPreferences.DVC_ENABLED -> refreshDvc(seedFromSystem = PlaybackPreferences.isDvcEnabled())
            PlaybackPreferences.DVC_BLUETOOTH -> refreshDvc(seedFromSystem = false)
            PlaybackPreferences.DVC_VOLUME,
            PlaybackPreferences.DVC_MAX_BOOST_DB -> {
                applyVolumeGain()
                notifyStateChanged()
            }
            PlaybackPreferences.DVC_SMOOTH_EQ,
            PlaybackPreferences.DVC_COMPENSATE_VOLUME,
            PlaybackPreferences.NO_DVC_HEADROOM_DB,
            PlaybackPreferences.NO_DVC_HEADROOM_AUTO -> applyVolumeGain()
            else -> if (isEqGainKey(key) ||
                    key?.startsWith(PlaybackPreferences.NO_DVC_HEADROOM_BYPASS) == true) applyVolumeGain()
        }
    }

    // ------------------------------------------------------------------------------------------ //
    // DVC
    // ------------------------------------------------------------------------------------------ //

    /** Current DVC step, 0..100. */
    fun getVolumeStep(): Int = PlaybackPreferences.getDvcVolume()

    /** Sets the DVC step. Safe to call from any thread. */
    fun setVolumeStep(step: Int) {
        val clamped = step.coerceIn(0, 100)
        if (clamped > 0) preMuteStep = clamped
        PlaybackPreferences.setDvcVolume(clamped)
        PlaybackPreferences.setDvcVolumeFor(outputCategory, clamped)
        applyVolumeGain(clamped)
        mainHandler.post { notifyStateChanged() }
    }

    /** Moves the DVC step by [delta]. Safe to call from any thread. */
    fun adjustVolumeStep(delta: Int) {
        setVolumeStep(getVolumeStep() + delta)
    }

    fun setMuted(muted: Boolean) {
        if (muted) {
            val current = getVolumeStep()
            if (current > 0) preMuteStep = current
            setVolumeStep(0)
        } else if (getVolumeStep() == 0) {
            setVolumeStep(preMuteStep.coerceAtLeast(1))
        }
    }

    /** Maps a 0..100 step to linear gain: 0 = mute, 1..100 = -60 dB .. +boost dB, linear in dB. */
    fun stepToLinear(step: Int, boostDb: Float = PlaybackPreferences.getDvcMaxBoostDb()): Double {
        if (step <= 0) return 0.0
        val db = MIN_DB + (boostDb.toDouble() - MIN_DB) * (step.coerceAtMost(100) / 100.0)
        return 10.0.pow(db / 20.0)
    }

    private fun shouldDvcBeActive(): Boolean {
        if (!PlaybackPreferences.isDvcEnabled()) return false
        if (outputCategory == OutputProfilePreferences.CATEGORY_BLUETOOTH &&
                !PlaybackPreferences.isDvcBluetoothEnabled()) return false
        return true
    }

    private fun refreshDvc(seedFromSystem: Boolean, outputChanged: Boolean = false) {
        val shouldBeActive = shouldDvcBeActive()
        val am = audioManager

        if (shouldBeActive) {
            val turningOn = !isDvcActive
            if (am != null && (turningOn || outputChanged)) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
                // Remember this output's own volume before DVC takes it over.
                if (PlaybackPreferences.getDvcSavedSystemVolumeFor(outputCategory) < 0) {
                    PlaybackPreferences.setDvcSavedSystemVolumeFor(outputCategory, current)
                }
                if (turningOn && seedFromSystem && max > 0) {
                    // Start roughly where the user was, instead of blasting at the old DVC level.
                    val step = (current * 100f / max).roundToInt()
                    PlaybackPreferences.setDvcVolume(step)
                    PlaybackPreferences.setDvcVolumeFor(outputCategory, step)
                }
            }
            isDvcActive = true
            mainHandler.removeCallbacks(pinRunnable)
            if (turningOn || outputChanged) {
                // Gain first, at once; the system volume follows once that gain is audible.
                applyVolumeGain(snap = true)
                mainHandler.postDelayed(pinRunnable, PIN_DELAY_MS)
            } else {
                applyVolumeGain()
                pinSystemVolume()
            }
        } else {
            mainHandler.removeCallbacks(pinRunnable)
            isDvcActive = false
            // Gives this output back the volume DVC replaced, if DVC ever pinned it. Outputs not
            // in use keep theirs saved until they are used again.
            restoreSystemVolume(outputCategory)
            applyVolumeGain()
        }
        notifyStateChanged()
    }

    /** Raises the system volume to its maximum while DVC drives the level. */
    private fun pinSystemVolume() {
        if (!isDvcActive) return
        val am = audioManager ?: return
        setStreamVolumeSafely(am, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
    }

    /**
     * The largest boost the active EQ adds, in dB: the graphic layout in use, or the enabled
     * parametric bands that can boost (peaking and shelves), plus preamp and tone.
     */
    fun eqBoostDb(): Double {
        val gains = if (EqualizerPreferences.isParametricEqMode()) {
            val raw = EqualizerPreferences.getPeqBandsRaw()
            val bands = if (raw == null) emptyList() else EqualizerManager.bandsForEngine(EqualizerManager.parsePeqBands(raw))
            FloatArray(bands.size) { i ->
                when (bands[i].type) {
                    ParsedBand.TYPE_PEAKING, ParsedBand.TYPE_LOW_SHELF, ParsedBand.TYPE_HIGH_SHELF -> bands[i].gain
                    else -> 0f
                }
            }
        } else {
            EqualizerPreferences.getActiveGraphicBandGains()
        }
        return EqHeadroom.maxBoostDb(
                EqualizerPreferences.isEqEnabled(),
                EqualizerPreferences.getPreampDb(),
                gains,
                EqualizerPreferences.getBassDb(),
                EqualizerPreferences.getTrebleDb())
    }

    /** The no-DVC headroom gain for the output in use, fixed or automatic. */
    fun noDvcHeadroomLinear(): Double = EqHeadroom.noDvcHeadroomLinear(
            dvcActive = false,
            eqEnabled = EqualizerPreferences.isEqEnabled(),
            bypass = PlaybackPreferences.isNoDvcHeadroomBypass(),
            headroomDb = PlaybackPreferences.getNoDvcHeadroomDb(),
            auto = PlaybackPreferences.isNoDvcHeadroomAuto(),
            boostDb = if (PlaybackPreferences.isNoDvcHeadroomAuto()) eqBoostDb() else 0.0,
            toneOrPreampActive = EqualizerPreferences.getBassDb() != 0f ||
                    EqualizerPreferences.getTrebleDb() != 0f ||
                    EqualizerPreferences.getPreampDb() != 0f)

    private fun applyVolumeGain(step: Int = getVolumeStep(), snap: Boolean = false) {
        val gain = if (!isDvcActive) noDvcHeadroomLinear() else dvcGain(step)
        if (snap) processor.snapVolumeGain(gain) else processor.setVolumeGain(gain)
    }

    private fun dvcGain(step: Int): Double {
        var gain = stepToLinear(step)
        if (gain > 0.0 && PlaybackPreferences.isDvcCompensateVolume() &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            // Android 15+ firmware DVC attenuation compensation (+6.0 dB, protected by limiter).
            gain *= 10.0.pow(ANDROID15_DVC_COMPENSATE_DB / 20.0)
        }
        if (gain > 0.0 && PlaybackPreferences.isDvcSmoothEq()) {
            // Smooth EQ At High Volume: give EQ boosts their headroom back near the top.
            val reduction = EqHeadroom.reductionDb(20.0 * log10(gain), eqBoostDb())
            if (reduction > 0.0) gain *= 10.0.pow(-reduction / 20.0)
        }
        return gain
    }

    private val ANDROID15_DVC_COMPENSATE_DB = 6.0

    /** EQ settings that change how much the EQ can boost (see [applyVolumeGain]). */
    private fun isEqGainKey(key: String?): Boolean {
        if (key == null) return false
        return key == EqualizerPreferences.EQ_ENABLED || key == EqualizerPreferences.PREAMP_DB ||
                key == EqualizerPreferences.BASS_DB || key == EqualizerPreferences.TREBLE_DB ||
                key == EqualizerPreferences.EQ_MODE || key == EqualizerPreferences.PEQ_BANDS_RAW ||
                key == EqualizerPreferences.GRAPHIC_BAND_COUNT ||
                key.startsWith(EqualizerPreferences.GRAPHIC_GAINS_KEY_PREFIX) ||
                key.startsWith(EqualizerPreferences.EQ_BAND_KEY_PREFIX)
    }

    /** Puts back [category]'s system volume if DVC saved it; it then counts as given back. */
    private fun restoreSystemVolume(category: String) {
        val saved = PlaybackPreferences.getDvcSavedSystemVolumeFor(category)
        val am = audioManager ?: return
        if (saved < 0) return
        setStreamVolumeSafely(am, saved)
        PlaybackPreferences.setDvcSavedSystemVolumeFor(category, -1)
    }

    private fun setStreamVolumeSafely(am: AudioManager, index: Int) {
        try {
            am.setStreamVolume(AudioManager.STREAM_MUSIC, index, 0)
        } catch (e: SecurityException) {
            // Do Not Disturb or a fixed-volume device can refuse the change.
            Log.w(TAG, "Could not set STREAM_MUSIC volume", e)
        }
    }

    private fun notifyStateChanged() {
        onDeviceVolumeStateChanged?.invoke()
    }

    // ------------------------------------------------------------------------------------------ //
    // Ducking
    // ------------------------------------------------------------------------------------------ //

    /** Sets the manual ducking level (1.0 = not ducked). */
    fun setDuck(linear: Double) {
        processor.setDuckGain(linear)
    }

    // ------------------------------------------------------------------------------------------ //
    // Fades
    // ------------------------------------------------------------------------------------------ //

    /**
     * Fades in with the play/resume length. With [fromSilence] the ramp starts at zero and only
     * begins with the first audible frame; otherwise it continues from the current level (used
     * when a pending fade-out is cancelled). A zero length jumps straight to full level, which also
     * recovers from a finished fade-out.
     */
    fun fadeIn(fromSilence: Boolean) {
        val ms = PlaybackPreferences.getFadeInDuration()
        if (ms <= 0) {
            processor.requestFade(1.0, 0, PlaybackPreferences.CURVE_LINEAR)
        } else if (fromSilence) {
            processor.requestFade(1.0, ms, PlaybackPreferences.getFadeCurve(), startGain = 0.0, waitForSignal = true)
        } else {
            processor.requestFade(1.0, ms, PlaybackPreferences.getFadeCurve())
        }
    }

    /** Fade-in after a seek, if enabled and no faded pause is in progress. */
    fun onSeek() {
        if (pendingAction != null) return
        val ms = PlaybackPreferences.getSeekFadeDuration()
        if (ms <= 0) return
        // The seek dip replaces a running sleep fade; the timer's next tick restarts it.
        if (isSleepFading) {
            isSleepFading = false
            sleepFadeRestart = true
        }
        processor.requestFade(1.0, ms, PlaybackPreferences.getFadeCurve(), startGain = 0.0, waitForSignal = true)
    }

    /**
     * Called whenever the active player starts (or resumes) playing, whoever asked for it.
     * Cancels a pending faded pause and fades in.
     */
    fun onPlaybackStarted() {
        cancelPendingFadeOut()
        restoreAfterPause = false
        // Resumed during a sleep fade: the timer's next tick restarts the fade at the level
        // it would have reached by now (SleepFade.restartGain).
        if (isSleepFading) {
            isSleepFading = false
            sleepFadeRestart = true
        }
        fadeIn(fromSilence = true)
    }

    // ------------------------------------------------------------------------------------------ //
    // Sleep timer fade-out
    // ------------------------------------------------------------------------------------------ //

    /** True while the sleep timer's fade to silence is running. Main thread. */
    var isSleepFading: Boolean = false
        private set

    /** A sleep fade was interrupted (resume, seek); the next start begins mid-level. */
    private var sleepFadeRestart = false

    /** Set when the timer ran out during a faded pause: restore the level once it has paused. */
    private var restoreAfterPause = false

    /**
     * Fades to silence over [remainingMs], ending as the sleep timer runs out. Not while a
     * faded pause/stop is running (that fade already goes to silence and owns the completion).
     */
    fun startSleepFade(remainingMs: Long, windowMs: Long) {
        if (pendingAction != null) return
        isSleepFading = true
        val start = if (sleepFadeRestart) SleepFade.restartGain(remainingMs, windowMs) else Double.NaN
        sleepFadeRestart = false
        processor.requestFade(0.0, remainingMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt(),
                PlaybackPreferences.getFadeCurve(), startGain = start)
    }

    /** The timer was stopped, or the fade turned off, during the fade: bring the volume back. */
    fun cancelSleepFade() {
        sleepFadeRestart = false
        if (!isSleepFading) return
        isSleepFading = false
        // A faded pause in progress keeps going down; the next play fades in anyway.
        if (pendingAction != null) return
        processor.requestFade(1.0, SLEEP_FADE_CANCEL_MS, PlaybackPreferences.CURVE_LINEAR)
    }

    /**
     * The timer ran out and its pause/stop has been asked for (through the media controller, so
     * it lands a moment later). Once the player has really paused ([onPaused]) the level goes
     * back to full, so a resume that skips [onPlaybackStarted] (audio focus regained, output
     * reconnect, headset) is not silent. The processor applies it with the next audio, which
     * only flows again after a resume: no burst.
     */
    fun endSleepFade() {
        isSleepFading = false
        sleepFadeRestart = false
        restoreAfterPause = true
    }

    /** Called once the player has paused (faded or not). */
    fun onPaused() {
        if (restoreAfterPause) {
            restoreAfterPause = false
            processor.requestFade(1.0, 0, PlaybackPreferences.CURVE_LINEAR)
        }
    }

    /**
     * Fades out with the pause/stop length, then runs [action] (the real pause or stop).
     * Runs [action] immediately when fades are off. A second call while one is pending only
     * replaces the action.
     */
    fun fadeOutThen(action: () -> Unit) {
        val ms = PlaybackPreferences.getFadeOutDuration()
        if (ms <= 0) {
            cancelPendingFadeOut()
            action()
            onPaused()
            return
        }
        val alreadyFading = pendingAction != null
        pendingAction = action
        if (alreadyFading) return

        pendingFadeId = processor.requestFade(0.0, ms, PlaybackPreferences.getFadeCurve())
        mainHandler.removeCallbacks(safetyRunnable)
        mainHandler.postDelayed(safetyRunnable, ms + PAUSE_TAIL_MS + PAUSE_SAFETY_MS)
    }

    /** True while a fade-out is running before a pause/stop. */
    fun isFadeOutPending(): Boolean = pendingAction != null

    /**
     * Drops a pending faded pause/stop without running it.
     *
     * @return true if one was pending. The output may be partially faded; call [fadeIn] to recover.
     */
    fun cancelPendingFadeOut(): Boolean {
        val wasPending = pendingAction != null
        pendingAction = null
        pendingFadeId = -1
        mainHandler.removeCallbacks(runPendingAction)
        mainHandler.removeCallbacks(safetyRunnable)
        return wasPending
    }

    private fun onFadeFinished(id: Int) {
        if (pendingAction != null && id == pendingFadeId) {
            mainHandler.removeCallbacks(runPendingAction)
            mainHandler.postDelayed(runPendingAction, PAUSE_TAIL_MS)
        }
    }
}
