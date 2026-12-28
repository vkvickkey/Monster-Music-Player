package com.madmax.player.engine.audio

import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import com.madmax.player.engine.audio.SharedAudioMixer.Companion.BLOCK_FRAMES
import com.madmax.player.engine.output.BitPerfectRules
import com.madmax.player.engine.output.OutputPolicy
import com.madmax.player.engine.output.PcmQuantizer
import com.madmax.player.engine.usb.UsbDacManager
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.PlaybackPreferences
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Pulls decoded audio from the [VirtualAudioSink] of each ExoPlayer, brings every source to a
 * common format (sample rate, channel layout), applies the crossfade gains, sums the sources and
 * pushes the result to the one real [MadMaxAudioSink].
 *
 * Threading: the mixer thread is the **only** thread that ever touches [hardwareSink]. The
 * virtual sinks only change thread-safe state and post whatever the hardware needs to hear
 * (play, pause, parameters) to this thread. Calling a `DefaultAudioSink` from two threads at once
 * is what used to null out its `AudioOutput` in the middle of a write.
 *
 * Output format: when the hardware is idle (first track, after a seek, after a stop) it adopts
 * the sample rate and channel count of the track that is about to play. During a crossfade it is
 * never reconfigured, because reconfiguring a native stream cuts what is still buffered; the
 * incoming track is converted on the fly instead. When gapless playback moves on to a track that
 * wants a different hardware rate (Follow Track, [AudioPreferences.isGaplessRateSwitchEnabled]),
 * the old track is played out first and the hardware is then reopened at the new rate, trading
 * a short gap for no resampling. The sample encoding is float when hi-res output is on or a USB
 * DAC is in use (the USB driver does its own exact integer conversion), 16-bit otherwise.
 */
