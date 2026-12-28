package com.madmax.player.core.signal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

class ThirdOctaveBandsTest {

    @Test
    fun toneAt1kHzPeaksIn1kHzBand() {
        val sampleRate = 48_000
        val fftSize = 4096
        val avgPower = DoubleArray(fftSize / 2 + 1)
        val bin1k = Math.round(1000.0 * fftSize / sampleRate).toInt()
        avgPower[bin1k] = 3.0 // 0 dBFS RMS after Hann divisor 3.0

        val bands = ThirdOctaveBands.computeDb(avgPower, sampleRate, fftSize)
        assertEquals(31, bands.size)
        val idx1k = ThirdOctaveBands.CENTER_FREQUENCIES_HZ.indexOfFirst { it == 1000f }
        assertTrue("1 kHz band should exist", idx1k >= 0)
        assertEquals(0f, bands[idx1k], 0.25f)
        assertTrue("distant band should be at floor", bands[0] <= -119f)
    }

    @Test
    fun emptyPowerReturnsFloorForAllBands() {
        val bands = ThirdOctaveBands.computeDb(DoubleArray(0), 48_000, 4096)
        assertEquals(31, bands.size)
        assertTrue(bands.all { it == -120f })
    }

    @Test
    fun noiseFloorUsesQuietestNonSilentBlock() {
        assertNull(ThirdOctaveBands.estimateNoiseFloorDb(listOf(0f, 0f)))
        val sqrt2 = sqrt(2.0).toFloat()
        val floor = ThirdOctaveBands.estimateNoiseFloorDb(listOf(0f, 0.5f * sqrt2, 0.001f * sqrt2, 0.1f * sqrt2))
        assertNotNull(floor)
        assertEquals(-60f, floor!!, 0.1f)
    }
}
