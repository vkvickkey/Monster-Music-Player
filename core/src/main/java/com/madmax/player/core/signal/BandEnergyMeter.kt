package com.madmax.player.core.signal

import kotlin.math.log10
import kotlin.math.max

/**
 * Computes exact Parseval RMS band energy (both relative to total track RMS and absolute dBFS)
 * from a Hann-windowed one-sided power spectrum normalized by `(FFT_SIZE / 4)^2`.
 *
 * Derivation:
 * - For a Hann window `w[n]` of length `N`, `sum(w[n]^2) = (3/8) * N`.
 * - One-sided Parseval theorem gives `RMS^2 = sum(|X[k]|^2) / ((3/16) * N^2)`.
 * - Since `powerNorm = (N/4)^2 = (1/16) * N^2`, each bin must be divided by `3.0`
 *   (Hann ENBW 1.5 × peak-to-RMS factor 2.0) to recover exact band RMS^2.
 */
object BandEnergyMeter {

    /** Exact divisor converting `(N/4)^2`-normalized Hann power bins into mean-square (RMS^2). */
    const val HANN_POWER_TO_RMS_DIVISOR = 3.0

    private const val MIN_DB = -120f

    data class Result(
            val subsonicDb: Float,
            val deepBassDb: Float,
            val bassDb: Float,
            val midDb: Float,
            val trebleDb: Float,
            val subsonicRelDb: Float,
            val deepBassRelDb: Float,
            val bassRelDb: Float,
            val midRelDb: Float,
            val trebleRelDb: Float
    )

    /**
     * @param avgPower   Average Hann-windowed power bins `powerSum[k] / frames` (size `fftSize/2 + 1`).
     * @param sampleRate Audio sample rate in Hz.
     * @param fftSize    FFT size used to compute [avgPower].
     */
    fun compute(avgPower: DoubleArray, sampleRate: Int, fftSize: Int): Result? {
        if (avgPower.isEmpty() || sampleRate <= 0 || fftSize <= 0) return null
        val binHz = sampleRate.toDouble() / fftSize

        var subRaw = 0.0
        var deepRaw = 0.0
        var bassRaw = 0.0
        var midRaw = 0.0
        var trebleRaw = 0.0
        for (k in 1 until avgPower.size) {
            val f = k * binHz
            val p = avgPower[k]
            when {
                f < 25.0 -> subRaw += p
                f < 250.0 -> {
                    bassRaw += p
                    if (f < 60.0) deepRaw += p
                }
                f < 4_000.0 -> midRaw += p
                f <= 20_000.0 -> trebleRaw += p
            }
        }
        val subP = subRaw / HANN_POWER_TO_RMS_DIVISOR
        val deepP = deepRaw / HANN_POWER_TO_RMS_DIVISOR
        val bassP = bassRaw / HANN_POWER_TO_RMS_DIVISOR
        val midP = midRaw / HANN_POWER_TO_RMS_DIVISOR
        val trebleP = trebleRaw / HANN_POWER_TO_RMS_DIVISOR
        val totalP = subP + bassP + midP + trebleP

        fun absDb(p: Double): Float = if (p > 0.0) max(MIN_DB, (10.0 * log10(p)).toFloat()) else MIN_DB
        fun relDb(p: Double): Float =
            if (p > 0.0 && totalP > 0.0) max(MIN_DB, (10.0 * log10(p / totalP)).toFloat()) else MIN_DB

        return Result(
                subsonicDb = absDb(subP),
                deepBassDb = absDb(deepP),
                bassDb = absDb(bassP),
                midDb = absDb(midP),
                trebleDb = absDb(trebleP),
                subsonicRelDb = relDb(subP),
                deepBassRelDb = relDb(deepP),
                bassRelDb = relDb(bassP),
                midRelDb = relDb(midP),
                trebleRelDb = relDb(trebleP)
        )
    }
}
