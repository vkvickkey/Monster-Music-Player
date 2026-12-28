package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.manager.SharedPreferences

/**
 * "Reset audio settings": puts every setting that changes the sound or the output back to how a
 * fresh install starts. The keys are removed (not overwritten), so every getter falls back to its
 * own default, and every preference listener fires, so the engine follows at once.
 *
 * Kept: saved per-output/per-device profiles and the switch for them, equalizer presets,
 * MadMax's USB driver switch and its compatibility fixes for a DAC (volume mode, warm-up, full
 * speed, volume reset, idle release), and playback behaviour (resume, headset buttons, queue).
 * `AudioSettingsResetTest` makes sure every audio key is either reset or kept on purpose.
 */
object AudioSettingsReset {

    /** Keys put back to their defaults. */
    val KEYS: Set<String> = setOf(
            // Decoder, output and sample rates
            AudioPreferences.AUDIO_DECODER, "fallback_to_sw_decoder",
            AudioPreferences.HIRES_OUTPUT, AudioPreferences.OUTPUT_SINK, AudioPreferences.OUTPUT_BUFFER,
            AudioPreferences.OUTPUT_PCM_FORMAT, AudioPreferences.OUTPUT_SAMPLE_RATE,
            AudioPreferences.ALLOWED_SAMPLE_RATES, AudioPreferences.PREFER_BASE_RATE, AudioPreferences.BIT_PERFECT,
            AudioPreferences.GAPLESS_RATE_SWITCH, AudioPreferences.USB_BIT_DEPTH,
            AudioPreferences.AUTO_CONFIGURE_OUTPUTS, AudioPreferences.ALLOW_SYSTEM_EFFECTS,
            AudioPreferences.DSD_OUTPUT_MODE, AudioPreferences.DSD_PCM_RATE, AudioPreferences.DSD_REMASTER,
            // Resampler and dither
            AudioPreferences.RESAMPLER_TYPE, AudioPreferences.RESAMPLER_QUALITY, AudioPreferences.RESAMPLER_PHASE,
            AudioPreferences.RESAMPLER_CUTOFF, AudioPreferences.DITHER, AudioPreferences.DITHER_TYPE,
            // DSP switches, limiter, Night Mode compressor, channels
            AudioPreferences.DSP_BYPASS, AudioPreferences.DSP_FLOAT64, AudioPreferences.OUTPUT_LIMITER,
            AudioPreferences.LIMITER_CEILING, AudioPreferences.LIMITER_RELEASE, AudioPreferences.COMP_THRESHOLD,
            AudioPreferences.COMP_RATIO, AudioPreferences.COMP_ATTACK, AudioPreferences.COMP_RELEASE,
            AudioPreferences.COMP_MAKEUP, AudioPreferences.CROSSFEED, AudioPreferences.MONO_OUTPUT,
            AudioPreferences.CHANNEL_SWAP, AudioPreferences.IS_STEREO_DOWNMIX_FORCED,
            // Gapless, crossfade, silence
            AudioPreferences.GAPLESS_PLAYBACK, AudioPreferences.SKIP_SILENCE, AudioPreferences.SKIP_SILENCE_THRESHOLD_DB,
            AudioPreferences.CROSSFADE_ENABLED,
            AudioPreferences.CROSSFADE_DURATION, AudioPreferences.CROSSFADE_MANUAL_SKIP,
            AudioPreferences.CROSSFADE_MANUAL_DURATION, AudioPreferences.DECODE_BUFFER_SECONDS,
            AudioPreferences.TRACK_GAP_MS,
            // Volume (DVC), headroom, fades
            PlaybackPreferences.DVC_ENABLED, PlaybackPreferences.DVC_BLUETOOTH, PlaybackPreferences.DVC_VOLUME,
            PlaybackPreferences.DVC_MAX_BOOST_DB, PlaybackPreferences.DVC_KEY_STEP, PlaybackPreferences.DVC_SMOOTH_EQ,
            PlaybackPreferences.DVC_COMPENSATE_VOLUME,
            PlaybackPreferences.NO_DVC_HEADROOM_DB, PlaybackPreferences.NO_DVC_HEADROOM_AUTO,
            PlaybackPreferences.NO_DVC_HEADROOM_BYPASS, PlaybackPreferences.FADE_IN_DURATION,
            PlaybackPreferences.FADE_OUT_DURATION, PlaybackPreferences.SEEK_FADE_DURATION,
            PlaybackPreferences.FADE_CURVE, PlaybackPreferences.CROSSFADE_CURVE,
            // Equalizer, tone, ReplayGain, stereo, speed
            EqualizerPreferences.EQ_ENABLED, EqualizerPreferences.EQ_MODE, EqualizerPreferences.PEQ_BANDS_RAW,
            EqualizerPreferences.GRAPHIC_BAND_COUNT, EqualizerPreferences.PREAMP_DB, EqualizerPreferences.BASS_DB,
            EqualizerPreferences.TREBLE_DB, EqualizerPreferences.BASS_FREQ_HZ, EqualizerPreferences.TREBLE_FREQ_HZ,
            EqualizerPreferences.BASS_Q_X100, EqualizerPreferences.TREBLE_Q_X100, EqualizerPreferences.BALANCE,
            EqualizerPreferences.STEREO_WIDTH, EqualizerPreferences.TAPE_SATURATION_DRIVE,
            EqualizerPreferences.KARAOKE_MODE_ENABLED, EqualizerPreferences.NIGHT_MODE_ENABLED,
            EqualizerPreferences.REVERB_MIX, EqualizerPreferences.REVERB_DECAY, EqualizerPreferences.REVERB_DAMP,
            EqualizerPreferences.REVERB_SIZE, EqualizerPreferences.PITCH, EqualizerPreferences.PLAYBACK_SPEED,
            EqualizerPreferences.PITCH_SPEED_LOCKED, EqualizerPreferences.AUTO_REPLAY_GAIN_ENABLED,
            EqualizerPreferences.REPLAY_GAIN_MODE, EqualizerPreferences.REPLAY_GAIN_PREAMP,
            EqualizerPreferences.REPLAY_GAIN_UNTAGGED, EqualizerPreferences.REPLAY_GAIN_PEAK_PROTECTION,
            EqualizerPreferences.EQ_LAST_PRESET_ID
    )

