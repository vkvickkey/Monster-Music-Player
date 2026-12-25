package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.core.dsp.Dynamics
import com.madmax.player.core.output.OutputBuffer
import com.madmax.player.core.output.OutputPcmFormat
import com.madmax.player.manager.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Per-output profiles (speaker, wired, Bluetooth, USB DAC): equalizer state plus the output
 * settings (output sink and buffer, sample rate, base-rate scaling, bit-perfect, gapless rate
 * switching, USB bit depth).
 *
 * When [PER_OUTPUT_PROFILES] is on, the engine saves the current state into the profile of the
 * output that is being left and loads the profile of the output that became active. Each profile
 * is one JSON string stored under [PROFILE_KEY_PREFIX] + category.
 */
object OutputProfilePreferences {

    const val PER_OUTPUT_PROFILES = "per_output_profiles"

    /** The output category the live equalizer state currently belongs to. */
    const val LAST_OUTPUT_CATEGORY = "output_profile_last_category"

    const val PROFILE_KEY_PREFIX = "output_profile_"

    const val CATEGORY_SPEAKER = "SPEAKER"
    const val CATEGORY_WIRED = "WIRED"
    const val CATEGORY_BLUETOOTH = "BLUETOOTH"
    const val CATEGORY_USB_DAC = "USB_DAC"

    private const val GRAPHIC_BAND_COUNT = 10

    private const val JSON_ENABLED = "enabled"
    private const val JSON_MODE = "mode"
    private const val JSON_PREAMP = "preamp"
    private const val JSON_BASS = "bass"
    private const val JSON_TREBLE = "treble"
    private const val JSON_BANDS = "bands"
    private const val JSON_PEQ = "peq"

    // Output settings stored per output since the output-engine upgrade. Profiles saved before
    // it lack these keys, and restoring such a profile leaves the current output settings alone.
    private const val JSON_OUT_RATE = "out_sample_rate"
    private const val JSON_OUT_BASE_RATE = "out_prefer_base_rate"
    private const val JSON_OUT_BIT_PERFECT = "out_bit_perfect"
    private const val JSON_OUT_RATE_SWITCH = "out_gapless_rate_switch"
    private const val JSON_OUT_USB_BITS = "out_usb_bit_depth"
    // Sample format, dither, limiter and volume (DVC) per output, as Poweramp keeps them.
    private const val JSON_OUT_HIRES = "out_hires_float"
    private const val JSON_OUT_DITHER = "out_dither"
    private const val JSON_OUT_DITHER_TYPE = "out_dither_type"
    private const val JSON_OUT_LIMITER = "out_limiter"
    private const val JSON_OUT_LIMITER_CEILING = "out_limiter_ceiling_tenths_db"
    private const val JSON_OUT_LIMITER_RELEASE = "out_limiter_release_ms"
    private const val JSON_OUT_CHANNEL_SWAP = "out_channel_swap"
    private const val JSON_OUT_SINK = "out_sink"
    private const val JSON_OUT_BUFFER = "out_buffer_mode"
    private const val JSON_OUT_PCM_FORMAT = "out_pcm_format"
    private const val JSON_DVC = "dvc_enabled"
    private const val JSON_DVC_VOLUME = "dvc_volume"
    private const val JSON_DVC_BOOST = "dvc_max_boost"
    private const val JSON_DVC_SMOOTH_EQ = "dvc_smooth_eq"
    private const val JSON_NO_DVC_HEADROOM_DB = "no_dvc_headroom_db"
    private const val JSON_NO_DVC_HEADROOM_BYPASS = "no_dvc_headroom_bypass"
    private const val JSON_PAUSE_ON_DUCK = "pause_on_duck"
    private const val JSON_VIZ_DELAY_MS = "viz_delay_ms"

    val CATEGORIES = listOf(CATEGORY_SPEAKER, CATEGORY_WIRED, CATEGORY_BLUETOOTH, CATEGORY_USB_DAC)

    /** Categories that have saved settings. */
    fun savedCategories(): List<String> = CATEGORIES.filter { getProfile(it) != null }

    /** Forgets [category]'s saved settings; the output starts from the current ones next time. */
    fun forgetProfile(category: String) {
        SharedPreferences.getSharedPreferences().edit { remove(PROFILE_KEY_PREFIX + category) }
    }

    fun forgetAllProfiles() {
        SharedPreferences.getSharedPreferences().edit {
            CATEGORIES.forEach { remove(PROFILE_KEY_PREFIX + it) }
        }
    }

