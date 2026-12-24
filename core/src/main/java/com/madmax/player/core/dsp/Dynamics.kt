package com.madmax.player.core.dsp

import java.util.Locale
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.pow

/**
 * Choices and math for the output limiter and the compressor (MadMax's own design).
 *
 * Settings are stored as whole numbers so the settings popups can list them: dB values in
 * tenths of a dB, ratios in tenths (80 = 8:1), times in milliseconds. The compressor
 * defaults are the old fixed "night mode" settings: -20 dB, 8:1, 7 ms, 350 ms, +9.5 dB.
 */
object Dynamics {

    val LIMITER_CEILINGS_TENTHS_DB = intArrayOf(0, -1, -3, -5, -10, -20, -30)
    const val DEFAULT_LIMITER_CEILING = -3

    val LIMITER_RELEASES_MS = intArrayOf(20, 50, 80, 150, 300, 500)
    const val DEFAULT_LIMITER_RELEASE_MS = 80

    val COMP_THRESHOLDS_DB = intArrayOf(-40, -30, -24, -20, -16, -12, -8)
    const val DEFAULT_COMP_THRESHOLD_DB = -20

    val COMP_RATIOS_TENTHS = intArrayOf(15, 20, 30, 40, 80, 200)
    const val DEFAULT_COMP_RATIO_TENTHS = 80

    val COMP_ATTACKS_MS = intArrayOf(1, 3, 7, 15, 30)
    const val DEFAULT_COMP_ATTACK_MS = 7

    val COMP_RELEASES_MS = intArrayOf(50, 100, 200, 350, 700, 1000)
    const val DEFAULT_COMP_RELEASE_MS = 350

    val COMP_MAKEUPS_TENTHS_DB = intArrayOf(0, 30, 60, 95, 120)
    const val DEFAULT_COMP_MAKEUP_TENTHS_DB = 95

    /** [value] when it is one of [choices], otherwise [default]. */
    fun pick(value: Int, choices: IntArray, default: Int): Int = if (value in choices) value else default

    fun tenthsDb(tenths: Int): Float = tenths / 10f

    /** "-0.3 dB", "0 dB", "+9.5 dB". */
    fun tenthsDbLabel(tenths: Int): String {
        val sign = if (tenths > 0) "+" else ""
        val number = if (tenths % 10 == 0) (tenths / 10).toString()
        else String.format(Locale.US, "%.1f", tenths / 10f)
        return "$sign$number dB"
    }

    /** "8:1", "1.5:1". */
    fun ratioLabel(tenths: Int): String =
        (if (tenths % 10 == 0) (tenths / 10).toString() else String.format(Locale.US, "%.1f", tenths / 10f)) + ":1"

    /**
     * One-pole smoothing coefficient for a time constant of [ms] at [sampleRate]:
     * the envelope moves this fraction of the way to its target each sample.
     */
    fun onePole(ms: Float, sampleRate: Int): Float {
        if (ms <= 0f || sampleRate <= 0) return 1f
        return 1f - exp(-1.0 / (sampleRate * ms / 1000.0)).toFloat()
    }

    /**
     * Hard-knee compressor gain for a (linear) [envelope]: above [thresholdDb] the level rises
     * only 1/[ratio] dB per dB. Returns a linear gain in (0, 1].
     */
    fun compressorGain(envelope: Float, thresholdDb: Float, ratio: Float): Float {
        if (envelope <= 0f || ratio <= 1f) return 1f
        val inDb = 20f * log10(envelope)
        if (inDb <= thresholdDb) return 1f
        val outDb = thresholdDb + (inDb - thresholdDb) / ratio
        return 10f.pow((outDb - inDb) / 20f)
    }
}