    /** Every key starting with one of these is reset too (EQ bands, effects). */
    val PREFIXES: List<String> = listOf(
            EqualizerPreferences.EQ_BAND_KEY_PREFIX, EqualizerPreferences.GRAPHIC_GAINS_KEY_PREFIX, "effects_")

    /** Audio keys left alone on purpose (see the class comment). */
    val KEPT: Set<String> = setOf(
            AudioPreferences.IS_USB_DAC, AudioPreferences.USB_VOLUME_MODE, AudioPreferences.USB_WARMUP_MS,
            AudioPreferences.USB_FULL_SPEED, AudioPreferences.USB_RESET_VOLUME, AudioPreferences.USB_IDLE_RELEASE_S,
            AudioPreferences.AUTO_CONFIGURED_DEVICES, "decoder_auto_migrated",
            AudioPreferences.STREAM_USER_AGENT, AudioPreferences.FFT_RESOLUTION,
            PlaybackPreferences.DVC_SAVED_SYSTEM_VOLUME,
            EqualizerPreferences.EQ_SHOW_LABELS, EqualizerPreferences.EQ_AUTO_SAVE_PRESET,
            EqualizerPreferences.PRESETS_LIST_TYPE, EqualizerPreferences.PER_TRACK_EQ_BINDINGS)

    /**
     * True for a setting that changes the sound, the output or what Audio Info shows (reset or
     * kept keys, output profiles), so Audio Info is read again when it changes.
     */
    fun isAudioKey(key: String?): Boolean = key != null && (key in KEYS || key in KEPT ||
            PREFIXES.any { key.startsWith(it) } || key.startsWith("per_") || key.startsWith("output_profile_"))

    /** The stored keys [reset] removes. */
    fun keysToRemove(stored: Collection<String>): List<String> =
        stored.filter { it in KEYS || PREFIXES.any { p -> it.startsWith(p) } }

    /** Resets to a fresh install's settings (every effect off). Returns how many stored settings changed. */
    fun reset(): Int {
        val prefs = SharedPreferences.getSharedPreferences()
        val keys = keysToRemove(prefs.all.keys)
        prefs.edit { keys.forEach { remove(it) } }
        return keys.size
    }
}
