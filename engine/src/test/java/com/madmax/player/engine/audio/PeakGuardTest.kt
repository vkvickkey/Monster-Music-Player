package com.madmax.player.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PeakGuardTest {

    @Test
    fun everythingBelowTheKneeIsBitForBitUntouched() {
        val s = floatArrayOf(0f, 0.5f, -0.5f, 0.97f, -0.979f, PeakGuard.KNEE, -PeakGuard.KNEE)
        val copy = s.copyOf()
        PeakGuard.process(s, s.size)
        for (i in s.indices) assertEquals(copy[i], s[i], 0f)
    }

    @Test
    fun oversStayBelowFullScaleAndKeepTheirSign() {
        val s = floatArrayOf(1.0f, 1.5f, 4f, -1.2f, -10f)
        PeakGuard.process(s, s.size)
        for (v in s) assertTrue("$v", kotlin.math.abs(v) < 1f && kotlin.math.abs(v) > PeakGuard.KNEE)
        assertTrue(s[3] < 0f && s[4] < 0f)
        // Louder in is never quieter out (far above the knee it settles at the ceiling).
        assertTrue(s[1] >= s[0] && s[2] >= s[1])
        val near = floatArrayOf(0.985f, 0.99f, 1.0f)
        PeakGuard.process(near, near.size)
        assertTrue(near[1] > near[0] && near[2] > near[1])
    }

    @Test
    fun onlyTheGivenCountIsTouched() {
        val s = floatArrayOf(2f, 2f)
        PeakGuard.process(s, 1)
        assertEquals(2f, s[1], 0f)
    }
}
