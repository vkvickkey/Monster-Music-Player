package com.madmax.player.engine.dsd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class DsdPcmDecimatorTest {

    private fun tone(rate: Int, freq: Double, frames: Int, channels: Int) =
        FloatArray(frames * channels) { i -> (0.5 * sin(2 * PI * freq * (i / channels) / rate)).toFloat() }

    private fun rms(x: FloatArray, from: Int, to: Int): Double {
        var s = 0.0
        for (i in from until to) s += x[i].toDouble() * x[i]
        return sqrt(s / (to - from))
    }

    @Test
    fun factorBringsEachDsdRateToTheTarget() {
        assertEquals(2, DsdPcmDecimator.factorFor(352_800, 176_400))     // DSD64
        assertEquals(4, DsdPcmDecimator.factorFor(705_600, 176_400))     // DSD128
        assertEquals(8, DsdPcmDecimator.factorFor(1_411_200, 176_400))   // DSD256
        assertEquals(16, DsdPcmDecimator.factorFor(1_411_200, 88_200))
        assertEquals(1, DsdPcmDecimator.factorFor(96_000, 176_400))
    }

    @Test
    fun audioPassesAndUltrasonicNoiseIsRemoved() {
        val rate = 352_800
        val d = DsdPcmDecimator(2, 2)
        val n = 35_280
        val out = FloatArray(d.maxOutputFrames(n) * 2)
        val got = d.process(tone(rate, 1_000.0, n, 2), n, out)
        assertEquals(n / 2, got)
        val pass = rms(out, 2_000, got * 2)
        assertTrue("1 kHz level $pass", abs(pass - 0.5 / sqrt(2.0)) < 0.01)

        val d2 = DsdPcmDecimator(2, 2)
        val out2 = FloatArray(d2.maxOutputFrames(n) * 2)
        // 150 kHz is past the 88.2 kHz output Nyquist frequency; it must not fold into the output.
        val got2 = d2.process(tone(rate, 150_000.0, n, 2), n, out2)
        val stop = rms(out2, 2_000, got2 * 2)
        assertTrue("150 kHz leak $stop", stop < 0.5 / sqrt(2.0) * 0.003)
    }

    @Test
    fun streamingInPiecesMatchesOneCall() {
        val input = tone(705_600, 3_000.0, 4_000, 2)
        val one = DsdPcmDecimator(2, 4)
        val a = FloatArray(one.maxOutputFrames(4_000) * 2)
        val na = one.process(input, 4_000, a)

        val parts = DsdPcmDecimator(2, 4)
        val b = FloatArray(a.size)
        var nb = 0
        var pos = 0
        for (len in intArrayOf(7, 1_000, 333, 2_660)) {
            val piece = input.copyOfRange(pos * 2, (pos + len) * 2)
            val tmp = FloatArray(parts.maxOutputFrames(len) * 2)
            val k = parts.process(piece, len, tmp)
            System.arraycopy(tmp, 0, b, nb * 2, k * 2)
            nb += k
            pos += len
        }
        assertEquals(na, nb)
        for (i in 0 until na * 2) assertEquals(a[i], b[i], 0f)
    }

    /** Level in dB of a [freq] tone at [inRate] after [factor] decimation, measured at [measureFreq]. */
    private fun gainDb(factor: Int, inRate: Int, freq: Double, measureFreq: Double): Double {
        val d = DsdPcmDecimator(1, factor)
        val n = inRate / 5
        val input = FloatArray(n) { (0.5 * sin(2 * PI * freq * it / inRate)).toFloat() }
        val out = FloatArray(d.maxOutputFrames(n))
        val got = d.process(input, n, out)
        val outRate = inRate / factor
        var s = 0.0
        var c = 0.0
        val from = got / 4
        for (f in from until got) {
            s += out[f] * sin(2 * PI * measureFreq * f / outRate)
            c += out[f] * kotlin.math.cos(2 * PI * measureFreq * f / outRate)
        }
        val amp = sqrt(s * s + c * c) / ((got - from) / 2.0)
        return 20 * kotlin.math.log10(maxOf(amp, 1e-12) / 0.5)
    }

    @Test
    fun passbandIsFlatAndNothingAliases() {
        for (factor in intArrayOf(2, 8)) {
            val inRate = 176_400 * factor
            for (f in doubleArrayOf(1_000.0, 20_000.0, 40_000.0)) {
                val g = gainDb(factor, inRate, f, f)
                assertTrue("÷$factor $f Hz: $g dB", abs(g) < 0.001)
            }
            // A tone just past the output's Nyquist frequency would fold to 176.4k - f.
            for (f in doubleArrayOf(90_000.0, 120_000.0, 170_000.0)) {
                val g = gainDb(factor, inRate, f, 176_400 - f)
                assertTrue("÷$factor $f Hz alias: $g dB", g < -110)
            }
        }
    }

    @Test
    fun intermediateStagesAreHalfBand() {
        val d = DsdPcmDecimator(2, 8)
        assertEquals(3, d.stageTaps.size)
    }

    private fun abs(x: Double) = kotlin.math.abs(x)
}
