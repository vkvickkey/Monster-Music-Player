package com.madmax.player.preferences

import androidx.core.content.edit
import java.util.concurrent.atomic.AtomicInteger
import com.madmax.player.core.dsp.Dither
import com.madmax.player.core.dsp.Dynamics
import com.madmax.player.core.output.OutputBuffer
import com.madmax.player.core.output.OutputPcmFormat
import com.madmax.player.manager.SharedPreferences

object AudioPreferences {

    const val AUDIO_DECODER = "audio_decoder"
    const val GAPLESS_PLAYBACK = "gapless_playback"
    const val HIRES_OUTPUT = "hires_output"
    const val SKIP_SILENCE = "skip_silence"
    const val SKIP_SILENCE_THRESHOLD_DB = "skip_silence_threshold_db"
    const val DEFAULT_SKIP_SILENCE_THRESHOLD_DB = -60f
    const val CROSSFADE_DURATION = "crossfade_duration"
    const val CROSSFADE_ENABLED = "crossfade_enabled"
    const val CROSSFADE_MANUAL_SKIP = "crossfade_manual_skip"
    const val CROSSFADE_MANUAL_DURATION = "crossfade_manual_duration_ms"
    const val DECODE_BUFFER_SECONDS = "decode_buffer_seconds"
    const val TRACK_GAP_MS = "track_gap_ms"

    /** Manual-skip crossfade lengths offered; 0 = same as the automatic crossfade. */
    val MANUAL_CROSSFADE_CHOICES = longArrayOf(0L, 300L, 500L, 1000L, 1500L, 2000L, 3000L)

    /** Silence between tracks offered, in ms; 0 = gapless. */
    val TRACK_GAP_CHOICES = intArrayOf(0, 250, 500, 1000, 2000, 3000, 5000)
    const val IS_STEREO_DOWNMIX_FORCED = "is_stereo_downmix_forced"
    const val MONO_OUTPUT = "mono_output"
    const val CROSSFEED = "crossfeed"
    const val OUTPUT_LIMITER = "output_limiter"
    const val DITHER = "dither"
    const val DITHER_TYPE = "dither_type"
    const val DSD_OUTPUT_MODE = "dsd_output_mode"
    const val DSD_PCM_RATE = "dsd_pcm_rate"
    const val DSD_REMASTER = "dsd_remaster_rate"

    /** DSD remastering choices: off, DSD64 (DoP at 176.4 kHz), DSD128 (DoP at 352.8 kHz). */
    val DSD_REMASTER_CHOICES = intArrayOf(0, 176_400, 352_800)

    /** Rates DSD may be converted to when it is played as PCM. */
    val DSD_PCM_RATES = intArrayOf(88_200, 176_400)
    const val DEFAULT_DSD_PCM_RATE = 176_400

    /** DSD files are decoded to PCM (every output). */
    const val DSD_OUTPUT_PCM = 0

    /** DSD files go out as DoP through MadMax's USB DAC driver when the path is bit-exact. */
    const val DSD_OUTPUT_DOP = 1

    /**
     * Like [DSD_OUTPUT_DOP], but on the DAC's native (raw) DSD alt-setting when it offers one.
     * Off by default: not tried on a DAC yet.
     */
    const val DSD_OUTPUT_NATIVE = 2
    const val RESAMPLER_QUALITY = "resampler_quality"
    const val RESAMPLER_CUTOFF = "resampler_cutoff"
    const val RESAMPLER_TYPE = "resampler_type"
    const val RESAMPLER_PHASE = "resampler_phase"

    /** Resampler phase response (same numbers as the native code). Only SoX offers all three. */
    const val RESAMPLER_PHASE_LINEAR = 0
    const val RESAMPLER_PHASE_INTERMEDIATE = 1
    const val RESAMPLER_PHASE_MINIMUM = 2

    /** Resampler engines (same numbers as the native code): MadMax's own sinc, SoX (libsoxr), FFmpeg SWR. */
    const val RESAMPLER_TYPE_BUILT_IN = 0
    const val RESAMPLER_TYPE_SOX = 1
    const val RESAMPLER_TYPE_SWR = 2

    /** Default resampler passband edge: 99% of the lower Nyquist frequency (Poweramp Resampler screenshot match). */
    const val DEFAULT_RESAMPLER_CUTOFF = 0.99f

