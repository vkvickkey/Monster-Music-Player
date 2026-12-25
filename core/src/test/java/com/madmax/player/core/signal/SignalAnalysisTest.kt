package com.madmax.player.core.signal

import com.madmax.player.core.signal.SignalAnalysis.Window
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow

class SignalAnalysisTest {

    private val rate = 48_000
    private val n = 16_384
    private val f = SignalAnalysis.coherent(1000.0, rate, n)

    @Test
    fun aPureSineHasNoDistortion() {
        val r = SignalAnalysis.thdN(SignalGen.sine(rate, f, n, 0.5), rate, f)
        assertTrue("${r.thdnDb}", r.thdnDb < -200)
        assertEquals(-6.02, r.fundamentalDb, 0.01)
    }

    @Test
    fun aKnownHarmonicIsMeasuredExactly() {
        val x = SignalGen.sine(rate, f, n, 1.0)
        val h = SignalGen.sine(rate, 3 * f, n, 1e-3) // −60 dB third harmonic
        val r = SignalAnalysis.thdN(DoubleArray(n) { x[it] + h[it] }, rate, f)
        assertEquals(-60.0, r.thdnDb, 0.01)
        assertEquals(-60.0, r.worstSpurDb, 0.01)
        assertEquals(3 * f, r.worstSpurHz, rate.toDouble() / n)
    }

    @Test
    fun theBandLimitLeavesOutTonesOutsideIt() {
        val x = SignalGen.sine(rate, f, n, 1.0)
        val ultra = SignalGen.sine(rate, SignalAnalysis.coherent(23_000.0, rate, n), n, 0.1)
        val r = SignalAnalysis.thdN(DoubleArray(n) { x[it] + ultra[it] }, rate, f, highHz = 20_000.0)
        assertTrue(r.thdnDb < -200)
    }

    @Test
    fun theBlackmanHarrisWindowMeasuresANonCoherentTone() {
        val x = SignalGen.sine(rate, 997.0, n, 1.0)
        val h = SignalGen.sine(rate, 2 * 997.0, n, 1e-4) // −80 dB
        val r = SignalAnalysis.thdN(DoubleArray(n) { x[it] + h[it] }, rate, 997.0, window = Window.BLACKMAN_HARRIS_7)
        assertEquals(-80.0, r.thdnDb, 0.2)
        assertEquals(0.0, SignalAnalysis.toneDb(x, rate, 997.0, Window.BLACKMAN_HARRIS_7), 0.01)
    }

    @Test
    fun noiseLevelAndRms() {
        // Uniform noise in ±a has an rms of a/√3.
        val x = SignalGen.whiteNoise(1 shl 16, 0.5)
        assertEquals(SignalAnalysis.db(0.5 / Math.sqrt(3.0)), SignalAnalysis.rmsDb(x), 0.1)
        assertEquals(-3.01, SignalAnalysis.rmsDb(SignalGen.sine(rate, f, n, 1.0)), 0.01)
        assertEquals(0.0, SignalAnalysis.peakDb(SignalGen.impulse(16, 3)), 1e-9)
        assertEquals(3, SignalAnalysis.peakIndex(SignalGen.impulse(16, 3)))
    }

    @Test
    fun noiseIsRepeatableAndCoversBothSigns() {
        val a = SignalGen.whiteNoise(1000, 1.0, 7)
        assertTrue(a.contentEquals(SignalGen.whiteNoise(1000, 1.0, 7)))
        assertTrue(a.any { it > 0.9 } && a.any { it < -0.9 })
    }

    @Test
    fun theSweepCoversItsBand() {
        val x = SignalGen.logSweep(rate, 20.0, 20_000.0, 1 shl 16, 0.5)
        val p = SignalAnalysis.powerSpectrum(x, Window.RECTANGULAR)
        val bin = rate.toDouble() / x.size
        // Energy per octave, averaged over a few bins: equal at 100 Hz, 1 kHz and 10 kHz.
        fun level(hz: Double): Double {
            val k = (hz / bin).toInt()
            return 10 * Math.log10((k - 3..k + 3).sumOf { p[it] } / 7 * hz)
        }
        assertEquals(level(1000.0), level(100.0), 1.5)
        assertEquals(level(1000.0), level(10_000.0), 1.5)
    }

    @Test
    fun bitExactFindsTheDelayAndCountsChanges() {
        val ref = SignalGen.interleave(SignalGen.whiteNoise(500, 0.9), 2)
        val delayed = FloatArray(ref.size + 20).also { ref.copyInto(it, 20) }
        val r = SignalAnalysis.bitExact(ref, delayed, 64, step = 2)
        assertTrue(r.exact)
        assertEquals(20, r.lag)
        delayed[100] = delayed[100] + 1e-6f
        val bad = SignalAnalysis.bitExact(ref, delayed, 64, step = 2)
        assertFalse(bad.exact)
        assertEquals(1, bad.mismatches)
    }

    @Test
    fun gridCheck() {
        assertTrue(SignalAnalysis.onGrid(floatArrayOf(0f, 1f / 32768, -3f / 32768), 16))
        assertFalse(SignalAnalysis.onGrid(floatArrayOf(0.5f / 32768), 16))
    }

    @Test
    fun responseOfAKnownFilter() {
        // y[n] = (x[n] + x[n-1]) / 2: gain cos(πf/fs), −6.02 dB at fs/3... checked at three points.
        val x = SignalGen.logSweep(rate, 10.0, 23_000.0, 1 shl 15, 0.5)
        val y = DoubleArray(x.size + 1) { i -> ((if (i < x.size) x[i] else 0.0) + (if (i > 0) x[i - 1] else 0.0)) / 2 }
        val freqs = doubleArrayOf(1000.0, 8000.0, 16_000.0)
        val r = SignalAnalysis.response(x, y, rate, freqs)
        for (i in freqs.indices) {
            val expected = SignalAnalysis.db(abs(Math.cos(Math.PI * freqs[i] / rate)))
            assertEquals(expected, r[i], 0.05)
        }
        // An impulse gives the same answer.
        val imp = SignalGen.impulse(4096, 0)
        val yi = DoubleArray(4096) { i -> (imp[i] + (if (i > 0) imp[i - 1] else 0.0)) / 2 }
        assertEquals(r[1], SignalAnalysis.response(imp, yi, rate, freqs)[1], 0.05)
    }

    @Test
    fun coherentFrequencies() {
        val c = SignalAnalysis.coherent(1000.0, rate, n)
        assertEquals(0.0, (c * n / rate) % 1.0, 1e-9)
        assertTrue(abs(c - 1000.0) < rate.toDouble() / n)
        assertEquals(10.0.pow(-1), 0.1, 1e-12)
    }
}
