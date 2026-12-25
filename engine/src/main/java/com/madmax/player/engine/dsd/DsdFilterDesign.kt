package com.madmax.player.engine.dsd

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Kaiser-windowed sinc low-pass filters for DSD to PCM conversion (MadMax's own design, from the
 * textbook Kaiser formulas). Frequencies are fractions of the filter's input rate.
 *
 * Every filter in the DSD chain is designed for [STOPBAND_DB] of rejection, so nothing above the
 * output's Nyquist frequency folds back into the audio, and DSD's ultrasonic noise is removed.
 */
object DsdFilterDesign {

    /** Stopband rejection of every stage. */
    const val STOPBAND_DB = 120.0

    /**
     * Passband edge of the last stage, as a fraction of the output rate: flat to 20 kHz at
     * 88.2 kHz, 40 kHz at 176.4 kHz. The response then falls to [STOPBAND_DB] at the output's
     * Nyquist frequency.
     */
    const val PASSBAND = 0.2268

    fun kaiserBeta(attenuationDb: Double): Double = when {
        attenuationDb > 50 -> 0.1102 * (attenuationDb - 8.7)
        attenuationDb >= 21 -> 0.5842 * (attenuationDb - 21).pow(0.4) + 0.07886 * (attenuationDb - 21)
        else -> 0.0
    }

    /** Odd number of taps that reaches [attenuationDb] over [transition] (fraction of the input rate). */
    fun tapsFor(transition: Double, attenuationDb: Double = STOPBAND_DB): Int {
        require(transition > 0 && transition < 0.5) { "Bad transition $transition" }
        val n = ceil((attenuationDb - 7.95) / (14.36 * transition)).toInt() + 1
        return if (n % 2 == 0) n + 1 else n
    }

    /**
     * Linear-phase low-pass of [taps] taps with its -6 dB point at [cutoff] (fraction of the input
     * rate), normalised to unity gain at DC. Taps that are zero by design (every other tap of a
     * half-band filter) come out exactly zero, so a stage can skip them.
     */
    fun lowPass(taps: Int, cutoff: Double, attenuationDb: Double = STOPBAND_DB): DoubleArray {
        require(taps % 2 == 1) { "Taps must be odd" }
        val beta = kaiserBeta(attenuationDb)
        val i0Beta = besselI0(beta)
        val mid = (taps - 1) / 2
        val h = DoubleArray(taps)
        for (n in 0 until taps) {
            val x = (n - mid).toDouble()
            val sinc = if (n == mid) 2 * cutoff else sin(2 * PI * cutoff * x) / (PI * x)
            val r = if (mid == 0) 0.0 else x / mid
            h[n] = sinc * besselI0(beta * sqrt(maxOf(0.0, 1 - r * r))) / i0Beta
        }
        val sum = h.sum()
        val peak = h.maxOf { abs(it) }
        for (n in h.indices) {
            h[n] /= sum
            if (abs(h[n]) < peak * 1e-12) h[n] = 0.0
        }
        return h
    }

    /** Magnitude in dB of [h] at [freq] (fraction of its input rate). For tests and Audio Info. */
    fun responseDb(h: DoubleArray, freq: Double): Double {
        var re = 0.0
        var im = 0.0
        for (n in h.indices) {
            re += h[n] * kotlin.math.cos(2 * PI * freq * n)
            im -= h[n] * sin(2 * PI * freq * n)
        }
        return 10 * kotlin.math.log10(maxOf(re * re + im * im, 1e-30))
    }

    private fun besselI0(x: Double): Double {
        var sum = 1.0
        var term = 1.0
        var k = 1
        while (k < 200) {
            term *= (x / (2 * k)) * (x / (2 * k))
            sum += term
            if (term < 1e-17 * sum) break
            k++
        }
        return sum
    }
}