    /**
     * Resampler quality levels. The native resampler maps them to stopband attenuation:
     * FAST 80 dB, STANDARD 100 dB, HIGH 120 dB, ULTRA 150 dB (SoX "very high"-class).
     */
    const val RESAMPLER_QUALITY_FAST = 16
    const val RESAMPLER_QUALITY_STANDARD = 32
    const val RESAMPLER_QUALITY_HIGH = 64
    const val RESAMPLER_QUALITY_ULTRA = 128
    const val IS_USB_DAC = "is_usb_dac1"

    /** Fixed output sample rate in Hz, or [OUTPUT_SAMPLE_RATE_FOLLOW_TRACK]. */
    const val OUTPUT_SAMPLE_RATE = "output_sample_rate"
    const val OUTPUT_SAMPLE_RATE_FOLLOW_TRACK = 0

    /**
     * Bit mask of the sample rates Follow Track may use. Bit order matches
     * `SampleRatePolicy.STANDARD_RATES` in the engine module:
     * 44.1, 48, 88.2, 96, 176.4, 192, 352.8, 384, 705.6, 768 kHz.
     */
    const val ALLOWED_SAMPLE_RATES = "allowed_sample_rates"
    const val ALLOWED_SAMPLE_RATES_ALL = 0x3FF

    /** Prefer integer multiples of the track rate (44.1 kHz → 88.2 kHz, 48 kHz → 96 kHz). */
    const val PREFER_BASE_RATE = "prefer_base_rate"

    /** Request Android's bit-perfect mixer for USB outputs (Android 14+) and bypass all processing. */
    const val BIT_PERFECT = "bit_perfect"

    /**
     * Reopen the output at the next track's rate when gapless playback moves to a track with a
     * different sample rate (Follow Track). When off, the next track is resampled to the rate
     * already open, which keeps playback gapless.
     */
    const val GAPLESS_RATE_SWITCH = "gapless_rate_switch"

    /**
     * Bit depth requested from a USB DAC on the exclusive route: [USB_BIT_DEPTH_AUTO] picks the
     * deepest format the DAC offers; 16, 24 or 32 ask for that depth.
     */
    const val USB_BIT_DEPTH = "usb_bit_depth"
    const val USB_BIT_DEPTH_AUTO = 0

    /**
     * Configure the output settings automatically the first time each output device is used
     * (see `AudioAutoConfigurator` in the engine module). Later manual changes are kept.
     */
    const val AUTO_CONFIGURE_OUTPUTS = "auto_configure_outputs"

    /** String set of "type:product" keys of the output devices already configured. */
    const val AUTO_CONFIGURED_DEVICES = "auto_configured_devices"

    /**
     * The key used to store the user's chosen audio output sink.
     * The value is one of [SINK_AUDIO_TRACK], [SINK_AAUDIO], or [SINK_OBOE].
     */
    const val OUTPUT_SINK = "output_sink"

    /**
     * Let Android's system effects (MusicFX, Dolby, the maker's EQ, apps like Wavelet) attach to
     * MadMax's audio. Off by default: they change the sound and can force 48 kHz/16-bit.
     */
    const val ALLOW_SYSTEM_EFFECTS = "allow_system_effects"

    private const val FALLBACK_TO_SW_DECODER = "fallback_to_sw_decoder"

    const val FFT_RESOLUTION = "fft_resolution"

    // --------------------------------------------------------------------------------------------- //

    const val LOCAL_DECODER = 0

    /** Android's decoder for everything it can play, FFmpeg only for the rest (the default). */
    const val AUTOMATIC_DECODER = 2

    /** Set once the decoder setting has been moved to [AUTOMATIC_DECODER]. */
    private const val DECODER_AUTO_MIGRATED = "decoder_auto_migrated"
    const val FFMPEG = 1

    /** Standard Android AudioTrack pipeline — the safest and most compatible option. */
    const val SINK_AUDIO_TRACK = 0

    /**
     * AAudio direct-to-HAL path. Bypasses the AudioFlinger mixer for lower latency.
     * Requires API 26 (Android 8.0) or higher.
     */
    const val SINK_AAUDIO = 1

    /**
     * Oboe output path. Google's C++ audio library that automatically picks
     * AAudio on supported devices and falls back to OpenSL ES on older ones.
     */
    const val SINK_OBOE = 2

    /** Oboe forced onto its OpenSL ES backend (Android's older audio path). */
    const val SINK_OPENSL = 3

