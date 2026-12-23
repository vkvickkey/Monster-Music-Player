package com.madmax.player.analysis

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sin

/**
 * True-peak meter in the manner of ITU-R BS.1770-4 Annex 2: the signal is oversampled with a
 * polyphase windowed-sinc interpolator and the largest absolute interpolated value is kept.
 *
 * Oversampling is 4× below 96 kHz, 2× below 192 kHz and none above, since higher rates
 * already capture inter-sample peaks closely.
 */
class TruePeakMeter(sampleRate: Int, private val channels: Int) {

    private val factor = when {
        sampleRate < 96_000 -> 4
        sampleRate < 192_000 -> 2
        else -> 1
    }

    /** Taps per phase; the full filter has factor × TAPS_PER_PHASE + 1 taps. */
    private val tapsPerPhase = TAPS_PER_PHASE + 1
    private val phases: Array<DoubleArray> = buildPhases(factor)
    private val history = Array(channels) { DoubleArray(tapsPerPhase) }
    private var pos = 0

    /** Largest absolute interpolated value per channel (linear). */
    val peaks = DoubleArray(channels)

    fun process(samples: FloatArray, offset: Int = 0, frames: Int = (samples.size - offset) / channels) {
        var i = offset
        repeat(frames) {
            pos = if (pos == 0) tapsPerPhase - 1 else pos - 1
            for (c in 0 until channels) {
                val h = history[c]
                h[pos] = samples[i + c].toDouble()
                if (factor == 1) {
                    peaks[c] = max(peaks[c], abs(h[pos]))
                } else {
                    for (p in phases.indices) {
                        val coeffs = phases[p]
                        var acc = 0.0
                        var idx = pos
                        for (k in coeffs.indices) {
                            acc += coeffs[k] * h[idx]
                            if (++idx == tapsPerPhase) idx = 0
                        }
                        val a = abs(acc)
                        if (a > peaks[c]) peaks[c] = a
                    }
                }
            }
            i += channels
        }
    }

    /** Highest true peak over all channels, in dBTP. */
    val truePeakDbtp: Double
        get() {
            val p = peaks.maxOrNull() ?: 0.0
            return if (p <= 0.0) Double.NEGATIVE_INFINITY else 20.0 * log10(p)
        }

    companion object {
        /** Input samples spanned by each phase, as in the BS.1770 reference interpolator (48 taps at 4×). */
        const val TAPS_PER_PHASE = 12

        /**
         * Splits a Blackman-windowed sinc low-pass (cutoff at the original Nyquist) into
         * [factor] phases. Each phase is normalised to unity DC gain so a constant input keeps
         * its level exactly. Phase 0 reproduces the original samples.
         */
        internal fun buildPhases(factor: Int): Array<DoubleArray> {
            if (factor == 1) return arrayOf(doubleArrayOf(1.0))
            val length = factor * TAPS_PER_PHASE + 1
            val center = (length - 1) / 2.0
            val h = DoubleArray(length) { n ->
                val x = (n - center) / factor
                val sinc = if (x == 0.0) 1.0 else sin(PI * x) / (PI * x)
                val w = 0.42 - 0.5 * cos(2 * PI * n / (length - 1)) + 0.08 * cos(4 * PI * n / (length - 1))
                sinc * w
            }
            return Array(factor) { p ->
                val taps = DoubleArray(TAPS_PER_PHASE + 1) { k ->
                    val idx = p + k * factor
                    if (idx < length) h[idx] else 0.0
                }
                val sum = taps.sum()
                if (sum != 0.0) for (k in taps.indices) taps[k] /= sum
                taps
            }
        }
    }
}
