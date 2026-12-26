package com.madmax.player.core.signal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class BandEnergyMeterTest {

    private fun hannNormalizedPower(freqHz: Double, sampleRate: Int, fftSize: Int): DoubleArray {
        val re = DoubleArray(fftSize)
        val im = DoubleArray(fftSize)
        for (n in 0 until fftSize) {
            val w = 0.5 * (1.0 - cos(2.0 * PI * n / fftSize))
            re[n] = sin(2.0 * PI * freqHz * n / sampleRate) * w
        }
        SignalAnalysis.fft(re, im)
        val powerNorm = (fftSize / 4.0) * (fftSize / 4.0)
        return DoubleArray(fftSize / 2 + 1) { k -> (re[k] * re[k] + im[k] * im[k]) / powerNorm }
    }

    @Test
    fun pureSineGivesExactMinus3DbfsRmsInItsOwnBand() {
        val sr = 44_100
        val n = 4096

        val deep = BandEnergyMeter.compute(hannNormalizedPower(40.0, sr, n), sr, n)
        assertNotNull(deep)
        assertEquals(-3.01f, deep!!.deepBassDb, 0.25f)
        assertEquals(0.0f, deep.deepBassRelDb, 0.1f)
        assertEquals(-3.01f, deep.bassDb, 0.25f)

        val bass = BandEnergyMeter.compute(hannNormalizedPower(120.0, sr, n), sr, n)!!
        assertEquals(-3.01f, bass.bassDb, 0.15f)
        assertEquals(0.0f, bass.bassRelDb, 0.1f)

        val mid = BandEnergyMeter.compute(hannNormalizedPower(1_000.0, sr, n), sr, n)!!
        assertEquals(-3.01f, mid.midDb, 0.15f)
        assertEquals(0.0f, mid.midRelDb, 0.1f)

        val treble = BandEnergyMeter.compute(hannNormalizedPower(8_000.0, sr, n), sr, n)!!
        assertEquals(-3.01f, treble.trebleDb, 0.15f)
        assertEquals(0.0f, treble.trebleRelDb, 0.1f)
    }

    @Test
    fun subsonicBin1ReportsExactEnergyWithoutDoubleCounting() {
        val sr = 44_100
        val n = 4096
        // Bin 1 is 10.77 Hz (strictly inside <25 Hz even with Hann window sidelobes at DC and bin 2 = 21.53 Hz).
        val bin1Hz = sr.toDouble() / n
        val res = BandEnergyMeter.compute(hannNormalizedPower(bin1Hz, sr, n), sr, n)!!
        assertEquals(0.0f, res.subsonicRelDb, 0.25f)
    }
}