    const val FFT_RESOLUTION_VERY_LOW = 256
    const val FFT_RESOLUTION_LOW = 512
    const val FFT_RESOLUTION_NORMAL = 1024
    const val FFT_RESOLUTION_HIGH = 2048
    const val FFT_RESOLUTION_ULTRA = 4096

    /**
     * Default crossfade duration in milliseconds.
     */
    const val DEFAULT_CROSSFADE_DURATION = 3000L

    // --------------------------------------------------------------------------------------------- //

    fun setAudioDecoder(decoder: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(AUDIO_DECODER, decoder) }
    }

    /**
     * One-time move to [AUTOMATIC_DECODER]: the old list had no Automatic choice, so a saved
     * Android or FFmpeg pick was never a choice between all three. Runs once per install.
     */
    fun migrateDecoderToAutomaticOnce() {
        val prefs = SharedPreferences.getSharedPreferences()
        if (prefs.getBoolean(DECODER_AUTO_MIGRATED, false)) return
        prefs.edit {
            putInt(AUDIO_DECODER, AUTOMATIC_DECODER)
            putBoolean(DECODER_AUTO_MIGRATED, true)
        }
    }

    fun getAudioDecoder(): Int {
        return SharedPreferences.getSharedPreferences().getInt(AUDIO_DECODER, AUTOMATIC_DECODER)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setGaplessPlayback(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(GAPLESS_PLAYBACK, enabled) }
    }

    fun isGaplessPlaybackEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(GAPLESS_PLAYBACK, true)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setCrossfadeDuration(durationMs: Long) {
        SharedPreferences.getSharedPreferences().edit {
            putLong(CROSSFADE_DURATION, durationMs)
        }
    }

    fun getCrossfadeDuration(): Long {
        return SharedPreferences.getSharedPreferences()
            .getLong(CROSSFADE_DURATION, DEFAULT_CROSSFADE_DURATION)
    }

    fun setCrossfadeEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CROSSFADE_ENABLED, enabled) }
    }

    fun isCrossfadeEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CROSSFADE_ENABLED, true)
    }

    fun setCrossfadeManualSkip(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CROSSFADE_MANUAL_SKIP, enabled) }
    }

    /** 0 = use the automatic crossfade length for manual skips too. */
    fun getManualCrossfadeDuration(): Long =
        SharedPreferences.getSharedPreferences().getLong(CROSSFADE_MANUAL_DURATION, 0L).coerceIn(0L, 12_000L)

    fun setManualCrossfadeDuration(ms: Long) {
        SharedPreferences.getSharedPreferences().edit { putLong(CROSSFADE_MANUAL_DURATION, ms.coerceIn(0L, 12_000L)) }
    }

    /** Seconds of audio decoded ahead; 0 = automatic (by Hi-Res mode). See BufferPolicy. */
    fun getDecodeBufferSeconds(): Int =
        SharedPreferences.getSharedPreferences().getInt(DECODE_BUFFER_SECONDS, 0).coerceIn(0, 120)

    fun setDecodeBufferSeconds(seconds: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(DECODE_BUFFER_SECONDS, seconds.coerceIn(0, 120)) }
    }

    /** Silence inserted between tracks that follow each other without crossfade; 0 = gapless. */
    fun getTrackGapMs(): Int =
        SharedPreferences.getSharedPreferences().getInt(TRACK_GAP_MS, 0).coerceIn(0, 10_000)

    fun setTrackGapMs(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(TRACK_GAP_MS, ms.coerceIn(0, 10_000)) }
    }

    fun isCrossfadeManualSkipEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CROSSFADE_MANUAL_SKIP, true)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setHiresOutput(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(HIRES_OUTPUT, enabled) }
    }

    fun isHiresOutputEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(HIRES_OUTPUT, false)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setSkipSilence(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SKIP_SILENCE, enabled) }
    }

    fun isSkipSilenceEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SKIP_SILENCE, false)
    }

    /** Level below which skip silence treats audio as silent, in dBFS: −80 to −40, default −60. */
    fun getSkipSilenceThresholdDb(): Float = SharedPreferences.getSharedPreferences()
            .getFloat(SKIP_SILENCE_THRESHOLD_DB, DEFAULT_SKIP_SILENCE_THRESHOLD_DB).coerceIn(-80f, -40f)

    fun setSkipSilenceThresholdDb(db: Float) {
        SharedPreferences.getSharedPreferences().edit { putFloat(SKIP_SILENCE_THRESHOLD_DB, db.coerceIn(-80f, -40f)) }
    }

    // --------------------------------------------------------------------------------------------- //

    fun setFallbackToSoftwareDecoder(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(FALLBACK_TO_SW_DECODER, enabled) }
    }

    fun isFallbackToSoftwareDecoderEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(FALLBACK_TO_SW_DECODER, true)
    }

    // --------------------------------------------------------------------------------------------- //

    fun setIsStereoDownmixForced(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(IS_STEREO_DOWNMIX_FORCED, enabled) }
    }

    fun isStereoDownmixForced(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(IS_STEREO_DOWNMIX_FORCED, true)
    }

    // --------------------------------------------------------------------------------------------- //

    /** Sums stereo to mono at the end of the effects chain. */
    fun setMonoOutput(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(MONO_OUTPUT, enabled) }
    }

    fun isMonoOutputEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(MONO_OUTPUT, false)
    }

    /** Headphone crossfeed: mixes a little of each channel into the other, like speakers. */
    fun setCrossfeed(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CROSSFEED, enabled) }
    }

    fun isCrossfeedEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CROSSFEED, false)
    }

    /** Peak limiter that stops preamp and EQ boosts from clipping. */
    fun setOutputLimiter(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(OUTPUT_LIMITER, enabled) }
    }

    /**
     * On by default. The limiter only acts when something in the chain can push peaks past the
     * ceiling (EQ, preamp, effects, Night Mode), so with nothing switched on audio is untouched.
     */
    fun isOutputLimiterEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(OUTPUT_LIMITER, DEFAULT_OUTPUT_LIMITER)
    }

    const val DEFAULT_OUTPUT_LIMITER = true

    /**
     * Global DSP bypass: preamp, EQ, tone, every effect, Night Mode, karaoke and the limiter
     * stop at once (a 20 ms blend). Volume, fades, ReplayGain, resampling and speed still work.
     */
    const val DSP_BYPASS = "dsp_bypass"

    fun isDspBypassed(): Boolean = SharedPreferences.getSharedPreferences().getBoolean(DSP_BYPASS, false)

    fun setDspBypassed(bypassed: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DSP_BYPASS, bypassed) }
    }

    /**
     * Float64 mode: the EQ bands and tone shelves run as one 64-bit cascade, rounded to 32-bit
     * float once at the end instead of after every band. On by default to match Poweramp's 64-bit
     * internal EQ/tone processing.
     */
    const val DSP_FLOAT64 = "dsp_float64"

    fun isDspFloat64(): Boolean = SharedPreferences.getSharedPreferences().getBoolean(DSP_FLOAT64, true)

    fun setDspFloat64(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DSP_FLOAT64, enabled) }
    }

    /** Swap left and right at the end of the DSP chain. */
    const val CHANNEL_SWAP = "channel_swap"

    fun isChannelSwapEnabled(): Boolean = SharedPreferences.getSharedPreferences().getBoolean(CHANNEL_SWAP, false)

    fun setChannelSwap(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CHANNEL_SWAP, enabled) }
    }

    /** Limiter ceiling in tenths of a dB, one of `Dynamics.LIMITER_CEILINGS_TENTHS_DB` (core.dsp). */
    const val LIMITER_CEILING = "limiter_ceiling_tenths_db"

    /** Limiter release in ms, one of `Dynamics.LIMITER_RELEASES_MS`. */
    const val LIMITER_RELEASE = "limiter_release_ms"

    /** Compressor (the old night mode; on/off is EqualizerPreferences.NIGHT_MODE_ENABLED). */
    const val COMP_THRESHOLD = "compressor_threshold_db"
    const val COMP_RATIO = "compressor_ratio_tenths"
    const val COMP_ATTACK = "compressor_attack_ms"
    const val COMP_RELEASE = "compressor_release_ms"
    const val COMP_MAKEUP = "compressor_makeup_tenths_db"

    private fun choice(key: String, choices: IntArray, default: Int): Int =
        Dynamics.pick(SharedPreferences.getSharedPreferences().getInt(key, default), choices, default)

    private fun putChoice(key: String, value: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(key, value) }
    }

    fun getLimiterCeilingTenthsDb() = choice(LIMITER_CEILING, Dynamics.LIMITER_CEILINGS_TENTHS_DB, Dynamics.DEFAULT_LIMITER_CEILING)
    fun setLimiterCeilingTenthsDb(v: Int) = putChoice(LIMITER_CEILING, v)
    fun getLimiterReleaseMs() = choice(LIMITER_RELEASE, Dynamics.LIMITER_RELEASES_MS, Dynamics.DEFAULT_LIMITER_RELEASE_MS)
    fun setLimiterReleaseMs(v: Int) = putChoice(LIMITER_RELEASE, v)

    fun getCompThresholdDb() = choice(COMP_THRESHOLD, Dynamics.COMP_THRESHOLDS_DB, Dynamics.DEFAULT_COMP_THRESHOLD_DB)
    fun setCompThresholdDb(v: Int) = putChoice(COMP_THRESHOLD, v)
    fun getCompRatioTenths() = choice(COMP_RATIO, Dynamics.COMP_RATIOS_TENTHS, Dynamics.DEFAULT_COMP_RATIO_TENTHS)
    fun setCompRatioTenths(v: Int) = putChoice(COMP_RATIO, v)
    fun getCompAttackMs() = choice(COMP_ATTACK, Dynamics.COMP_ATTACKS_MS, Dynamics.DEFAULT_COMP_ATTACK_MS)
    fun setCompAttackMs(v: Int) = putChoice(COMP_ATTACK, v)
    fun getCompReleaseMs() = choice(COMP_RELEASE, Dynamics.COMP_RELEASES_MS, Dynamics.DEFAULT_COMP_RELEASE_MS)
    fun setCompReleaseMs(v: Int) = putChoice(COMP_RELEASE, v)
    fun getCompMakeupTenthsDb() = choice(COMP_MAKEUP, Dynamics.COMP_MAKEUPS_TENTHS_DB, Dynamics.DEFAULT_COMP_MAKEUP_TENTHS_DB)
    fun setCompMakeupTenthsDb(v: Int) = putChoice(COMP_MAKEUP, v)

    fun setSystemEffectsAllowed(allowed: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(ALLOW_SYSTEM_EFFECTS, allowed) }
    }

    fun isSystemEffectsAllowed(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(ALLOW_SYSTEM_EFFECTS, false)
    }

    /** TPDF dither when the output is 16-bit or 24-bit integer PCM. */
    fun setDither(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(DITHER, enabled) }
    }

    fun isDitherEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(DITHER, true)
    }

    /** One of `Dither.TYPE_*`: rectangular, triangular, high-pass triangular or a noise-shaped type. */
    fun getDitherType(): Int {
        val type = SharedPreferences.getSharedPreferences().getInt(DITHER_TYPE, Dither.DEFAULT_TYPE)
        return if (Dither.isValidType(type)) type else Dither.DEFAULT_TYPE
    }

    fun setDitherType(type: Int) {
        if (Dither.isValidType(type)) {
            SharedPreferences.getSharedPreferences().edit { putInt(DITHER_TYPE, type) }
        }
    }

    /** [DSD_OUTPUT_PCM], [DSD_OUTPUT_DOP] or [DSD_OUTPUT_NATIVE]. */
    fun getDsdOutputMode(): Int {
        val mode = SharedPreferences.getSharedPreferences().getInt(DSD_OUTPUT_MODE, DSD_OUTPUT_PCM)
        return if (mode == DSD_OUTPUT_DOP || mode == DSD_OUTPUT_NATIVE) mode else DSD_OUTPUT_PCM
    }

    /** Rate DSD is converted to when it plays as PCM: one of [DSD_PCM_RATES]. */
    fun getDsdPcmRate(): Int {
        val rate = SharedPreferences.getSharedPreferences().getInt(DSD_PCM_RATE, DEFAULT_DSD_PCM_RATE)
        return if (rate in DSD_PCM_RATES) rate else DEFAULT_DSD_PCM_RATE
    }

    fun setDsdPcmRate(rate: Int) {
        if (rate in DSD_PCM_RATES) {
            SharedPreferences.getSharedPreferences().edit { putInt(DSD_PCM_RATE, rate) }
        }
    }

    /** 0 = off, else the DoP PCM rate to remaster to: one of [DSD_REMASTER_CHOICES]. */
    fun getDsdRemasterRate(): Int {
        val rate = SharedPreferences.getSharedPreferences().getInt(DSD_REMASTER, 0)
        return if (rate in DSD_REMASTER_CHOICES) rate else 0
    }

    fun setDsdRemasterRate(rate: Int) {
        if (rate in DSD_REMASTER_CHOICES) {
            SharedPreferences.getSharedPreferences().edit { putInt(DSD_REMASTER, rate) }
        }
    }

    fun setDsdOutputMode(mode: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(DSD_OUTPUT_MODE, if (mode == DSD_OUTPUT_DOP || mode == DSD_OUTPUT_NATIVE) mode else DSD_OUTPUT_PCM)
        }
    }

    /**
     * Goes up on every resampler setting change, so the audio thread can notice with one read
     * and rebuild its resampler without looking at the preferences on every buffer.
     */
    private val resamplerVersionCounter = AtomicInteger(0)

    val resamplerVersion: Int
        get() = resamplerVersionCounter.get()

    /** Resampler settings were changed without the setters (e.g. reset to defaults). */
    fun onResamplerSettingsReplaced() {
        resamplerVersionCounter.incrementAndGet()
    }

    /** One of the RESAMPLER_TYPE_* constants. */
    fun setResamplerType(type: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(RESAMPLER_TYPE, type) }
        resamplerVersionCounter.incrementAndGet()
    }

    fun getResamplerType(): Int {
        return SharedPreferences.getSharedPreferences().getInt(RESAMPLER_TYPE, RESAMPLER_TYPE_SOX)
    }

    /** One of the RESAMPLER_QUALITY_* constants. */
    fun setResamplerQuality(quality: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(RESAMPLER_QUALITY, quality) }
        resamplerVersionCounter.incrementAndGet()
    }

    fun getResamplerQuality(): Int {
        return SharedPreferences.getSharedPreferences().getInt(RESAMPLER_QUALITY, RESAMPLER_QUALITY_HIGH)
    }

    /** Passband edge as a fraction of the lower Nyquist frequency, 0.80..0.995. */
    fun setResamplerCutoff(cutoff: Float) {
        SharedPreferences.getSharedPreferences().edit { putFloat(RESAMPLER_CUTOFF, cutoff.coerceIn(0.80f, 0.995f)) }
        resamplerVersionCounter.incrementAndGet()
    }

    /** One of the RESAMPLER_PHASE_* constants; SoX uses it, the other engines are linear phase. */
    fun setResamplerPhase(phase: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(RESAMPLER_PHASE, phase.coerceIn(RESAMPLER_PHASE_LINEAR, RESAMPLER_PHASE_MINIMUM))
        }
        resamplerVersionCounter.incrementAndGet()
    }

    fun getResamplerPhase(): Int {
        return SharedPreferences.getSharedPreferences().getInt(RESAMPLER_PHASE, RESAMPLER_PHASE_LINEAR)
    }

    fun getResamplerCutoff(): Float {
        return SharedPreferences.getSharedPreferences().getFloat(RESAMPLER_CUTOFF, DEFAULT_RESAMPLER_CUTOFF)
    }

    /**
     * Saves the user's chosen audio output sink, defaulting to [SINK_OPENSL] (`OpenSL ES Output`).
     *
     * @param sink One of [SINK_AUDIO_TRACK], [SINK_AAUDIO], [SINK_OBOE], or [SINK_OPENSL].
     */
    fun setOutputSink(sink: Int) {
        val valid = when (sink) {
            SINK_AUDIO_TRACK, SINK_AAUDIO, SINK_OBOE, SINK_OPENSL -> sink
            else -> SINK_OPENSL
        }
        SharedPreferences.getSharedPreferences().edit { putInt(OUTPUT_SINK, valid) }
    }

    /**
     * Returns the chosen Android audio output sink, defaulting to [SINK_OPENSL].
     */
    fun getOutputSink(): Int {
        val sink = SharedPreferences.getSharedPreferences().getInt(OUTPUT_SINK, SINK_OPENSL)
        return if (sink == SINK_AUDIO_TRACK || sink == SINK_AAUDIO || sink == SINK_OBOE || sink == SINK_OPENSL) sink
        else SINK_OPENSL
    }

    /** Convenience check — true when the user chose the AAudio output path. */
    fun isAaudioEnabled(): Boolean = getOutputSink() == SINK_AAUDIO

    /** Convenience check — true when the user chose the Oboe output path. */
    fun isOboeEnabled(): Boolean = getOutputSink() == SINK_OBOE

    /** Convenience check — true when the user chose OpenSL ES (Oboe on its OpenSL ES backend). */
    fun isOpenSlEnabled(): Boolean = getOutputSink() == SINK_OPENSL

    /** AAudio, Oboe or OpenSL ES: an output MadMax drives itself, with its DSP running on float. */
    fun isDirectOutputSelected(): Boolean = isAaudioEnabled() || isOboeEnabled() || isOpenSlEnabled()

    /**
     * Output buffer for Oboe, AAudio and OpenSL ES in milliseconds, one of
     * `OutputBuffer.PRESETS_MS` (core.output). The key once held a mode (0 = Normal, 1 = Low
     * latency); those values still read as 200 and 40 ms.
     */
    const val OUTPUT_BUFFER = "output_buffer_mode"

    fun getOutputBufferMs(): Int = OutputBuffer.msFromStored(
            SharedPreferences.getSharedPreferences().getInt(OUTPUT_BUFFER, OutputBuffer.NORMAL_MS))

    fun setOutputBufferMs(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(OUTPUT_BUFFER, OutputBuffer.msFromStored(ms)) }
    }

    /**
     * Sample format asked of AAudio, Oboe and OpenSL ES: `OutputPcmFormat.FLOAT` (default) or
     * 16/24/32-bit integer (core.output). A phone that refuses it gets float.
     */
    const val OUTPUT_PCM_FORMAT = "output_pcm_format"

    fun getOutputPcmFormat(): Int = OutputPcmFormat.fromStored(
            SharedPreferences.getSharedPreferences().getInt(OUTPUT_PCM_FORMAT, OutputPcmFormat.FLOAT))

    fun setOutputPcmFormat(format: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(OUTPUT_PCM_FORMAT, OutputPcmFormat.fromStored(format)) }
    }

    // --------------------------------------------------------------------------------------------- //

    fun setOutputSampleRate(rate: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(OUTPUT_SAMPLE_RATE, rate.coerceAtLeast(0)) }
    }

    fun getOutputSampleRate(): Int {
        return SharedPreferences.getSharedPreferences().getInt(OUTPUT_SAMPLE_RATE, OUTPUT_SAMPLE_RATE_FOLLOW_TRACK)
    }

    fun setAllowedSampleRates(mask: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(ALLOWED_SAMPLE_RATES, mask and ALLOWED_SAMPLE_RATES_ALL) }
    }

    fun getAllowedSampleRates(): Int {
        val mask = SharedPreferences.getSharedPreferences().getInt(ALLOWED_SAMPLE_RATES, ALLOWED_SAMPLE_RATES_ALL)
        // An empty mask would leave Follow Track with nothing to pick from.
        return if ((mask and ALLOWED_SAMPLE_RATES_ALL) == 0) ALLOWED_SAMPLE_RATES_ALL else mask
    }

    fun setPreferBaseRate(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(PREFER_BASE_RATE, enabled) }
    }

    fun isPreferBaseRateEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PREFER_BASE_RATE, true)
    }

    fun setBitPerfect(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(BIT_PERFECT, enabled) }
    }

    fun isBitPerfectEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(BIT_PERFECT, false)
    }

    fun setGaplessRateSwitch(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(GAPLESS_RATE_SWITCH, enabled) }
    }

    fun isGaplessRateSwitchEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(GAPLESS_RATE_SWITCH, true)
    }

    fun setAutoConfigureOutputs(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(AUTO_CONFIGURE_OUTPUTS, enabled) }
    }

    fun isAutoConfigureOutputsEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(AUTO_CONFIGURE_OUTPUTS, true)
    }

    /** Null until the list was first written (before the feature ever ran). */
    fun getAutoConfiguredDevices(): Set<String>? {
        return SharedPreferences.getSharedPreferences().getStringSet(AUTO_CONFIGURED_DEVICES, null)?.toSet()
    }

    /**
     * Forgets which outputs were auto-configured (keeps the list itself, so this isn't treated as
     * a first run): each output is configured once more the next time it is connected.
     */
    fun forgetAutoConfiguredDevices() {
        SharedPreferences.getSharedPreferences().edit { putStringSet(AUTO_CONFIGURED_DEVICES, HashSet()) }
    }

    fun addAutoConfiguredDevice(key: String) {
        val updated = (getAutoConfiguredDevices() ?: emptySet()) + key
        SharedPreferences.getSharedPreferences().edit { putStringSet(AUTO_CONFIGURED_DEVICES, HashSet(updated)) }
    }

    fun setUsbBitDepth(bits: Int) {
        val value = if (bits == 16 || bits == 24 || bits == 32) bits else USB_BIT_DEPTH_AUTO
        SharedPreferences.getSharedPreferences().edit { putInt(USB_BIT_DEPTH, value) }
    }

    /** 16, 24 or 32, or [USB_BIT_DEPTH_AUTO]. */
    fun getUsbBitDepth(): Int {
        val value = SharedPreferences.getSharedPreferences().getInt(USB_BIT_DEPTH, USB_BIT_DEPTH_AUTO)
        return if (value == 16 || value == 24 || value == 32) value else USB_BIT_DEPTH_AUTO
    }

    /** User-Agent sent with internet radio and other streams; empty = the default. */
    const val STREAM_USER_AGENT = "stream_user_agent"

    fun getStreamUserAgent(): String =
        SharedPreferences.getSharedPreferences().getString(STREAM_USER_AGENT, "").orEmpty()

    fun setStreamUserAgent(ua: String) {
        SharedPreferences.getSharedPreferences().edit { putString(STREAM_USER_AGENT, ua) }
    }

    /** Where USB DAC volume is applied: `UsbQuirks.VOLUME_*` (core.output); 0 = the DAC's own control. */
    const val USB_VOLUME_MODE = "usb_volume_mode"
    /** Milliseconds of silence sent ahead of the audio when the USB stream starts. */
    const val USB_WARMUP_MS = "usb_warmup_ms"
    /** Cap USB DAC output at 96 kHz / 24-bit for USB 1.1 (full-speed) links. */
    const val USB_FULL_SPEED = "usb_full_speed_compat"
    /** Set the DAC's own volume back to 0 dB when MadMax lets go of it. */
    const val USB_RESET_VOLUME = "usb_reset_volume_on_release"

    fun getUsbVolumeMode(): Int {
        val v = SharedPreferences.getSharedPreferences().getInt(USB_VOLUME_MODE, 0)
        return if (v in 0..2) v else 0
    }

    fun setUsbVolumeMode(mode: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(USB_VOLUME_MODE, if (mode in 0..2) mode else 0) }
    }

    fun getUsbWarmupMs(): Int =
        SharedPreferences.getSharedPreferences().getInt(USB_WARMUP_MS, 0).coerceIn(0, 2000)

    fun setUsbWarmupMs(ms: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(USB_WARMUP_MS, ms.coerceIn(0, 2000)) }
    }

    /** Seconds paused before the USB DAC is put to idle (zero-bandwidth); 0 = never. */
    const val USB_IDLE_RELEASE_S = "usb_idle_release_s"
    const val DEFAULT_USB_IDLE_RELEASE_S = 60

    fun getUsbIdleReleaseSeconds(): Int =
        SharedPreferences.getSharedPreferences().getInt(USB_IDLE_RELEASE_S, DEFAULT_USB_IDLE_RELEASE_S).coerceIn(0, 3600)

    fun setUsbIdleReleaseSeconds(seconds: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(USB_IDLE_RELEASE_S, seconds.coerceIn(0, 3600)) }
    }

    fun isUsbFullSpeedCompat(): Boolean =
        SharedPreferences.getSharedPreferences().getBoolean(USB_FULL_SPEED, false)

    fun setUsbFullSpeedCompat(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(USB_FULL_SPEED, enabled) }
    }

    fun isUsbResetVolumeOnRelease(): Boolean =
        SharedPreferences.getSharedPreferences().getBoolean(USB_RESET_VOLUME, true)

    fun setUsbResetVolumeOnRelease(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(USB_RESET_VOLUME, enabled) }
    }

    // --------------------------------------------------------------------------------------------- //

    fun setFftResolution(resolution: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(FFT_RESOLUTION, resolution) }
    }

    fun getFftResolution(): Int {
        return SharedPreferences.getSharedPreferences().getInt(FFT_RESOLUTION, FFT_RESOLUTION_NORMAL)
    }

    fun shouldShowProcessors(): Boolean {
        return isHiresOutputEnabled().not()
                || isAaudioEnabled()
                || isOboeEnabled()
                || isOpenSlEnabled()
    }

    /**
     * Should use USB DAC for audio output.
     */
    fun setUsbDac(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(IS_USB_DAC, enabled) }
    }

    fun isUsbDacEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(IS_USB_DAC, false)
    }
}
