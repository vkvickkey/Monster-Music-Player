package com.madmax.player.core.signal

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/**
 * Integrates an average Hann-windowed one-sided power spectrum into the 31 ISO 1/3-octave bands
 * (20 Hz to 20 kHz) and computes a quietest-block noise-floor estimate in dBFS.
 *
 * Uses the same Parseval normalization divisor as [BandEnergyMeter] so band levels correspond
 * to true RMS power in dBFS.
 */
object ThirdOctaveBands {

    private const val MIN_DB = -120f
    private const val HALF_THIRD_OCTAVE_RATIO = 1.122462048309373 // 2^(1/6)

    /** ISO 1/3-octave center frequencies in Hz (31 bands). */
    val CENTER_FREQUENCIES_HZ: FloatArray = floatArrayOf(
            20f, 25f, 31.5f, 40f, 50f, 63f, 80f, 100f, 125f, 160f, 200f,
            250f, 315f, 400f, 500f, 630f, 800f, 1000f, 1250f, 1600f, 2000f,
            2500f, 3150f, 4000f, 5000f, 6300f, 8000f, 10000f, 12500f, 16000f, 20000f
    )

    /**
     * Computes 31 band levels in dBFS from [avgPower] (length `fftSize / 2 + 1`).
     * Bands completely above Nyquist return [MIN_DB].
     */
    fun computeDb(avgPower: DoubleArray, sampleRate: Int, fftSize: Int): FloatArray {
        if (avgPower.isEmpty() || sampleRate <= 0 || fftSize <= 0) {
            return FloatArray(CENTER_FREQUENCIES_HZ.size) { MIN_DB }
        }
        val binHz = sampleRate.toDouble() / fftSize
        val maxBin = avgPower.size - 1
        val nyquist = sampleRate / 2.0

        return FloatArray(CENTER_FREQUENCIES_HZ.size) { i ->
            val center = CENTER_FREQUENCIES_HZ[i].toDouble()
            val lowHz = center / HALF_THIRD_OCTAVE_RATIO
            val highHz = center * HALF_THIRD_OCTAVE_RATIO
            if (lowHz >= nyquist) return@FloatArray MIN_DB

            val startBin = max(1, kotlin.math.ceil(lowHz / binHz).toInt())
            val endBin = kotlin.math.min(maxBin, kotlin.math.floor(highHz / binHz).toInt())

            val rawPower = if (endBin >= startBin) {
                var sum = 0.0
                for (k in startBin..endBin) sum += avgPower[k]
                sum
            } else {
                // At low frequencies a 1/3-octave band can be narrower than one FFT bin:
                // sample the nearest valid bin proportionally to avoid empty holes.
                val nearest = (center / binHz).toInt().coerceIn(1, maxBin)
                avgPower[nearest]
            }
            val rmsSq = rawPower / BandEnergyMeter.HANN_POWER_TO_RMS_DIVISOR
            if (rmsSq > 0.0) max(MIN_DB, (10.0 * log10(rmsSq)).toFloat()) else MIN_DB
        }
    }

    /**
     * Estimates the track noise floor in dBFS from per-block RMS values (scaled by `sqrt(2)` as
     * produced by `AudioAnalyzer`'s DR block accumulator). Uses the quietest non-silent block;
     * falls back to `null` when no non-silent blocks exist.
     */
    fun estimateNoiseFloorDb(blockRmsScaledBySqrt2: Iterable<Float>): Float? {
        var quietest = Double.POSITIVE_INFINITY
        for (v in blockRmsScaledBySqrt2) {
            val rms = v.toDouble() / 2.0.pow(0.5)
            if (rms > 0.0 && rms < quietest) quietest = rms
        }
        if (!quietest.isFinite() || quietest <= 0.0) return null
        return max(MIN_DB, (20.0 * log10(quietest)).toFloat())
    }
}
