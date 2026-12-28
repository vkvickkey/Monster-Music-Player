package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.core.playback.HeadsetButtonPolicy
import com.madmax.player.core.playback.QueuePolicy
import com.madmax.player.core.playback.TrackResumePolicy
import com.madmax.player.manager.SharedPreferences

/**
 * Preferences for playback behavior that sits on top of the decoding/DSP chain:
 * Direct Volume Control (DVC), play/pause/seek fades and audio focus handling.
 *
 * All values are consumed by the engine module (`PlaybackVolumeManager`,
 * `AudioFocusController`, `MadMaxPlayerService`), which listens for changes on the
 * shared preferences instance and applies them live.
 */
object PlaybackPreferences {

    // --------------------------------------------------------------------------------------------- //
    // Direct Volume Control

    /** Boolean, default false. Applies the app volume as digital gain and pins the system volume to max. */
    const val DVC_ENABLED = "dvc_enabled"

    /**
     * Boolean, default false. When false DVC is bypassed while the output is Bluetooth so the
     * headset keeps using its own (absolute) volume.
     */
    const val DVC_BLUETOOTH = "dvc_bluetooth"

    /** Int 0..100, default 70. The DVC volume step; 0 = mute. */
    const val DVC_VOLUME = "dvc_volume"

    /** Float 0..6 dB, default 0. Gain reached at volume step 100 (above 0 dB relies on the limiter). */
    const val DVC_MAX_BOOST_DB = "dvc_max_boost_db"

    /** Int, internal. System STREAM_MUSIC index saved when DVC took over; -1 when nothing is saved. */
    const val DVC_SAVED_SYSTEM_VOLUME = "dvc_saved_system_volume"

    // --------------------------------------------------------------------------------------------- //
    // Fades

    /** Int milliseconds 0..2000, default 0 (off). Fade-in when playback starts or resumes. */
    const val FADE_IN_DURATION = "fade_in_duration_ms"

    /** Int milliseconds 0..2000, default 0 (off). Fade-out before pause/stop takes effect. */
    const val FADE_OUT_DURATION = "fade_out_duration_ms"

    /** Int milliseconds 0..2000, default 0 (off). Fade-in after a seek. */
    const val SEEK_FADE_DURATION = "seek_fade_duration_ms"

    /** Int, one of [CURVE_LINEAR], [CURVE_EQUAL_POWER], [CURVE_S_CURVE]. Default [CURVE_EQUAL_POWER]. */
    const val FADE_CURVE = "fade_curve"

    /**
     * Int, one of [CURVE_LINEAR], [CURVE_EQUAL_POWER], [CURVE_S_CURVE]. Default [CURVE_EQUAL_POWER],
     * which is what the crossfade has always used.
     */
    const val CROSSFADE_CURVE = "crossfade_curve"

    // --------------------------------------------------------------------------------------------- //
    // Audio focus

    /** Boolean, default false. Pause on transient "may duck" focus loss (notification sounds) instead of ducking. */
    const val PAUSE_ON_DUCK = "pause_on_duck"

    /** Int percent 20..50, default 20. Volume while ducked. */
    const val DUCK_LEVEL = "duck_level_percent"

    /** Boolean, default true. Resume after a phone/VoIP call ended. */
    const val RESUME_AFTER_CALL = "resume_after_call"

    /** Boolean, default false. Resume when wired headphones come back after a disconnect pause. */
    const val RESUME_ON_HEADSET = "resume_on_headset"

    /** Boolean, default false. Start playing the restored queue when the app is opened. */
    const val RESUME_ON_START = "resume_on_start"

    /** Boolean, default false. Pause when the screen turns off. */
    const val PAUSE_ON_SCREEN_OFF = "pause_on_screen_off"

    /** Int, default 5. How far one volume-key press moves the DVC volume (0–100 scale). */
    const val DVC_KEY_STEP = "dvc_key_step"
    val DVC_KEY_STEP_CHOICES = intArrayOf(1, 2, 3, 5, 10)

    fun getDvcKeyStep(): Int = SharedPreferences.getSharedPreferences().getInt(DVC_KEY_STEP, 5).coerceIn(1, 20)