    fun setPerOutputProfilesEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(PER_OUTPUT_PROFILES, enabled)
            // Forget which output owned the live EQ so a later re-enable never swaps on stale state.
            if (!enabled) remove(LAST_OUTPUT_CATEGORY)
        }
    }

    fun isPerOutputProfilesEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PER_OUTPUT_PROFILES, false)
    }

    fun setLastCategory(category: String?) {
        SharedPreferences.getSharedPreferences().edit { putString(LAST_OUTPUT_CATEGORY, category) }
    }

    fun getLastCategory(): String? {
        return SharedPreferences.getSharedPreferences().getString(LAST_OUTPUT_CATEGORY, null)
    }

    fun getProfile(category: String): String? {
        return SharedPreferences.getSharedPreferences().getString(PROFILE_KEY_PREFIX + category, null)
    }

    fun setProfile(category: String, json: String) {
        SharedPreferences.getSharedPreferences().edit { putString(PROFILE_KEY_PREFIX + category, json) }
    }

    /**
     * Saves the current equalizer state from [EqualizerPreferences] into [category]'s profile.
     */
    fun saveCurrentInto(category: String) {
        val json = JSONObject()
        json.put(JSON_ENABLED, EqualizerPreferences.isEqEnabled())
        json.put(JSON_MODE, EqualizerPreferences.getEqMode())
        json.put(JSON_PREAMP, EqualizerPreferences.getPreampDb().toDouble())
        json.put(JSON_BASS, EqualizerPreferences.getBassDb().toDouble())
        json.put(JSON_TREBLE, EqualizerPreferences.getTrebleDb().toDouble())
        val bands = JSONArray()
        EqualizerPreferences.getAllBandGains().forEach { bands.put(it.toDouble()) }
        json.put(JSON_BANDS, bands)
        EqualizerPreferences.getPeqBandsRaw()?.let { json.put(JSON_PEQ, it) }
        json.put(JSON_OUT_RATE, AudioPreferences.getOutputSampleRate())
        json.put(JSON_OUT_BASE_RATE, AudioPreferences.isPreferBaseRateEnabled())
        json.put(JSON_OUT_BIT_PERFECT, AudioPreferences.isBitPerfectEnabled())
        json.put(JSON_OUT_RATE_SWITCH, AudioPreferences.isGaplessRateSwitchEnabled())
        json.put(JSON_OUT_USB_BITS, AudioPreferences.getUsbBitDepth())
        json.put(JSON_OUT_HIRES, AudioPreferences.isHiresOutputEnabled())
        json.put(JSON_OUT_DITHER, AudioPreferences.isDitherEnabled())
        json.put(JSON_OUT_DITHER_TYPE, AudioPreferences.getDitherType())
        json.put(JSON_OUT_LIMITER, AudioPreferences.isOutputLimiterEnabled())
        json.put(JSON_OUT_LIMITER_CEILING, AudioPreferences.getLimiterCeilingTenthsDb())
        json.put(JSON_OUT_LIMITER_RELEASE, AudioPreferences.getLimiterReleaseMs())
        json.put(JSON_OUT_CHANNEL_SWAP, AudioPreferences.isChannelSwapEnabled())
        json.put(JSON_OUT_SINK, AudioPreferences.getOutputSink())
        json.put(JSON_OUT_BUFFER, AudioPreferences.getOutputBufferMs())
        json.put(JSON_OUT_PCM_FORMAT, AudioPreferences.getOutputPcmFormat())
        json.put(JSON_DVC, PlaybackPreferences.isDvcEnabled())
        json.put(JSON_DVC_VOLUME, PlaybackPreferences.getDvcVolume())
        json.put(JSON_DVC_BOOST, PlaybackPreferences.getDvcMaxBoostDb().toDouble())
        json.put(JSON_DVC_SMOOTH_EQ, PlaybackPreferences.isDvcSmoothEq())
        json.put(JSON_NO_DVC_HEADROOM_DB, PlaybackPreferences.getNoDvcHeadroomDb().toDouble())
        json.put(JSON_NO_DVC_HEADROOM_BYPASS, PlaybackPreferences.isNoDvcHeadroomBypassFor(category))
        json.put(JSON_PAUSE_ON_DUCK, PlaybackPreferences.isPauseOnDuckEnabled())
        json.put(JSON_VIZ_DELAY_MS, VisualizerPreferences.getLatencyOffsetMs())
        setProfile(category, json.toString())
    }

    /**
     * Writes [category]'s saved profile into [EqualizerPreferences] in a single batch so the
     * existing preference listeners re-apply it. Only keys whose value actually changes fire
     * listeners, and none of those listeners write equalizer preferences back, so this cannot
     * recurse.
     *
     * @return false when [category] has no saved profile yet (the current values are kept).
     */
    fun restoreInto(category: String): Boolean {
        val raw = getProfile(category) ?: return false
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return false

        SharedPreferences.getSharedPreferences().edit {
            putBoolean(EqualizerPreferences.EQ_ENABLED, json.optBoolean(JSON_ENABLED, true))
            putString(EqualizerPreferences.EQ_MODE,
                      json.optString(JSON_MODE, EqualizerPreferences.EQ_MODE_GRAPHIC))
            putFloat(EqualizerPreferences.PREAMP_DB,
                     json.optDouble(JSON_PREAMP, 0.0).toFloat().coerceIn(-15f, 15f))
            putFloat(EqualizerPreferences.BASS_DB,
                     json.optDouble(JSON_BASS, 0.0).toFloat().coerceIn(-12f, 12f))
            putFloat(EqualizerPreferences.TREBLE_DB,
                     json.optDouble(JSON_TREBLE, 0.0).toFloat().coerceIn(-12f, 12f))

            val bands = json.optJSONArray(JSON_BANDS)
            for (i in 0 until GRAPHIC_BAND_COUNT) {
                val gain = bands?.optDouble(i, 0.0)?.toFloat() ?: 0f
                putFloat(EqualizerPreferences.EQ_BAND_KEY_PREFIX + i,
                         (if (gain.isNaN()) 0f else gain).coerceIn(-15f, 15f))
            }

            if (json.has(JSON_PEQ)) {
                putString(EqualizerPreferences.PEQ_BANDS_RAW, json.optString(JSON_PEQ))
            } else {
                remove(EqualizerPreferences.PEQ_BANDS_RAW)
            }

            // Output settings; they apply when the output is next opened (next track or seek).
            if (json.has(JSON_OUT_RATE)) {
                putInt(AudioPreferences.OUTPUT_SAMPLE_RATE, json.optInt(JSON_OUT_RATE, 0).coerceAtLeast(0))
            }
            if (json.has(JSON_OUT_BASE_RATE)) {
                putBoolean(AudioPreferences.PREFER_BASE_RATE, json.optBoolean(JSON_OUT_BASE_RATE, true))
            }
            if (json.has(JSON_OUT_BIT_PERFECT)) {
                putBoolean(AudioPreferences.BIT_PERFECT, json.optBoolean(JSON_OUT_BIT_PERFECT, false))
            }
            if (json.has(JSON_OUT_RATE_SWITCH)) {
                putBoolean(AudioPreferences.GAPLESS_RATE_SWITCH, json.optBoolean(JSON_OUT_RATE_SWITCH, true))
            }
            if (json.has(JSON_OUT_USB_BITS)) {
                val bits = json.optInt(JSON_OUT_USB_BITS, AudioPreferences.USB_BIT_DEPTH_AUTO)
                putInt(AudioPreferences.USB_BIT_DEPTH,
                       if (bits == 16 || bits == 24 || bits == 32) bits else AudioPreferences.USB_BIT_DEPTH_AUTO)
            }
            if (json.has(JSON_OUT_HIRES)) {
                putBoolean(AudioPreferences.HIRES_OUTPUT, json.optBoolean(JSON_OUT_HIRES, false))
            }
            if (json.has(JSON_OUT_DITHER)) {
                putBoolean(AudioPreferences.DITHER, json.optBoolean(JSON_OUT_DITHER, false))
            }
            if (json.has(JSON_OUT_DITHER_TYPE)) {
                putInt(AudioPreferences.DITHER_TYPE, json.optInt(JSON_OUT_DITHER_TYPE, 1).coerceIn(0, 8))
            }
            if (json.has(JSON_OUT_LIMITER)) {
                putBoolean(AudioPreferences.OUTPUT_LIMITER, json.optBoolean(JSON_OUT_LIMITER, AudioPreferences.DEFAULT_OUTPUT_LIMITER))
            }
            // Profiles saved before these existed keep the current values.
            if (json.has(JSON_OUT_LIMITER_CEILING)) {
                putInt(AudioPreferences.LIMITER_CEILING, Dynamics.pick(json.optInt(JSON_OUT_LIMITER_CEILING),
                        Dynamics.LIMITER_CEILINGS_TENTHS_DB, Dynamics.DEFAULT_LIMITER_CEILING))
            }
            if (json.has(JSON_OUT_LIMITER_RELEASE)) {
                putInt(AudioPreferences.LIMITER_RELEASE, Dynamics.pick(json.optInt(JSON_OUT_LIMITER_RELEASE),
                        Dynamics.LIMITER_RELEASES_MS, Dynamics.DEFAULT_LIMITER_RELEASE_MS))
            }
            // Swap is rarely wanted; a profile from before it was saved means "not swapped",
            // otherwise swap would leak from one output into the next and get saved there.
            putBoolean(AudioPreferences.CHANNEL_SWAP, json.optBoolean(JSON_OUT_CHANNEL_SWAP, false))
            // Output engine per device, like using OpenSL ES on the speaker and AAudio on
            // headphones. A change rebuilds the player (see MadMaxPlayerService); unchanged
            // values fire no listener. A USB DAC always uses its own driver regardless.
            if (json.has(JSON_OUT_SINK)) {
                val sink = json.optInt(JSON_OUT_SINK, AudioPreferences.SINK_AUDIO_TRACK)
                putInt(AudioPreferences.OUTPUT_SINK,
                       if (sink in AudioPreferences.SINK_AUDIO_TRACK..AudioPreferences.SINK_OPENSL) sink
                       else AudioPreferences.SINK_AUDIO_TRACK)
            }
            if (json.has(JSON_OUT_BUFFER)) {
                // Older profiles hold a mode (0/1); msFromStored reads both kinds.
                putInt(AudioPreferences.OUTPUT_BUFFER,
                       OutputBuffer.msFromStored(json.optInt(JSON_OUT_BUFFER, OutputBuffer.NORMAL_MS)))
            }
            if (json.has(JSON_OUT_PCM_FORMAT)) {
                putInt(AudioPreferences.OUTPUT_PCM_FORMAT,
                       OutputPcmFormat.fromStored(json.optInt(JSON_OUT_PCM_FORMAT, OutputPcmFormat.FLOAT)))
            }
            if (json.has(JSON_DVC_VOLUME)) {
                putInt(PlaybackPreferences.DVC_VOLUME, json.optInt(JSON_DVC_VOLUME, PlaybackPreferences.DEFAULT_DVC_VOLUME).coerceIn(0, 100))
            }
            if (json.has(JSON_DVC_BOOST)) {
                putFloat(PlaybackPreferences.DVC_MAX_BOOST_DB,
                         json.optDouble(JSON_DVC_BOOST, 0.0).toFloat().coerceIn(0f, PlaybackPreferences.MAX_DVC_BOOST_DB))
            }
            if (json.has(JSON_DVC_SMOOTH_EQ)) {
                putBoolean(PlaybackPreferences.DVC_SMOOTH_EQ, json.optBoolean(JSON_DVC_SMOOTH_EQ, false))
            }
            if (json.has(JSON_NO_DVC_HEADROOM_DB)) {
                putFloat(PlaybackPreferences.NO_DVC_HEADROOM_DB,
                         json.optDouble(JSON_NO_DVC_HEADROOM_DB, 0.0).toFloat().coerceIn(-12f, 0f))
            }
            if (json.has(JSON_NO_DVC_HEADROOM_BYPASS)) {
                putBoolean(PlaybackPreferences.noDvcHeadroomBypassKey(category),
                           json.optBoolean(JSON_NO_DVC_HEADROOM_BYPASS, false))
            }
            if (json.has(JSON_PAUSE_ON_DUCK)) {
                putBoolean(PlaybackPreferences.PAUSE_ON_DUCK, json.optBoolean(JSON_PAUSE_ON_DUCK, false))
            }
            if (json.has(JSON_VIZ_DELAY_MS)) {
                putInt(VisualizerPreferences.LATENCY_OFFSET_MS,
                       json.optInt(JSON_VIZ_DELAY_MS, 0)
                           .coerceIn(VisualizerPreferences.LATENCY_OFFSET_MIN_MS, VisualizerPreferences.LATENCY_OFFSET_MAX_MS))
            }
            if (json.has(JSON_DVC)) {
                putBoolean(PlaybackPreferences.DVC_ENABLED, json.optBoolean(JSON_DVC, false))
            }
        }
        return true
    }
}
