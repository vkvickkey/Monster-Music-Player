package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.core.dsp.Dither
import com.madmax.player.manager.SharedPreferences

/**
 * MadMax's "best sound" settings, the same for every track and every file type (MP3, M4A,
 * FLAC, ...):
 * - Decoder: FFmpeg for everything it can decode (Android's decoder only as the fallback).
 * - Resampler: SoX at its highest quality.
 * - Dither: on, triangular (TPDF), used whenever the output has fewer bits than the audio.
 * - Output limiter: on, so the effects and EQ never clip.
 * - Sound: the user's own FxSound "General" settings from their PC (five effects + 15-band EQ),
 *   with the FxSound switch on.
 * Per-output choices (sample rate, Hi-Res, bit-perfect, USB bit depth) are left to the output
 * auto-configuration, which the app runs right after [apply].
 *
 * Applied once on each install and once after the update that adds a new [VERSION], and again
 * whenever the user taps "Apply best sound". Anything changed by hand afterwards stays.
 */
object BestSoundPreferences {

    /** Raise when the profile changes, so updated installs get it once more. */
    const val VERSION = 2

    private const val APPLIED_VERSION = "best_sound_applied_version"

    /**
     * Raise when the per-output rules change (v2: speaker and Bluetooth run at the phone's own
     * rate, converted by SoX), so every output is configured once more with the new rules.
     */
    const val OUTPUT_RULES_VERSION = 2

    private const val OUTPUT_RULES_APPLIED = "best_sound_output_rules_version"

    fun isOutputRulesDue(): Boolean =
            SharedPreferences.getSharedPreferences().getInt(OUTPUT_RULES_APPLIED, 0) < OUTPUT_RULES_VERSION

    fun markOutputRulesApplied() {
        SharedPreferences.getSharedPreferences().edit { putInt(OUTPUT_RULES_APPLIED, OUTPUT_RULES_VERSION) }
    }

    /** True when this install hasn't had [VERSION] of the profile yet. */
    fun isDue(): Boolean = SharedPreferences.getSharedPreferences().getInt(APPLIED_VERSION, 0) < VERSION

    fun apply() {
        AudioPreferences.setAudioDecoder(AudioPreferences.FFMPEG)
        AudioPreferences.setResamplerType(AudioPreferences.RESAMPLER_TYPE_SOX)
        AudioPreferences.setResamplerQuality(AudioPreferences.RESAMPLER_QUALITY_ULTRA)
        AudioPreferences.setDitherType(Dither.TYPE_TRIANGULAR)
        AudioPreferences.setDither(true)
        AudioPreferences.setOutputLimiter(true)
        FxSoundPreferences.applySound(FxSoundPreferences.myPcGeneral())
        SharedPreferences.getSharedPreferences().edit { putInt(APPLIED_VERSION, VERSION) }
    }
}