    fun setDvcKeyStep(step: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(DVC_KEY_STEP, step.coerceIn(1, 20)) }
    }

    /** Boolean, default false. Pause at music volume 0 and resume when it is raised again. */
    const val PAUSE_AT_ZERO_VOLUME = "pause_at_zero_volume"

    fun isPauseAtZeroVolumeEnabled(): Boolean = SharedPreferences.getSharedPreferences().getBoolean(PAUSE_AT_ZERO_VOLUME, false)

    fun setPauseAtZeroVolume(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(PAUSE_AT_ZERO_VOLUME, enabled) }
    }

    /** Boolean, default false. When storage is mounted, prepare the queue again and resume if it was playing. */
    const val RESUME_ON_MOUNT = "resume_on_mount"

    /** Boolean, default false. Resume when a Bluetooth output comes back after a disconnect pause. */
    const val RESUME_ON_BLUETOOTH = "resume_on_bluetooth"

    /** Boolean, default false. Pause when a USB DAC is connected, so its start-up noise is not played loud. */
    const val PAUSE_ON_USB_CONNECTION = "pause_on_usb_connection"

    /** Boolean, default true. Resume after another app's transient focus (navigation prompt, voice note...). */
    const val RESUME_AFTER_TRANSIENT_LOSS = "resume_after_transient_loss"

    /** Boolean, default false. Keep playing whatever other apps do with audio focus. */
    const val IGNORE_AUDIO_FOCUS = "ignore_audio_focus"

    // --------------------------------------------------------------------------------------------- //

    const val CURVE_LINEAR = 0

    /** Quarter sine/cosine; perceived as a logarithmic fade. */
    const val CURVE_EQUAL_POWER = 1

    /** Smoothstep: slow start, fast middle, slow end. */
    const val CURVE_S_CURVE = 2

    const val DEFAULT_DVC_VOLUME = 70
    const val MAX_DVC_BOOST_DB = 6f
    const val DEFAULT_FADE_DURATION_MS = 250
    const val MAX_FADE_DURATION_MS = 2000
    const val MIN_DUCK_LEVEL = 20
    const val MAX_DUCK_LEVEL = 50

    // --------------------------------------------------------------------------------------------- //

    fun setDvcEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DVC_ENABLED, enabled) }
    }

    fun isDvcEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(DVC_ENABLED, false)
    }

    fun setDvcBluetooth(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DVC_BLUETOOTH, enabled) }
    }

    fun isDvcBluetoothEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(DVC_BLUETOOTH, false)
    }

    fun setDvcVolume(step: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(DVC_VOLUME, step.coerceIn(0, 100)) }
    }

    fun getDvcVolume(): Int {
        return SharedPreferences.getSharedPreferences().getInt(DVC_VOLUME, DEFAULT_DVC_VOLUME).coerceIn(0, 100)
    }

    fun setDvcMaxBoostDb(db: Float) {
        SharedPreferences.getSharedPreferences().edit { putFloat(DVC_MAX_BOOST_DB, db.coerceIn(0f, MAX_DVC_BOOST_DB)) }
    }

    fun getDvcMaxBoostDb(): Float {
        return SharedPreferences.getSharedPreferences().getFloat(DVC_MAX_BOOST_DB, 0f).coerceIn(0f, MAX_DVC_BOOST_DB)
    }

    fun setDvcSavedSystemVolume(index: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(DVC_SAVED_SYSTEM_VOLUME, index) }
    }

    fun getDvcSavedSystemVolume(): Int {
        return SharedPreferences.getSharedPreferences().getInt(DVC_SAVED_SYSTEM_VOLUME, -1)
    }

    /**
     * Output the engine plays to right now (an [OutputProfilePreferences] category), kept in
     * memory so the per-output settings below read and write that output's value. Set by the
     * engine on every output change.
     */
    @Volatile
    var currentOutputCategory: String = OutputProfilePreferences.CATEGORY_SPEAKER

    /** System STREAM_MUSIC index DVC replaced on [category], or -1. Android keeps one per output. */
    fun getDvcSavedSystemVolumeFor(category: String): Int =
        SharedPreferences.getSharedPreferences().getInt("${DVC_SAVED_SYSTEM_VOLUME}_$category", -1)

    fun setDvcSavedSystemVolumeFor(category: String, index: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt("${DVC_SAVED_SYSTEM_VOLUME}_$category", index) }
    }

    /** The DVC step last used on [category], or -1 when it was never used there. */
    fun getDvcVolumeFor(category: String): Int {
        val v = SharedPreferences.getSharedPreferences().getInt("${DVC_VOLUME}_$category", -1)
        return if (v < 0) -1 else v.coerceIn(0, 100)
    }

    fun setDvcVolumeFor(category: String, step: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt("${DVC_VOLUME}_$category", step.coerceIn(0, 100)) }
    }

    // --------------------------------------------------------------------------------------------- //

    fun setFadeInDuration(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(FADE_IN_DURATION, ms.coerceIn(0, MAX_FADE_DURATION_MS)) }
    }

    fun getFadeInDuration(): Int {
        return SharedPreferences.getSharedPreferences().getInt(FADE_IN_DURATION, DEFAULT_FADE_DURATION_MS).coerceIn(0, MAX_FADE_DURATION_MS)
    }

    fun setFadeOutDuration(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(FADE_OUT_DURATION, ms.coerceIn(0, MAX_FADE_DURATION_MS)) }
    }

    fun getFadeOutDuration(): Int {
        return SharedPreferences.getSharedPreferences().getInt(FADE_OUT_DURATION, DEFAULT_FADE_DURATION_MS).coerceIn(0, MAX_FADE_DURATION_MS)
    }

    fun setSeekFadeDuration(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(SEEK_FADE_DURATION, ms.coerceIn(0, MAX_FADE_DURATION_MS)) }
    }

    fun getSeekFadeDuration(): Int {
        return SharedPreferences.getSharedPreferences().getInt(SEEK_FADE_DURATION, DEFAULT_FADE_DURATION_MS).coerceIn(0, MAX_FADE_DURATION_MS)
    }

    fun setFadeCurve(curve: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(FADE_CURVE, curve) }
    }

    fun getFadeCurve(): Int {
        return SharedPreferences.getSharedPreferences().getInt(FADE_CURVE, CURVE_EQUAL_POWER)
            .coerceIn(CURVE_LINEAR, CURVE_S_CURVE)
    }

    fun setCrossfadeCurve(curve: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(CROSSFADE_CURVE, curve) }
    }

    fun getCrossfadeCurve(): Int {
        return SharedPreferences.getSharedPreferences().getInt(CROSSFADE_CURVE, CURVE_EQUAL_POWER)
            .coerceIn(CURVE_LINEAR, CURVE_S_CURVE)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setPauseOnDuck(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(PAUSE_ON_DUCK, enabled) }
    }

    fun isPauseOnDuckEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PAUSE_ON_DUCK, false)
    }

    fun setDuckLevel(percent: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(DUCK_LEVEL, percent.coerceIn(MIN_DUCK_LEVEL, MAX_DUCK_LEVEL)) }
    }

    fun getDuckLevel(): Int {
        return SharedPreferences.getSharedPreferences().getInt(DUCK_LEVEL, MIN_DUCK_LEVEL)
            .coerceIn(MIN_DUCK_LEVEL, MAX_DUCK_LEVEL)
    }

    fun setResumeOnHeadset(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESUME_ON_HEADSET, enabled) }
    }

    fun isResumeOnStartEnabled(): Boolean = SharedPreferences.getSharedPreferences().getBoolean(RESUME_ON_START, false)

    fun setResumeOnStart(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESUME_ON_START, enabled) }
    }

    fun isPauseOnScreenOffEnabled(): Boolean = SharedPreferences.getSharedPreferences().getBoolean(PAUSE_ON_SCREEN_OFF, false)

    fun setPauseOnScreenOff(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(PAUSE_ON_SCREEN_OFF, enabled) }
    }

    fun isResumeOnMountEnabled(): Boolean = SharedPreferences.getSharedPreferences().getBoolean(RESUME_ON_MOUNT, false)

    fun setResumeOnMount(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESUME_ON_MOUNT, enabled) }
    }

    fun isResumeOnHeadsetEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(RESUME_ON_HEADSET, false)
    }

    fun setResumeOnBluetooth(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESUME_ON_BLUETOOTH, enabled) }
    }

    fun isResumeOnBluetoothEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(RESUME_ON_BLUETOOTH, false)
    }

    fun setPauseOnUsbConnection(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(PAUSE_ON_USB_CONNECTION, enabled) }
    }

    fun isPauseOnUsbConnectionEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PAUSE_ON_USB_CONNECTION, false)
    }

    fun setResumeAfterCall(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESUME_AFTER_CALL, enabled) }
    }

    fun isResumeAfterCallEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(RESUME_AFTER_CALL, true)
    }

    fun setResumeAfterTransientLoss(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESUME_AFTER_TRANSIENT_LOSS, enabled) }
    }

    fun isResumeAfterTransientLossEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(RESUME_AFTER_TRANSIENT_LOSS, true)
    }

    fun setIgnoreAudioFocus(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(IGNORE_AUDIO_FOCUS, enabled) }
    }

    fun isIgnoreAudioFocusEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(IGNORE_AUDIO_FOCUS, false)
    }

    /**
     * True when the audio focus settings differ from what Media3's built-in focus handling does
     * (duck to 20 %, resume after any transient loss), so the app has to manage focus itself.
     */
    fun needsManualAudioFocus(): Boolean {
        return isPauseOnDuckEnabled() ||
                getDuckLevel() != MIN_DUCK_LEVEL ||
                !isResumeAfterCallEnabled() ||
                !isResumeAfterTransientLossEnabled() ||
                isIgnoreAudioFocusEnabled()
    }

    /** True for every key whose change can switch between built-in and manual focus handling. */
    fun isAudioFocusKey(key: String?): Boolean {
        return key == PAUSE_ON_DUCK || key == DUCK_LEVEL || key == RESUME_AFTER_CALL ||
                key == RESUME_AFTER_TRANSIENT_LOSS || key == IGNORE_AUDIO_FOCUS
    }

    /**
     * Share of a track, in percent, that must be reached before it counts as played in the
     * play statistics (Poweramp's "Count as played"). 0 counts it as soon as it starts.
     */
    const val COUNT_AS_PLAYED_PERCENT = "count_as_played_percent"

    fun getCountAsPlayedPercent(): Int {
        return SharedPreferences.getSharedPreferences().getInt(COUNT_AS_PLAYED_PERCENT, 0)
    }

    fun setCountAsPlayedPercent(percent: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(COUNT_AS_PLAYED_PERCENT, percent.coerceIn(0, 95)) }
    }

    /**
     * Remember the position of tracks at least this many minutes long and continue them
     * there (Poweramp: Restore track position). 0 turns it off.
     */
    const val TRACK_RESUME_MIN_MINUTES = "track_resume_min_minutes"

    /** Seconds to go back when a remembered track continues, so the last words are heard again. */
    const val TRACK_RESUME_REWIND_SECONDS = "track_resume_rewind_seconds"

    fun getTrackResumeMinMinutes(): Int {
        return SharedPreferences.getSharedPreferences().getInt(TRACK_RESUME_MIN_MINUTES, TrackResumePolicy.DEFAULT_MIN_MINUTES)
    }

    fun setTrackResumeMinMinutes(minutes: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(TRACK_RESUME_MIN_MINUTES, minutes.coerceIn(0, 600)) }
    }

    fun getTrackResumeRewindSeconds(): Int {
        return SharedPreferences.getSharedPreferences().getInt(TRACK_RESUME_REWIND_SECONDS, TrackResumePolicy.DEFAULT_REWIND_SECONDS)
    }

    fun setTrackResumeRewindSeconds(seconds: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(TRACK_RESUME_REWIND_SECONDS, seconds.coerceIn(0, 120)) }
    }

    /** Several "Play next" songs play in the order they were chosen (not reversed). */
    const val PLAY_NEXT_KEEP_ORDER = "play_next_keep_order"

    /** What happens when the last song of the queue ends with repeat off; see QueuePolicy.END_*. */
    const val QUEUE_END_ACTION = "queue_end_action"

    fun isPlayNextKeepOrder(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PLAY_NEXT_KEEP_ORDER, true)
    }

    fun setPlayNextKeepOrder(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(PLAY_NEXT_KEEP_ORDER, value) }
    }

    fun getQueueEndAction(): Int {
        return SharedPreferences.getSharedPreferences().getInt(QUEUE_END_ACTION, QueuePolicy.END_GO_TO_FIRST)
    }

    fun setQueueEndAction(action: Int) {
        val valid = if (action in QueuePolicy.END_ACTIONS) action else QueuePolicy.END_GO_TO_FIRST
        SharedPreferences.getSharedPreferences().edit { putInt(QUEUE_END_ACTION, valid) }
    }

    /**
     * Boolean, default false. "Add to queue" for a whole list (album, artist, playlist,
     * selection...) first removes every queued song except the playing one.
     */
    const val QUEUE_CLEAR_ON_ADD_LIST = "queue_clear_on_add_list"

    /**
     * Boolean, default true. Songs added to the queue are appended in order even while shuffle
     * is on. When false and shuffle is on, they are scattered among the upcoming songs.
     */
    const val QUEUE_ADD_IGNORES_SHUFFLE = "queue_add_ignores_shuffle"

    fun isQueueClearOnAddList(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(QUEUE_CLEAR_ON_ADD_LIST, false)
    }

    fun setQueueClearOnAddList(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(QUEUE_CLEAR_ON_ADD_LIST, value) }
    }

    fun isQueueAddIgnoresShuffle(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(QUEUE_ADD_IGNORES_SHUFFLE, true)
    }

    fun setQueueAddIgnoresShuffle(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(QUEUE_ADD_IGNORES_SHUFFLE, value) }
    }

    /** Custom actions for pressing the headset / earbud button several times or holding it. */
    const val HEADSET_BUTTON_ACTIONS = "headset_button_actions"
    const val HEADSET_DOUBLE_PRESS = "headset_double_press_action"
    const val HEADSET_TRIPLE_PRESS = "headset_triple_press_action"
    const val HEADSET_LONG_PRESS = "headset_long_press_action"
    const val HEADSET_PRESS_WINDOW = "headset_press_window_ms"

    /** Int ms, default 0. Ignore media buttons this long after a Bluetooth output connects. */
    const val HEADSET_BT_GRACE = "headset_bt_grace_ms"
    val HEADSET_BT_GRACE_CHOICES = intArrayOf(0, 1000, 2000, 3000, 5000)

    /** Boolean, default false. Ignore the auto-repeat of held Next / Previous keys. */
    const val HEADSET_IGNORE_REPEATS = "headset_ignore_repeats"

    /** Boolean, default false. Short vibration when a multi-press or hold action runs. */
    const val HEADSET_VIBRATE = "headset_vibrate"

    fun getHeadsetBtGraceMs(): Int = SharedPreferences.getSharedPreferences().getInt(HEADSET_BT_GRACE, 0).coerceIn(0, 10000)
    fun setHeadsetBtGraceMs(ms: Int) = SharedPreferences.getSharedPreferences().edit { putInt(HEADSET_BT_GRACE, ms.coerceIn(0, 10000)) }
    fun isHeadsetIgnoreRepeats(): Boolean = SharedPreferences.getSharedPreferences().getBoolean(HEADSET_IGNORE_REPEATS, false)
    fun setHeadsetIgnoreRepeats(on: Boolean) = SharedPreferences.getSharedPreferences().edit { putBoolean(HEADSET_IGNORE_REPEATS, on) }
    fun isHeadsetVibrate(): Boolean = SharedPreferences.getSharedPreferences().getBoolean(HEADSET_VIBRATE, false)
    fun setHeadsetVibrate(on: Boolean) = SharedPreferences.getSharedPreferences().edit { putBoolean(HEADSET_VIBRATE, on) }

    fun isHeadsetButtonActionsEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(HEADSET_BUTTON_ACTIONS, true)
    }

    fun setHeadsetButtonActionsEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(HEADSET_BUTTON_ACTIONS, enabled) }
    }

    private fun getHeadsetAction(key: String, default: Int): Int {
        val value = SharedPreferences.getSharedPreferences().getInt(key, default)
        return if (HeadsetButtonPolicy.isValidAction(value)) value else default
    }

    private fun setHeadsetAction(key: String, action: Int) {
        if (HeadsetButtonPolicy.isValidAction(action)) {
            SharedPreferences.getSharedPreferences().edit { putInt(key, action) }
        }
    }

    fun getHeadsetDoublePressAction(): Int = getHeadsetAction(HEADSET_DOUBLE_PRESS, HeadsetButtonPolicy.DEFAULT_DOUBLE)
    fun setHeadsetDoublePressAction(action: Int) = setHeadsetAction(HEADSET_DOUBLE_PRESS, action)
    fun getHeadsetTriplePressAction(): Int = getHeadsetAction(HEADSET_TRIPLE_PRESS, HeadsetButtonPolicy.DEFAULT_TRIPLE)
    fun setHeadsetTriplePressAction(action: Int) = setHeadsetAction(HEADSET_TRIPLE_PRESS, action)
    fun getHeadsetLongPressAction(): Int = getHeadsetAction(HEADSET_LONG_PRESS, HeadsetButtonPolicy.DEFAULT_LONG)
    fun setHeadsetLongPressAction(action: Int) = setHeadsetAction(HEADSET_LONG_PRESS, action)

    fun getHeadsetPressWindowMs(): Int {
        return SharedPreferences.getSharedPreferences()
            .getInt(HEADSET_PRESS_WINDOW, HeadsetButtonPolicy.DEFAULT_PRESS_WINDOW_MS).coerceIn(150, 1000)
    }

    fun setHeadsetPressWindowMs(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(HEADSET_PRESS_WINDOW, ms.coerceIn(150, 1000)) }
    }

    /** True for every key that changes the DVC state or gain. */
    fun isDvcKey(key: String?): Boolean {
        return key == DVC_ENABLED || key == DVC_BLUETOOTH || key == DVC_VOLUME || key == DVC_MAX_BOOST_DB ||
                key == DVC_SMOOTH_EQ || key == DVC_COMPENSATE_VOLUME ||
                key == NO_DVC_HEADROOM_DB || key == NO_DVC_HEADROOM_AUTO ||
                key?.startsWith(NO_DVC_HEADROOM_BYPASS) == true
    }

    /** The two extra media-notification buttons, `NotificationButtons.*` (core.playback). */
    const val NOTIFICATION_BUTTON_LEFT = "notification_button_left"
    const val NOTIFICATION_BUTTON_RIGHT = "notification_button_right"

    fun getNotificationButtonLeft(): Int =
        SharedPreferences.getSharedPreferences().getInt(NOTIFICATION_BUTTON_LEFT, 1).coerceIn(0, 5)

    fun setNotificationButtonLeft(button: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(NOTIFICATION_BUTTON_LEFT, button.coerceIn(0, 5)) }
    }

    fun getNotificationButtonRight(): Int =
        SharedPreferences.getSharedPreferences().getInt(NOTIFICATION_BUTTON_RIGHT, 2).coerceIn(0, 5)

    fun setNotificationButtonRight(button: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(NOTIFICATION_BUTTON_RIGHT, button.coerceIn(0, 5)) }
    }

    /** Lower the DVC volume near the top so EQ boosts do not clip (EqHeadroom). Needs DVC. */
    const val DVC_SMOOTH_EQ = "dvc_smooth_eq"

    /** Boolean, default false. Compensates ~+6 dB low volume on Android 15+ firmwares in DVC mode. */
    const val DVC_COMPENSATE_VOLUME = "dvc_compensate_volume"

    fun isDvcCompensateVolume(): Boolean =
        SharedPreferences.getSharedPreferences().getBoolean(DVC_COMPENSATE_VOLUME, false)

    fun setDvcCompensateVolume(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DVC_COMPENSATE_VOLUME, enabled) }
    }

    fun isDvcSmoothEq(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(DVC_SMOOTH_EQ, true)
    }

    fun setDvcSmoothEq(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DVC_SMOOTH_EQ, enabled) }
    }

    /**
     * Float -12..0 dB, default -6.0 dB. Preamp headroom reduction applied when DVC is off and EQ
     * is active, matching Poweramp's "No DVC Headroom Gain" (-6.0 dB typical).
     */
    const val NO_DVC_HEADROOM_DB = "no_dvc_headroom_db"
    const val DEFAULT_NO_DVC_HEADROOM_DB = -6f

    /** Choice value meaning [NO_DVC_HEADROOM_AUTO] in [NO_DVC_HEADROOM_CHOICES_X10]. */
    const val NO_DVC_HEADROOM_AUTO_X10 = 1

    /** Tenths-of-a-dB choices for the UI selector (0.0 .. -12.0 dB), plus Auto. */
    val NO_DVC_HEADROOM_CHOICES_X10 = intArrayOf(0, NO_DVC_HEADROOM_AUTO_X10, -15, -30, -45, -60, -90, -120)

    /**
     * Boolean, default false. Instead of a fixed amount, lower the level by exactly the largest
     * boost the EQ and tone controls add (up to 12 dB), so they can't push it past full scale.
     */
    const val NO_DVC_HEADROOM_AUTO = "no_dvc_headroom_auto"

    fun isNoDvcHeadroomAuto(): Boolean =
        SharedPreferences.getSharedPreferences().getBoolean(NO_DVC_HEADROOM_AUTO, false)

    fun setNoDvcHeadroomAuto(auto: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(NO_DVC_HEADROOM_AUTO, auto) }
    }

    /** The headroom choice as [NO_DVC_HEADROOM_CHOICES_X10] lists it. */
    fun getNoDvcHeadroomChoiceX10(): Int =
        if (isNoDvcHeadroomAuto()) NO_DVC_HEADROOM_AUTO_X10 else (getNoDvcHeadroomDb() * 10f).toInt()

    fun setNoDvcHeadroomChoiceX10(choice: Int) {
        if (choice == NO_DVC_HEADROOM_AUTO_X10) {
            setNoDvcHeadroomAuto(true)
        } else {
            setNoDvcHeadroomAuto(false)
            setNoDvcHeadroomDb(choice / 10f)
        }
    }

    fun getNoDvcHeadroomDb(): Float {
        return SharedPreferences.getSharedPreferences().getFloat(NO_DVC_HEADROOM_DB, DEFAULT_NO_DVC_HEADROOM_DB).coerceIn(-12f, 0f)
    }

    fun setNoDvcHeadroomDb(db: Float) {
        SharedPreferences.getSharedPreferences().edit { putFloat(NO_DVC_HEADROOM_DB, db.coerceIn(-12f, 0f)) }
    }

    /**
     * Boolean per output, default false. Disables the headroom reduction on that output, like
     * Poweramp's per-output "No Headroom Gain" switch. The bare key is the old global value,
     * still read for an output that has no value of its own.
     */
    const val NO_DVC_HEADROOM_BYPASS = "no_dvc_headroom_bypass"

    fun noDvcHeadroomBypassKey(category: String) = "${NO_DVC_HEADROOM_BYPASS}_$category"

    fun isNoDvcHeadroomBypassFor(category: String): Boolean {
        val prefs = SharedPreferences.getSharedPreferences()
        val key = noDvcHeadroomBypassKey(category)
        return if (prefs.contains(key)) prefs.getBoolean(key, false) else prefs.getBoolean(NO_DVC_HEADROOM_BYPASS, false)
    }

    /** For the output in use now ([currentOutputCategory]). */
    fun isNoDvcHeadroomBypass(): Boolean = isNoDvcHeadroomBypassFor(currentOutputCategory)

    fun setNoDvcHeadroomBypass(bypass: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(noDvcHeadroomBypassKey(currentOutputCategory), bypass) }
    }
}
