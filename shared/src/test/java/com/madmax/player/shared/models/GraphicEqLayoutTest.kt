package com.madmax.player.shared.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphicEqLayoutTest {

    @Test
    fun allSupportedLayoutsAreStrictlyAscendingAndInAudibleRange() {
        val expected = intArrayOf(5, 10, 12, 15, 16, 20, 24, 31, 32)
        assertTrue(GraphicEqLayout.SUPPORTED_BAND_COUNTS.contentEquals(expected))
        var prevQ = 0f
        for (count in GraphicEqLayout.SUPPORTED_BAND_COUNTS) {
            val freqs = GraphicEqLayout.frequenciesFor(count)
            assertEquals(count, freqs.size)
            for (i in freqs.indices) {
                assertTrue("freq out of range at $count[$i]: ${freqs[i]}", freqs[i] in 20f..20000f)
                if (i > 0) assertTrue("not ascending at $count[$i]", freqs[i] > freqs[i - 1])
            }
            val q = GraphicEqLayout.qFor(count)
            assertTrue("Q should increase with band count ($count)", q > prevQ)
            prevQ = q
        }
    }

    @Test
    fun customFrequenciesAreLogSpacedAndClamped() {
        val freqs = GraphicEqLayout.customFrequencies(12, 20f, 20000f)
        assertEquals(12, freqs.size)
        assertEquals(20f, freqs.first(), 0.01f)
        assertEquals(20000f, freqs.last(), 1f)
        for (i in 1 until freqs.size) {
            assertTrue(freqs[i] > freqs[i - 1])
        }
    }

    @Test
    fun resampleAndToPeakingBandsPreserveBandCount() {
        val gains10 = FloatArray(10) { if (it == 0) 4f else 0f }
        val resampled24 = GraphicEqLayout.resample(gains10, 10, 24)
        assertEquals(24, resampled24.size)
        val peq = GraphicEqLayout.toPeakingBands(24, resampled24)
        assertEquals(24, peq.size)
        assertEquals(GraphicEqLayout.qFor(24), peq.first().q, 1e-4f)
    }

    @Test
    fun sanitizeFallsBackToTenBandsForUnsupportedCount() {
        assertEquals(10, GraphicEqLayout.sanitize(7))
        assertEquals(16, GraphicEqLayout.sanitize(16))
        assertEquals(32, GraphicEqLayout.sanitize(32))
    }
}
