package com.madmax.player.core.signal

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Measurements for MadMax's signal tests: THD+N, spurious tones (aliasing), levels, bit-exactness
 * and frequency response. MadMax's own code from the textbook definitions (AES17-style THD+N:
 * everything in the band but the fundamental, against the fundamental).
 */
object SignalAnalysis {

    enum class Window { RECTANGULAR, BLACKMAN_HARRIS_7 }

    /** 7-term Blackman-Harris: side lobes about 180 dB down, main lobe 7 bins each side. */
    private val BH7 = doubleArrayOf(0.27105140069342, 0.43329793923448, 0.21812299954311,
            0.06592544638803, 0.01081174209837, 0.00077658482522, 0.00001388721735)

    private fun lobe(w: Window) = if (w == Window.RECTANGULAR) 1 else 8

    /** The frequency nearest [freq] with a whole number of cycles in [n] samples at [rate]. */
    fun coherent(freq: Double, rate: Int, n: Int): Double = (freq * n / rate).roundToInt() * rate.toDouble() / n

    fun db(ratio: Double): Double = if (ratio <= 0.0) -400.0 else 20.0 * log10(ratio)

    private fun dbPower(ratio: Double): Double = if (ratio <= 0.0) -400.0 else 10.0 * log10(ratio)

    /** In-place radix-2 FFT; [re] and [im] have the same power-of-two size. */
    fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        require(n > 0 && n and (n - 1) == 0) { "FFT size must be a power of 2" }
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2.0 * PI / len
            val half = len / 2
            for (k in 0 until half) {
                val wr = cos(ang * k)
                val wi = sin(ang * k)
                var i = k
                while (i < n) {
                    val a = i + half
                    val xr = re[a] * wr - im[a] * wi
                    val xi = re[a] * wi + im[a] * wr
                    re[a] = re[i] - xr; im[a] = im[i] - xi
                    re[i] += xr; im[i] += xi
                    i += len
                }
            }
            len = len shl 1
        }
    }

    /**
     * One-sided power spectrum of [x] (size a power of 2), scaled so the bins of a sine of
     * amplitude A add up to A²/2 and white noise adds up to its mean square.
     */
    fun powerSpectrum(x: DoubleArray, window: Window): DoubleArray {
        val n = x.size
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        var w2 = 0.0
        for (i in 0 until n) {
            val w = if (window == Window.RECTANGULAR) 1.0 else {
                var s = 0.0
                for (k in BH7.indices) s += (if (k % 2 == 0) 1 else -1) * BH7[k] * cos(2.0 * PI * k * i / n)
                s
            }
            re[i] = x[i] * w
            w2 += w * w
        }
        fft(re, im)
        val out = DoubleArray(n / 2 + 1)
        for (k in 0..n / 2) {
            val p = (re[k] * re[k] + im[k] * im[k]) / (n * w2)
            out[k] = if (k == 0 || k == n / 2) p else 2.0 * p
        }
        return out
    }

    data class Thdn(
            /** THD+N against the fundamental, in dB (−100 means the rest is 100 dB down). */
            val thdnDb: Double,
            /** Level of the fundamental: 0 dB is a full-scale sine. */
            val fundamentalDb: Double,
            /** Largest single other tone against the fundamental, in dB, and where. */
            val worstSpurDb: Double,
            val worstSpurHz: Double
    )

    /**
     * THD+N of [x] (a sine at [freq] plus whatever the system added) over [lowHz]..[highHz].
     * Use [Window.RECTANGULAR] when [freq] is coherent (see [coherent]).
     */
    fun thdN(x: DoubleArray, rate: Int, freq: Double, lowHz: Double = 20.0, highHz: Double = 20_000.0,
             window: Window = Window.RECTANGULAR): Thdn {
        val p = powerSpectrum(x, window)
        val n = x.size
        val bin = rate.toDouble() / n
        val k0 = (freq / bin).roundToInt()
        val lobe = lobe(window)
        var fund = 0.0
        for (k in max(0, k0 - lobe)..minOf(p.size - 1, k0 + lobe)) fund += p[k]
        val lo = max(1, (lowHz / bin).toInt())
        val hi = minOf(p.size - 1, (highHz / bin).toInt())
        var rest = 0.0
        var worst = 0.0
        var worstK = 0
        for (k in lo..hi) {
            if (abs(k - k0) <= lobe) continue
            rest += p[k]
            if (p[k] > worst) { worst = p[k]; worstK = k }
        }
        return Thdn(dbPower(rest / fund), db(sqrt(2.0 * fund)), dbPower(worst / fund), worstK * bin)
    }

    /** Amplitude of the tone at [freq] in [x], in dB against a full-scale sine. */
    fun toneDb(x: DoubleArray, rate: Int, freq: Double, window: Window = Window.RECTANGULAR): Double {
        val p = powerSpectrum(x, window)
        val k0 = (freq * x.size / rate).roundToInt()
        val lobe = lobe(window)
        var s = 0.0
        for (k in max(0, k0 - lobe)..minOf(p.size - 1, k0 + lobe)) s += p[k]
        return db(sqrt(2.0 * s))
    }

    /** RMS level in dB against full scale (a full-scale square wave is 0 dB, a full-scale sine −3). */
    fun rmsDb(x: DoubleArray): Double {
        var s = 0.0
        for (v in x) s += v * v
        return dbPower(s / x.size)
    }

    fun peakDb(x: DoubleArray): Double = db(x.maxOfOrNull { abs(it) } ?: 0.0)

    /** Index of the largest absolute sample (where an impulse came out: the latency). */
    fun peakIndex(x: DoubleArray): Int {
        var best = 0
        for (i in x.indices) if (abs(x[i]) > abs(x[best])) best = i
        return best
    }

    /** True when every sample lies exactly on the [bits]-bit integer grid. */
    fun onGrid(x: FloatArray, bits: Int): Boolean {
        val scale = (1L shl (bits - 1)).toDouble()
        return x.all { val v = it.toDouble() * scale; v == Math.rint(v) }
    }

    data class BitExact(val exact: Boolean, val lag: Int, val compared: Int, val mismatches: Int)

    /**
     * Whether [actual] is [reference] unchanged, apart from a delay of up to [maxLag] samples
     * (interleaved samples, so a multiple of the channel count). Compares the overlap only.
     */
    fun bitExact(reference: FloatArray, actual: FloatArray, maxLag: Int, step: Int = 1): BitExact {
        var bestLag = -1
        var bestMismatches = Int.MAX_VALUE
        var lag = 0
        while (lag <= maxLag) {
            val n = minOf(reference.size, actual.size - lag)
            if (n <= 0) break
            var bad = 0
            for (i in 0 until n) if (reference[i].toRawBits() != actual[i + lag].toRawBits()) bad++
            if (bad < bestMismatches) { bestMismatches = bad; bestLag = lag }
            if (bad == 0) break
            lag += step
        }
        val compared = if (bestLag < 0) 0 else minOf(reference.size, actual.size - bestLag)
        return BitExact(bestLag >= 0 && bestMismatches == 0 && compared > 0, bestLag, compared,
                if (bestLag < 0) 0 else bestMismatches)
    }

    /**
     * Gain in dB at each of [freqs] of the system that turned [input] into [output] (same rate):
     * the ratio of their spectra. Works with a sweep, noise or an impulse as input.
     */
    fun response(input: DoubleArray, output: DoubleArray, rate: Int, freqs: DoubleArray): DoubleArray {
        var n = 1
        while (n < max(input.size, output.size)) n = n shl 1
        val xr = DoubleArray(n).also { input.copyInto(it) }
        val xi = DoubleArray(n)
        val yr = DoubleArray(n).also { output.copyInto(it, 0, 0, minOf(output.size, n)) }
        val yi = DoubleArray(n)
        fft(xr, xi)
        fft(yr, yi)
        return DoubleArray(freqs.size) { f ->
            val k = (freqs[f] * n / rate).roundToInt().coerceIn(1, n / 2 - 1)
            var num = 0.0
            var den = 0.0
            for (j in k - 2..k + 2) {
                num += yr[j] * yr[j] + yi[j] * yi[j]
                den += xr[j] * xr[j] + xi[j] * xi[j]
            }
            dbPower(num / den)
        }
    }
}