@UnstableApi
class SharedAudioMixer(
        val hardwareSink: MadMaxAudioSink,
        val floatOutput: Boolean = AudioPreferences.isHiresOutputEnabled(),
        /**
         * Chooses the hardware sample rate and handles bit-perfect mode. When null the hardware
         * simply follows the first track's rate, which was the behaviour before output policies.
         */
        val outputPolicy: OutputPolicy? = null
) {
    private val TAG = "SharedAudioMixer"

    /** Float from decoder to output right now; see [MixerFormat]. Read at each hardware configure. */
    val wantsFloat: Boolean
        get() = MixerFormat.wantsFloat(floatOutput, UsbDacManager.isActive,
                AudioPreferences.isDirectOutputSelected(), AudioPreferences.isBitPerfectEnabled())

    var sinkA: VirtualAudioSink? = null
    var sinkB: VirtualAudioSink? = null

    /**
     * Called on the mixer thread with the sink and the token of its gain envelope whenever an
     * envelope has finished (or its source drained while it was fading out).
     */
    @Volatile
    var onCrossfadeComplete: ((VirtualAudioSink, Int) -> Unit)? = null

    @Volatile
    var targetSampleRate: Int = 0
        private set

    private val running = AtomicBoolean(false)
    private var thread: HandlerThread? = null

    @Volatile
    private var handler: Handler? = null

    // ---------------------------------------------------------------------------------------------
    // State below is owned by the mixer thread
    // ---------------------------------------------------------------------------------------------

    private val sources = ArrayList<Source>(2)

    private var hwConfigured = false
    private var cfgRate = 0
    private var cfgChannels = 0
    private var outRate = 0
    private var outChannels = 0

    /**
     * The resampler engine really converting right now (AudioInfoLabels.RESAMPLER_*), or -1 when
     * no conversion runs. It can differ from the setting when the chosen engine could not start.
     */
    @Volatile
    var resamplerEngineInUse: Int = -1
        private set

    /**
     * Builds the built-in resampler's filter table for a track at [srcRate] ahead of time, so the
     * mixer thread doesn't stall on it when the track starts. Called from the player's thread when
     * a track's format arrives; converts to the rate the output is open at now.
     */
    fun prewarmResampler(srcRate: Int, srcChannels: Int = 2) {
        resamplerHandoff.collect()
        val out = hardwareSampleRate
        if (out <= 0 || srcRate <= 0 || srcRate == out) return
        val chosen = AudioPreferences.getResamplerType()
        if (NativeResampler.effectiveType(chosen) == AudioPreferences.RESAMPLER_TYPE_BUILT_IN) {
            NativeResampler.prewarm(AudioPreferences.RESAMPLER_TYPE_BUILT_IN, srcRate, out,
                    AudioPreferences.getResamplerQuality(), AudioPreferences.getResamplerCutoff())
            return
        }
        // SoX and SWR have no shared table to warm: build the whole resampler here instead, for
        // the mixer to take at the track change ([ResamplerHandoff]). The version is read before
        // the settings, so a change made meanwhile makes the key stale and the mixer builds its own.
        if (srcChannels <= 0) return
        val key = ResamplerHandoff.Key(srcRate, out, hardwareChannelsFor(srcChannels), AudioPreferences.resamplerVersion)
        resamplerHandoff.offer(key) {
            NativeResampler(srcRate, out, key.channels,
                    AudioPreferences.getResamplerQuality(),
                    AudioPreferences.getResamplerCutoff(),
                    chosen,
                    AudioPreferences.getResamplerPhase())
        }
    }

    /** SoX/SWR resamplers built and freed off the mixer thread; see [prewarmResampler]. */
    private val resamplerHandoff = ResamplerHandoff<NativeResampler> { it.release() }

    /** Rate the hardware is open at, or 0 when it isn't configured. Readable from any thread. */
    @Volatile
    var hardwareSampleRate: Int = 0
        private set

    /** True while the [outputPolicy] has a bit-perfect stream open: no gain, no soft clip. */
    private var bitPerfect = false

    /** Bits per sample of the track the open configuration was decided for (0 = unknown). */
    private var cfgBits = 0

    /** Bits of the track about to open the hardware; set right before [configureHardware]. */
    private var nextBits = 0
    /** Source channel count (before forced downmix) of the track about to open the hardware. */
    private var nextSourceChannels = 0

    /** Last time [OutputPolicy.bitPerfectStale] was asked; it reads preferences, so not every cycle. */
    private var staleCheckMs = 0L

    /** Whether the hardware is open with float samples (otherwise 16-bit). */
    private var writeFloat = floatOutput
    private var cfgFloat = floatOutput
    /** What the open hardware really gets: float unless bit-perfect is actually engaged. */
    private var cfgWriteFloat = floatOutput

    /** Presentation time at which the current hardware configuration started. */
    private var timelineBaseUs = 0L

    /** Source whose next track waits for the hardware to reopen at [rateSwitchRate]. */
    private var rateSwitchSource: Source? = null
    private var rateSwitchRate = 0
    private var rateSwitchChannels = 0
    private var rateSwitchBits = 0
    private var drainStartMs = 0L

    private var mixBuf = FloatArray(0)
    private var outBuf: ByteBuffer = ByteBuffer.allocateDirect(0)
    private var pending = false
    private var pendingPtsUs = 0L
    private var timelineFrames = 0L
    private var failures = 0

    private enum class FadeCurve { EQUAL_POWER_IN, EQUAL_POWER_OUT, LINEAR, S_CURVE }

    /**
     * The gain ramp of a single source. Every source owns one, so ramps never depend on each
     * other and one of them can be restarted while the other keeps running.
     */
    private class GainEnvelope {
        var active = false
        var waitForFirstFrame = false
        var startGain = 1f
        var targetGain = 1f
        var currentGain = 1f
        var doneFrames = 0L
        var totalFrames = 1L
        var curve = FadeCurve.LINEAR
        var muteOnComplete = false
        var token = 0

        /** Ramp length, converted to [totalFrames] once the ramp is allowed to start. */
        var durationMs = 0L

        /** Source whose first frame releases the wait; the envelope's own source when null. */
        var gate: Source? = null

        /** Whether finishing reports to [SharedAudioMixer.onCrossfadeComplete]. */
        var notify = true

        fun configure(
                start: Float,
                target: Float,
                curve: FadeCurve,
                durationMs: Long,
                waitForFirstFrame: Boolean,
                muteOnComplete: Boolean,
                gate: Source?,
                notify: Boolean
        ) {
            this.startGain = start
            this.targetGain = target
            this.currentGain = start
            this.curve = curve
            this.durationMs = durationMs
            this.waitForFirstFrame = waitForFirstFrame
            this.muteOnComplete = muteOnComplete
            this.gate = gate
            this.notify = notify
            this.doneFrames = 0L
            this.totalFrames = 1L
            this.active = true
        }

        /** Gain after [done] of [totalFrames] frames of the ramp. */
        fun gainAt(done: Long): Float {
            if (done >= totalFrames) return targetGain
            val t = done.toDouble() / totalFrames
            val delta = targetGain - startGain
            return when (curve) {
                FadeCurve.EQUAL_POWER_IN -> startGain + delta * sin(t * PI / 2).toFloat()
                FadeCurve.EQUAL_POWER_OUT -> startGain + delta * (1.0 - cos(t * PI / 2)).toFloat()
                FadeCurve.LINEAR -> startGain + delta * t.toFloat()
                FadeCurve.S_CURVE -> startGain + delta * (t * t * (3 - 2 * t)).toFloat()
            }
        }
    }

    private val loop = object : Runnable {
        override fun run() {
            if (!running.get()) return
            val delay = try {
                cycle()
            } catch (t: Throwable) {
                Log.e(TAG, "Mixer cycle failed", t)
                ERROR_RETRY_MS
            }
            schedule(delay)
        }
    }

    fun start() {
        if (running.getAndSet(true)) return

        sinkA?.let { sources.add(Source(it, resamplerHandoff)) }
        sinkB?.let { sources.add(Source(it, resamplerHandoff)) }

        val t = HandlerThread("MadMax-AudioMixer", Process.THREAD_PRIORITY_URGENT_AUDIO)
        t.start()
        thread = t
        handler = Handler(t.looper)
        schedule(0)
        Log.i(TAG, "SharedAudioMixer thread started (float output: $floatOutput)")
    }

    /** Stops the thread and releases the hardware sink on it. */
    fun stop() {
        if (!running.getAndSet(false)) return
        val h = handler
        val t = thread
        handler = null
        thread = null
        h?.removeCallbacksAndMessages(null)
        h?.post {
            for (s in sources) s.release()
            resamplerHandoff.clear()
            try {
                hardwareSink.release()
            } catch (e: Exception) {
                Log.e(TAG, "Hardware sink release failed", e)
            }
            guarded("outputPolicy.release") { outputPolicy?.release() }
        }
        t?.quitSafely()
        try {
            t?.join(2000)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        Log.i(TAG, "SharedAudioMixer thread stopped")
    }

    // ---------------------------------------------------------------------------------------------
    // Public control, callable from any thread
    // ---------------------------------------------------------------------------------------------

    /**
     * Starts fading [outgoing] out and [incoming] in. Both ramps begin on the first frame
     * [incoming] delivers, so a slow-to-start decoder never makes the outgoing track dip.
     * [durationMs] must not exceed what is left of [outgoing]. The [token] is handed back through
     * [onCrossfadeComplete] so stale completions can be told apart.
     */
    fun beginCrossfade(outgoing: VirtualAudioSink, incoming: VirtualAudioSink, durationMs: Long, token: Int) {
        post {
            val out = sourceOf(outgoing)
            val inn = sourceOf(incoming)
            if (out == null || inn == null) return@post
            val duration = durationMs.coerceAtLeast(1)

            out.envelope.configure(
                    start = out.effectiveGain(), target = 0f, curve = crossfadeCurve(fadeIn = false),
                    durationMs = duration, waitForFirstFrame = true, muteOnComplete = true,
                    gate = inn, notify = true)
            out.envelope.token = token

            inn.envelope.configure(
                    start = 0f, target = 1f, curve = crossfadeCurve(fadeIn = true),
                    durationMs = duration, waitForFirstFrame = true, muteOnComplete = false,
                    gate = null, notify = true)
            inn.envelope.token = token
            schedule(0)
        }
    }

    /** The crossfade curve chosen in settings ([PlaybackPreferences.getCrossfadeCurve]). */
    private fun crossfadeCurve(fadeIn: Boolean): FadeCurve = when (PlaybackPreferences.getCrossfadeCurve()) {
        PlaybackPreferences.CURVE_LINEAR -> FadeCurve.LINEAR
        PlaybackPreferences.CURVE_S_CURVE -> FadeCurve.S_CURVE
        else -> if (fadeIn) FadeCurve.EQUAL_POWER_IN else FadeCurve.EQUAL_POWER_OUT
    }

    /**
     * Restarts only the fade-in of [incoming], for when it was switched to another track while
     * the crossfade was running. The fade-out of the other source is left alone.
     */
    fun retargetIncoming(incoming: VirtualAudioSink, durationMs: Long) {
        post {
            val inn = sourceOf(incoming) ?: return@post
            val token = inn.envelope.token
            inn.envelope.configure(
                    start = 0f, target = 1f, curve = crossfadeCurve(fadeIn = true),
                    durationMs = durationMs.coerceAtLeast(1), waitForFirstFrame = true,
                    muteOnComplete = false, gate = null, notify = true)
            inn.envelope.token = token
            schedule(0)
        }
    }

    /**
     * Ramps [outgoing] from wherever it is down to silence in [microFadeMs] and mutes it, so an
     * aborted crossfade does not end in a click. [onCrossfadeComplete] is only called for it
     * when [notify] is true.
     */
    fun abortOutgoing(outgoing: VirtualAudioSink, microFadeMs: Long = 50L, notify: Boolean = false) {
        post {
            val out = sourceOf(outgoing) ?: return@post
            val token = out.envelope.token
            out.envelope.configure(
                    start = out.effectiveGain(), target = 0f, curve = FadeCurve.LINEAR,
                    durationMs = microFadeMs.coerceAtLeast(1), waitForFirstFrame = false,
                    muteOnComplete = true, gate = null, notify = notify)
            out.envelope.token = token
            out.envelope.totalFrames = framesFor(out.envelope.durationMs)
            schedule(0)
        }
    }

    fun wake() {
        schedule(0)
    }

    fun setTargetSampleRate(rate: Int) {
        post {
            if (targetSampleRate != rate) {
                targetSampleRate = rate
                if (hwConfigured) {
                    if (rate > 0) {
                        if (cfgRate != rate) hardwareFlush()
                    } else {
                        val primary = sources.firstOrNull {
                            it.envelope.active && it.envelope.muteOnComplete && it.sink.isActive && it.sink.hasQueuedData()
                        } ?: sources.firstOrNull { it.sink.isActive && it.sink.hasQueuedData() }

                        if (primary != null) {
                            val format = primary.sink.peekFormat()
                            if (format >= 0 && cfgRate != (format shr 8).toInt()) {
                                hardwareFlush()
                            }
                        } else {
                            hardwareFlush()
                        }
                    }
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // Hooks used by the virtual sinks
    // ---------------------------------------------------------------------------------------------

    // Unconditional on purpose: MadMaxAudioSink.requestImmediatePause() mutes the native stream
    // from the main thread and only play() lifts that mute.
    fun onSinkPlay() {
        post {
            guarded("play") { hardwareSink.play() }
            schedule(0)
        }
    }

    fun onSinkPause() {
        post { pauseHardwareIfIdle() }
    }

    fun onPlaybackParameters(parameters: PlaybackParameters) {
        post { guarded("setPlaybackParameters") { hardwareSink.playbackParameters = parameters } }
    }

    fun onSkipSilence(enabled: Boolean) {
        post { guarded("setSkipSilenceEnabled") { hardwareSink.skipSilenceEnabled = enabled } }
    }

    fun onAudioAttributes(attributes: AudioAttributes) {
        post { guarded("setAudioAttributes") { hardwareSink.audioAttributes = attributes } }
    }

    // ---------------------------------------------------------------------------------------------
    // Mixer thread
    // ---------------------------------------------------------------------------------------------

    private fun post(block: () -> Unit) {
        handler?.post {
            if (running.get()) block()
        }
    }

    private fun schedule(delayMs: Long) {
        val h = handler ?: return
        // Remove-then-post keeps a single pending loop even when wake() races the loop itself.
        h.removeCallbacks(loop)
        if (delayMs <= 0) h.post(loop) else h.postDelayed(loop, delayMs)
    }

    private inline fun guarded(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.e(TAG, "Hardware sink $what failed", e)
        }
    }

    private fun sourceOf(sink: VirtualAudioSink): Source? = sources.firstOrNull { it.sink === sink }

    /** Index loop: `sources.none { }` makes an Iterator object, and this runs every cycle. */
    private fun anySourceActive(): Boolean {
        for (i in sources.indices) if (sources[i].sink.isActive) return true
        return false
    }

    private fun pauseHardwareIfIdle() {
        if (!anySourceActive()) {
            guarded("pause") { hardwareSink.pause() }
        }
    }

    /** @return milliseconds until the next cycle. */
    private fun cycle(): Long {
        for (i in sources.indices) {
            val s = sources[i]
            syncFlush(s, s.sink.flushGeneration)
        }

        settleEnvelopes()

        // Before the pending write: a USB stream on a rate the DAC refused never takes it.
        if (hwConfigured && rateSwitchSource == null) {
            val now = SystemClock.uptimeMillis()
            if (now - staleCheckMs >= STALE_CHECK_MS) {
                staleCheckMs = now
                if (outputPolicy?.bitPerfectStale() == true) reopenForPolicy()
            }
        }

        if (pending) {
            return when {
                pushPending() -> 0L
                failures > 0 -> ERROR_RETRY_MS
                !anySourceActive() -> IDLE_MS
                else -> BUSY_RETRY_MS
            }
        }

        if (!anySourceActive()) return IDLE_MS

        rateSwitchSource?.let { switching ->
            if (sources.any { it !== switching && it.sink.isActive && (it.readyFrames > 0 || it.sink.hasQueuedData()) }) {
                // Another source started (a crossfade): convert on the fly as before.
                cancelRateSwitch()
            } else if (hwConfigured && sources.all { it.readyFrames == 0 }) {
                // Everything of the old track has been handed to the hardware; wait until it has
                // been heard, then reopen at the new rate.
                if (!hardwareDrained()) return DRAIN_POLL_MS
                finishRateSwitch(switching)
            }
        }

        if (!hwConfigured) {
            val primary = sources.firstOrNull {
                it.envelope.active && it.envelope.muteOnComplete && it.sink.isActive && it.sink.hasQueuedData()
            } ?: sources.firstOrNull { it.sink.isActive && it.sink.hasQueuedData() }
            ?: return STARVED_MS
            val format = primary.sink.peekFormat()
            val formatRate = (format shr 8).toInt()
            val formatChannels = (format and 0xFF).toInt()
            nextBits = primary.sink.peekBits()
            nextSourceChannels = formatChannels
            if (format < 0 || !configureHardware(hardwareRateFor(formatRate), hardwareChannelsFor(formatChannels))) {
                return STARVED_MS
            }
        }

        drainEndedSources()

        for (i in sources.indices) {
            val s = sources[i]
            if (s.sink.isActive) fill(s)
        }

        armEnvelopes()

        return if (mixBlock()) 0L else STARVED_MS
    }

    /**
     * Reacts to a flush of [s]. The hardware may only be flushed when the other source is not
     * audible, otherwise the pre-roll of the next track would cut the current one off.
     */
    private fun syncFlush(s: Source, generation: Int) {
        if (generation == s.seenGeneration) return
        s.seenGeneration = generation
        s.reset()
        if (rateSwitchSource === s) rateSwitchSource = null

        // A fade-in that was already running belongs to the track that was just flushed away;
        // whatever plays next fades in from silence again.
        val env = s.envelope
        // A running crossfade fade-in (whatever its curve): it rises from silence to unity.
        if (env.active && env.startGain == 0f && env.targetGain == 1f && !env.waitForFirstFrame) {
            env.waitForFirstFrame = true
            env.doneFrames = 0L
            env.currentGain = env.startGain
        }

        val other = sources.firstOrNull { it !== s }
        if (other == null || !other.sink.isActive) {
            hardwareFlush()
        }
    }

    private fun hardwareFlush() {
        pending = false
        failures = 0
        timelineFrames = 0L
        timelineBaseUs = 0L
        hwConfigured = false
        rateSwitchSource = null
        for (s in sources) s.reset()
        guarded("flush") { hardwareSink.flush() }
    }

    /**
     * The rate to open the hardware at for a source decoded at [sourceRate]: an explicit
     * [targetSampleRate] wins, then the [outputPolicy], otherwise the source rate itself.
     */
    private fun hardwareRateFor(sourceRate: Int): Int {
        if (targetSampleRate > 0) return targetSampleRate
        val policy = outputPolicy ?: return sourceRate
        return try {
            policy.resolveRate(sourceRate)
        } catch (e: Exception) {
            Log.e(TAG, "Output policy failed, following the source rate", e)
            sourceRate
        }
    }

    /**
     * The output channel count for a source with [channels]. With "force stereo downmix" on, a
     * surround track is mixed down to stereo here, by the mixer's ITU matrix, so every output
     * route gets it (it used to be a Media3 processor that only the AudioTrack route ran).
     */
    private fun hardwareChannelsFor(channels: Int): Int =
            MixerFormat.outputChannels(channels, AudioPreferences.isStereoDownmixForced())

    private fun configureHardware(rate: Int, channels: Int): Boolean {
        if (rate <= 0 || channels <= 0) return false
        val policyChanged = outputPolicy?.needsReconfigure() == true ||
                (bitPerfect && BitPerfectRules.isDeep(nextBits) != BitPerfectRules.isDeep(cfgBits))
        // The USB driver converts float to the DAC's own 16/24/32-bit format exactly, so it
        // always gets float: a 16-bit hand-over would cut 24-bit tracks down to 16 bits.
        val wantFloat = wantsFloat
        if (rate != cfgRate || channels != cfgChannels || wantFloat != cfgFloat || policyChanged) {
            // Must run before the sink opens its stream: the platform applies a preferred
            // (bit-perfect) mixer only to streams created after it was set.
            bitPerfect = try {
                val srcCh = if (nextSourceChannels > 0) nextSourceChannels else channels
                outputPolicy?.onHardwareConfigure(rate, channels, wantFloat, nextBits, srcCh) ?: false
            } catch (e: Exception) {
                Log.e(TAG, "Output policy configure failed", e)
                false
            }
            // Integer only for a bit-perfect stream that really opened. When bit-perfect was
            // asked for but the output refused it, MadMax's DSP runs again, and it works on float.
            val writeAsFloat = wantFloat || !bitPerfect
            val format = Format.Builder()
                .setSampleMimeType(MimeTypes.AUDIO_RAW)
                .setPcmEncoding(if (writeAsFloat) C.ENCODING_PCM_FLOAT else C.ENCODING_PCM_16BIT)
                .setSampleRate(rate)
                .setChannelCount(channels)
                .build()
            try {
                hardwareSink.configure(
                    androidx.media3.exoplayer.audio.AudioSink.AudioSinkConfig.Builder(format).build()
                )
            } catch (e: Exception) {
                Log.e(TAG, "Hardware sink rejected ${rate}Hz/${channels}ch", e)
                cfgRate = 0
                cfgChannels = 0
                hardwareSampleRate = 0
                if (bitPerfect) {
                    guarded("outputPolicy.release") { outputPolicy?.release() }
                    bitPerfect = false
                }
                return false
            }
            cfgRate = rate
            cfgChannels = channels
            cfgBits = nextBits
            cfgFloat = wantFloat
            cfgWriteFloat = writeAsFloat
            hardwareSampleRate = rate
            Log.i(TAG, "Hardware configured: ${rate}Hz, ${channels}ch, ${if (writeAsFloat) "float" else "16-bit"}" +
                    if (bitPerfect) ", bit-perfect" else "")
        }

        writeFloat = cfgWriteFloat
        outRate = rate
        outChannels = channels
        if (mixBuf.size < BLOCK_FRAMES * channels) mixBuf = FloatArray(BLOCK_FRAMES * channels)
        val bytes = BLOCK_FRAMES * channels * if (writeFloat) 4 else 2
        if (outBuf.capacity() < bytes) outBuf = ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN)
        hwConfigured = true
        return true
    }

    private fun fill(s: Source) {
        if (s.holding) return
        var reads = 0
        while (s.readyFrames < BLOCK_FRAMES && reads++ < MAX_READS_PER_CYCLE) {
            val frames = s.sink.read(s.block, READ_FRAMES)
            if (frames <= 0) return
            if (s.block.generation != s.seenGeneration) {
                // A flush landed between the cycle start and this read.
                syncFlush(s, s.block.generation)
                nextBits = s.block.bits
                nextSourceChannels = s.block.channels
                if (!hwConfigured && !configureHardware(hardwareRateFor(s.block.sampleRate), hardwareChannelsFor(s.block.channels))) return
            }
            if (wantsRateSwitch(s)) {
                beginRateSwitch(s)
                return
            }
            s.append(outRate, outChannels, gainFor(s), !bitPerfect)
            if (s.engine != resamplerEngineInUse) resamplerEngineInUse = s.engine
        }
    }

    /**
     * End of a track with nothing after it: the resampler still holds its last few milliseconds
     * (its filter delay). Write them out so the track ends complete.
     */
    private fun drainEndedSources() {
        for (i in sources.indices) {
            val s = sources[i]
            if (s.sink.isActive && !s.holding && s.hasTail && s.sink.isDrained()) s.drainTail(gainFor(s), !bitPerfect)
        }
    }

    /**
     * Software volume (audio-focus ducking) for [s]; bit-perfect playback must reach the output
     * untouched. ReplayGain is applied separately, per track and ramped ([Source.rg]).
     */
    private fun gainFor(s: Source): Float =
        if (bitPerfect) 1f else s.sink.softwareVolume

    /**
     * True when [s] just read the first block of a track whose hardware rate or channel count
     * differs from what is open, nothing else is audible, and the output policy follows the
     * track. Sets [rateSwitchRate] and [rateSwitchChannels] when it returns true.
     */
    private fun wantsRateSwitch(s: Source): Boolean {
        if (!hwConfigured || targetSampleRate > 0 || outputPolicy == null) return false
        // With bit-perfect asked for, a track deeper than 16 bits after a 16-bit one (or the other
        // way round) reopens the output: a 16-bit bit-perfect stream would cut it, and the policy
        // decides again for the new depth.
        val depthChanged = s.depthChanged() && outputPolicy.wantsBitPerfect()
        if ((!s.formatChanged() && !depthChanged) || s.envelope.active) return false
        // DoP cannot be resampled, so a DoP track always reopens the output at its own rate.
        if (!AudioPreferences.isGaplessRateSwitchEnabled() && !s.block.dop && !depthChanged) return false
        if (sources.any { it !== s && it.sink.isActive && (it.readyFrames > 0 || it.sink.hasQueuedData()) }) return false
        val rate = hardwareRateFor(s.block.sampleRate)
        if (rate <= 0 || (rate == cfgRate && hardwareChannelsFor(s.block.channels) == cfgChannels && !depthChanged)) return false
        rateSwitchRate = rate
        rateSwitchChannels = hardwareChannelsFor(s.block.channels)
        rateSwitchBits = s.block.bits
        return true
    }

    /** Holds [s]'s new-track block back until the old track has been played out. */
    private fun beginRateSwitch(s: Source) {
        // The old track's last milliseconds are still in the resampler: play them at the old rate
        // before the output reopens.
        s.drainTail(gainFor(s), !bitPerfect)
        s.holding = true
        rateSwitchSource = s
        drainStartMs = 0L
        Log.i(TAG, "Next track needs ${rateSwitchRate}Hz/${rateSwitchChannels}ch " +
                "(open: ${cfgRate}Hz/${cfgChannels}ch); playing out before reopening")
    }

    /**
     * True once the hardware has played everything written to it, judged by its playback
     * position, or after [MAX_DRAIN_MS] in case a route reports no usable position.
     */
    private fun hardwareDrained(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (drainStartMs == 0L) drainStartMs = now
        if (now - drainStartMs >= MAX_DRAIN_MS) return true
        val endUs = timelineBaseUs + timelineFrames * 1_000_000L / outRate
        val positionUs = try {
            hardwareSink.getCurrentPositionUs(false)
        } catch (e: Exception) {
            Long.MIN_VALUE
        }
        return positionUs != Long.MIN_VALUE && positionUs >= endUs - DRAIN_MARGIN_US
    }

    /** Reopens the hardware at the new rate and releases the held block into it. */
    private fun finishRateSwitch(s: Source) {
        rateSwitchSource = null
        s.holding = false
        timelineBaseUs += timelineFrames * 1_000_000L / outRate
        timelineFrames = 0L
        guarded("flush") { hardwareSink.flush() }
        nextBits = rateSwitchBits
        if (!configureHardware(rateSwitchRate, rateSwitchChannels)) {
            Log.w(TAG, "Reopening at ${rateSwitchRate}Hz failed; resetting the output")
            hardwareFlush()
            return
        }
        s.append(outRate, outChannels, gainFor(s), !bitPerfect)
    }

    /**
     * The bit-perfect preference or the volume setup changed while playing (DVC turned on, say):
     * reopen the output now so the policy decides again, instead of waiting for the next track.
     * The audio already queued in the sources is kept; what sat in the hardware buffer is dropped.
     */
    private fun reopenForPolicy() {
        Log.i(TAG, "Output policy is out of date; reopening the output")
        timelineBaseUs += timelineFrames * 1_000_000L / outRate.coerceAtLeast(1)
        timelineFrames = 0L
        pending = false
        guarded("flush") { hardwareSink.flush() }
        hwConfigured = false
    }

    /** Gives up on a pending rate switch and converts the held block to the open rate instead. */
    private fun cancelRateSwitch() {
        val s = rateSwitchSource ?: return
        rateSwitchSource = null
        if (s.holding) {
            s.holding = false
            s.append(outRate, outChannels, gainFor(s), !bitPerfect)
        }
    }

    /** Mixes one block of at most [BLOCK_FRAMES] frames into [outBuf]. */
    private fun mixBlock(): Boolean {
        val channels = outChannels

        var n = 0
        for (i in sources.indices) {
            val s = sources[i]
            if (s.sink.isActive) n = max(n, s.readyFrames)
        }
        n = min(n, BLOCK_FRAMES)
        if (n == 0) return false

        java.util.Arrays.fill(mixBuf, 0, n * channels, 0f)

        var contributors = 0
        var dop = false
        var dopAltered = false
        for (i in sources.indices) {
            val s = sources[i]
            if (!s.sink.isActive) continue
            val take = min(n, s.readyFrames)
            if (take == 0) continue
            val env = s.envelope
            contributors++
            if (s.readyDop) {
                dop = true
                if (s.readyDopAltered || env.active) dopAltered = true
            }
            if (!env.active) {
                for (k in 0 until take * channels) mixBuf[k] += s.ready[k]
            } else if (env.waitForFirstFrame) {
                val gain = env.currentGain
                for (k in 0 until take * channels) mixBuf[k] += s.ready[k] * gain
            } else {
                // Each source advances its own ramp by the frames it actually contributes.
                var done = env.doneFrames
                var gain = env.currentGain
                for (j in 0 until take) {
                    gain = env.gainAt(done)
                    if (done < env.totalFrames) done++
                    val base = j * channels
                    for (c in 0 until channels) mixBuf[base + c] += s.ready[base + c] * gain
                }
                env.doneFrames = done
                env.currentGain = gain
            }
            s.consume(take, channels)
        }

        if (dop) guardDop(n, channels, contributors == 1 && !dopAltered)

        writeOutput(n, channels)

        for (i in sources.indices) {
            val s = sources[i]
            val env = s.envelope
            if (env.active && !env.waitForFirstFrame && env.doneFrames >= env.totalFrames) finishEnvelope(s)
        }
        return true
    }

    /**
     * DoP must reach the DAC bit for bit; changed in any way it is loud noise. Lets the block
     * through only when it is the only source, nothing touched it on the way, the output is the
     * bit-perfect float path and the DAC really runs at this rate with at least 24 bits.
     * Otherwise the block becomes silence.
     */
    private fun guardDop(frames: Int, channels: Int, untouched: Boolean) {
        val ok = untouched && bitPerfect && writeFloat &&
                (outputPolicy?.isDopSafe(outRate, channels) == true)
        if (ok) {
            if (dopMuted) Log.i(TAG, "DoP stream passes bit-exact again")
            dopMuted = false
            return
        }
        java.util.Arrays.fill(mixBuf, 0, frames * channels, 0f)
        if (!dopMuted) {
            Log.w(TAG, "DoP block silenced: untouched=$untouched bitPerfect=$bitPerfect " +
                    "float=$writeFloat rate=$outRate ch=$channels")
            dopMuted = true
        }
    }

    /** True while DoP blocks are being silenced, so the log says it once. */
    private var dopMuted = false

    private fun writeOutput(frames: Int, channels: Int) {
        val samples = frames * channels
        outBuf.clear()
        if (writeFloat) {
            for (i in 0 until samples) outBuf.putFloat(i * 4, mixBuf[i])
            outBuf.limit(samples * 4)
        } else {
            // Only a bit-perfect stream gets integers (see configureHardware). No soft clip and
            // no dither: a 16-bit source converted to float and back must come out unchanged.
            // Float output is not clipped here at all; the DSP's limiter after the mix catches
            // peaks, such as a loud crossfade overlap.
            for (i in 0 until samples) {
                outBuf.putShort(i * 2, PcmQuantizer.toInt16(mixBuf[i]).toShort())
            }
            outBuf.limit(samples * 2)
        }
        outBuf.position(0)
        pendingPtsUs = timelineBaseUs + timelineFrames * 1_000_000L / outRate
        timelineFrames += frames
        pending = true
        pushPending()
    }

    /** @return true when the hardware took the whole pending buffer. */
    private fun pushPending(): Boolean {
        return try {
            val accepted = hardwareSink.pushMixedBuffer(outBuf, pendingPtsUs)
            if (accepted) {
                pending = false
                failures = 0
            }
            accepted
        } catch (e: Exception) {
            failures++
            Log.e(TAG, "Hardware write failed ($failures), resetting output", e)
            // Whatever state the hardware is in, flush and reconfigure it on the next cycle.
            hardwareFlush()
            failures = failures.coerceAtLeast(1)
            false
        }
    }

    /** Finishes the envelope of every source that has nothing left to fade. */
    private fun settleEnvelopes() {
        for (i in sources.indices) {
            val s = sources[i]
            val env = s.envelope
            if (env.active && env.muteOnComplete && s.readyFrames == 0 &&
                    (s.sink.isDrained() || !s.sink.isActive)) {
                finishEnvelope(s)
            }
        }
    }

    /** Lets waiting envelopes start once the audio they wait for has arrived. */
    private fun armEnvelopes() {
        for (i in sources.indices) {
            val s = sources[i]
            val env = s.envelope
            if (!env.active || !env.waitForFirstFrame) continue
            val gate = env.gate ?: s
            if (gate.sink.isActive && gate.readyFrames > 0) {
                env.waitForFirstFrame = false
                env.totalFrames = framesFor(env.durationMs)
                env.doneFrames = 0L
            } else {
                env.currentGain = env.startGain
            }
        }
    }

    private fun framesFor(durationMs: Long): Long = max(1L, durationMs * outRate / 1000L)

    private fun finishEnvelope(s: Source) {
        val env = s.envelope
        env.currentGain = env.targetGain
        env.active = false
        env.waitForFirstFrame = false
        if (env.muteOnComplete) {
            s.sink.mute()
            s.reset()
        }
        pauseHardwareIfIdle()
        if (env.notify) onCrossfadeComplete?.invoke(s.sink, env.token)
    }

    // ---------------------------------------------------------------------------------------------
    // Per-source conversion
    // ---------------------------------------------------------------------------------------------

    /**
     * Holds a source's audio after conversion to the output format. Conversion is a channel
     * matrix followed by a streaming Kaiser-windowed sinc resampler whose history survives between reads.
     */
    private class Source(val sink: VirtualAudioSink, private val handoff: ResamplerHandoff<NativeResampler>) {
        // Sized for the largest read up front, so reads never grow it on the mixer thread.
        val block = VirtualAudioSink.SourceBlock().also { it.data = FloatArray(READ_FRAMES * MAX_SOURCE_CHANNELS) }
        val envelope = GainEnvelope()
        var seenGeneration = sink.flushGeneration

        /** Set while [block] holds a new track that waits for the hardware to reopen. */
        var holding = false

        var ready = FloatArray(0)
        var readyFrames = 0

        /** [ready] holds DoP samples. */
        var readyDop = false

        /** Some DoP samples in [ready] went through a resampler, channel matrix or gain. */
        var readyDopAltered = false

        /** This source's ReplayGain, applied after the resampler. */
        val rg = ReplayGainRamp()

        /** Gain this source plays at right now; sources without a running envelope are at unity. */
        fun effectiveGain(): Float = if (envelope.active) envelope.currentGain else 1f

        private var srcRate = 0
        private var srcChannels = 0
        private var dstRate = 0
        private var dstChannels = 0
        private var matrix: FloatArray? = null
        private var mapped = FloatArray(0)
        private var resampler: NativeResampler? = null

        /** AudioPreferences.resamplerVersion when [resampler] was made; a change rebuilds it. */
        private var resamplerVersion = -1

        /** The engine [resampler] really is, or -1 when this source isn't converting. */
        var engine = -1
            private set

        /** Audio went into [resampler] since its last drain or reset, so its filter holds a tail. */
        var hasTail = false
            private set

        fun reset() {
            readyFrames = 0
            readyDop = false
            readyDopAltered = false
            holding = false
            hasTail = false
            resampler?.reset()
            rg.reset()
        }

        /** Writes the resampler's remaining output (the end of the audio fed so far) into [ready]. */
        fun drainTail(volume: Float, rgOn: Boolean) {
            val res = resampler ?: return
            if (!hasTail) return
            hasTail = false
            val max = res.maxDrainFrames()
            if (max <= 0) return
            ensureCapacity((readyFrames + max) * dstChannels)
            val before = readyFrames
            readyFrames += res.drain(ready, readyFrames * dstChannels, max, volume)
            // The tail belongs to the audio read before it, so it keeps that audio's gain.
            if (rgOn && !readyDop && readyFrames > before) {
                rg.processHeld(ready, before * dstChannels, readyFrames - before, dstChannels, dstRate)
            }
        }

        /** True when [block] holds audio in a different format from the previous blocks. */
        fun formatChanged(): Boolean =
            srcRate != 0 && (block.sampleRate != srcRate || block.channels != srcChannels)

        /** Bits per sample of the last block converted (0 = unknown). */
        private var srcBits = 0

        /** True when [block] is deeper than 16 bits and the previous blocks were not, or the reverse. */
        fun depthChanged(): Boolean =
            srcBits != 0 && block.bits != 0 && BitPerfectRules.isDeep(block.bits) != BitPerfectRules.isDeep(srcBits)

        fun release() {
            resampler?.release()
            resampler = null
            engine = -1
            hasTail = false
        }

        fun consume(frames: Int, channels: Int) {
            val remaining = readyFrames - frames
            if (remaining > 0) {
                System.arraycopy(ready, frames * channels, ready, 0, remaining * channels)
            }
            readyFrames = max(0, remaining)
            if (readyFrames == 0) {
                readyDop = false
                readyDopAltered = false
            }
        }

        private fun reconfigure(outRate: Int, outChannels: Int, volume: Float, rgOn: Boolean) {
            // A settings change or a new source rate into the same output: finish the old filter
            // first, so its last milliseconds are heard instead of cut off.
            if (resampler != null && outRate == dstRate && outChannels == dstChannels) drainTail(volume, rgOn)
            hasTail = false
            resamplerVersion = AudioPreferences.resamplerVersion
            srcRate = block.sampleRate
            srcChannels = block.channels
            if (block.bits != 0) srcBits = block.bits
            dstRate = outRate
            dstChannels = outChannels
            matrix = buildMatrix(srcChannels, dstChannels)
            if (matrix != null && mapped.size < READ_FRAMES * dstChannels) mapped = FloatArray(READ_FRAMES * dstChannels)

            if (srcRate != dstRate) {
                // Freed later, off this thread; and built off it too when the player's thread
                // prepared this exact conversion (SoX/SWR), otherwise built here as before.
                handoff.retire(resampler)
                resampler = null
                val chosen = AudioPreferences.getResamplerType()
                val made = handoff.take(ResamplerHandoff.Key(srcRate, dstRate, dstChannels, resamplerVersion))
                        ?: NativeResampler(
                        srcRate, dstRate, dstChannels,
                        AudioPreferences.getResamplerQuality(),
                        AudioPreferences.getResamplerCutoff(),
                        chosen,
                        AudioPreferences.getResamplerPhase())
                resampler = made
                engine = made.engine
                if (engine != chosen) {
                    Log.w("SharedAudioMixer", "Resampler $chosen could not start for $srcRate -> $dstRate Hz; engine $engine runs instead")
                }
            } else {
                handoff.retire(resampler)
                resampler = null
                engine = -1
            }
            presizeReady()
        }

        /**
         * Grows [ready] once, here (a format change), to the most it can ever hold, so
         * [ensureCapacity] never fires during steady playback: [fill] stops adding when a block
         * is ready, so before an append it holds under BLOCK_FRAMES, then one read's output,
         * then possibly a resampler tail ([drainTail]).
         */
        private fun presizeReady() {
            val res = resampler
            val perRead = res?.maxOutputFrames(READ_FRAMES) ?: READ_FRAMES
            val tail = res?.maxDrainFrames() ?: 0
            ensureCapacity((BLOCK_FRAMES + perRead + tail) * dstChannels)
        }

        /**
         * Converts [block] into [ready]: channel matrix, resampler with [volume], then this
         * track's ReplayGain when [rgOn] (never for DoP, which must reach the DAC unchanged).
         */
        fun append(outRate: Int, outChannels: Int, volume: Float, rgOn: Boolean) {
            if (block.sampleRate != srcRate || block.channels != srcChannels
                    || outRate != dstRate || outChannels != dstChannels
                    || resamplerVersion != AudioPreferences.resamplerVersion) {
                reconfigure(outRate, outChannels, volume, rgOn)
            }
            val before = readyFrames
            convertBlock(outChannels, volume)
            val added = readyFrames - before
            if (!rgOn || block.dop) {
                rg.reset()
            } else if (added > 0) {
                rg.process(ready, before * outChannels, added, outChannels, outRate,
                        block.gain.linear, block.gain.clipGuard, block.track)
            }
        }

        private fun convertBlock(outChannels: Int, volume: Float) {

            val frames = block.frames
            val src: FloatArray
            val m = matrix
            if (block.dop) {
                readyDop = true
                if (m != null || srcRate != dstRate || volume != 1f) readyDopAltered = true
            }
            if (m == null) {
                src = block.data
            } else {
                if (mapped.size < frames * outChannels) mapped = FloatArray(frames * outChannels)
                for (f in 0 until frames) {
                    val inBase = f * srcChannels
                    val outBase = f * outChannels
                    for (o in 0 until outChannels) {
                        var acc = 0f
                        val row = o * srcChannels
                        for (i in 0 until srcChannels) acc += m[row + i] * block.data[inBase + i]
                        mapped[outBase + o] = acc
                    }
                }
                src = mapped
            }

            if (srcRate == dstRate) {
                ensureCapacity((readyFrames + frames) * outChannels)
                val base = readyFrames * outChannels
                for (i in 0 until frames * outChannels) ready[base + i] = src[i] * volume
                readyFrames += frames
                return
            }

            val res = resampler ?: return
            val maxOut = res.maxOutputFrames(frames)
            ensureCapacity((readyFrames + maxOut) * outChannels)

            val written = res.process(
                    src, frames,
                    ready, readyFrames * outChannels, maxOut,
                    volume
            )
            readyFrames += written
            hasTail = true
        }

        /** Safety net only: [presizeReady] already made [ready] big enough for steady playback. */
        private fun ensureCapacity(samples: Int) {
            if (ready.size < samples) ready = ready.copyOf(max(samples, ready.size * 2))
        }

        /** Row-major `[dst][src]` matrix, or null when the layouts already match. */
        private fun buildMatrix(src: Int, dst: Int): FloatArray? {
            if (src == dst) return null
            val m = FloatArray(dst * src)
            when {
                dst == 1 -> for (i in 0 until src) m[i] = 1f / src
                src == 1 -> for (o in 0 until min(dst, 2)) m[o] = 1f
                dst == 2 -> downmixToStereo(src, m)
                else -> for (o in 0 until min(src, dst)) m[o * src + o] = 1f
            }
            return m
        }

        /** Assumes the usual WAV/ITU channel order: L R C LFE Ls Rs (Lb Rb). The LFE is dropped. */
        private fun downmixToStereo(src: Int, m: FloatArray) {
            val c = 0.7071f
            fun set(o: Int, i: Int, w: Float) {
                m[o * src + i] = w
            }
            set(0, 0, 1f)
            set(1, 1, 1f)
            when (src) {
                3 -> {
                    set(0, 2, c); set(1, 2, c)
                }
                4 -> {
                    set(0, 2, c); set(1, 3, c)
                }
                5 -> {
                    set(0, 2, c); set(1, 2, c); set(0, 3, c); set(1, 4, c)
                }
                6 -> {
                    set(0, 2, c); set(1, 2, c); set(0, 4, c); set(1, 5, c)
                }
                8 -> {
                    set(0, 2, c); set(1, 2, c); set(0, 4, c); set(1, 5, c); set(0, 6, c); set(1, 7, c)
                }
                else -> for (i in 2 until src) set(i % 2, i, c)
            }
            for (o in 0 until 2) {
                var sum = 0f
                for (i in 0 until src) sum += m[o * src + i]
                if (sum > 1f) for (i in 0 until src) m[o * src + i] /= sum
            }
        }
    }

    companion object {
        private const val BLOCK_FRAMES = 1024
        private const val READ_FRAMES = 1024

        /** Widest layout a source block is presized for (7.1); wider audio still works, it just grows once. */
        private const val MAX_SOURCE_CHANNELS = 8
        private const val MAX_READS_PER_CYCLE = 16
        private const val IDLE_MS = 20L
        private const val STARVED_MS = 4L
        private const val BUSY_RETRY_MS = 3L
        private const val ERROR_RETRY_MS = 100L
        private const val DRAIN_POLL_MS = 5L
        private const val MAX_DRAIN_MS = 750L

        /** How often the bit-perfect decision is checked against the current settings. */
        private const val STALE_CHECK_MS = 250L
        private const val DRAIN_MARGIN_US = 10_000L
    }
}
