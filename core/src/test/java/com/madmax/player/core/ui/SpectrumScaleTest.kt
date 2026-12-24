package com.madmax.player.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrumScaleTest {

    @Test
    fun loudestBandFillsAndQuietOnesScale() {
        val s = SpectrumScale()
        val out = FloatArray(3)
        s.normalize(floatArrayOf(0f, 5f, 10f), out)
        assertEquals(1f, out[2], 0.001f)
        assertEquals(0.5f, out[1], 0.001f)
        assertEquals(0f, out[0], 0.001f)
    }

    @Test
    fun peakFallsSlowlySoQuietPassagesStillShow() {
        val s = SpectrumScale(decay = 0.5f)
        val out = FloatArray(1)
        s.normalize(floatArrayOf(10f), out)
        s.normalize(floatArrayOf(2f), out)
        assertEquals(0.4f, out[0], 0.001f)   // peak 10 -> 5
        s.normalize(floatArrayOf(2f), out)
        assertEquals(0.8f, out[0], 0.001f)   // peak 5 -> 2.5
    }

    @Test
    fun silenceAndBadValuesGiveZero() {
        val s = SpectrumScale()
        val out = FloatArray(2) { 7f }
        s.normalize(floatArrayOf(0f, Float.NaN), out)
        assertTrue(out.all { it == 0f })
    }
}
