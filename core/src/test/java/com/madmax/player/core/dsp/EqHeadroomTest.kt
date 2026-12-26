package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqHeadroomTest {

    @Test
    fun maxBoostTakesTheLargestGain() {
        assertEquals(6.0, EqHeadroom.maxBoostDb(true, 0f, floatArrayOf(-3f, 6f, 2f), 4f, 1f), 1e-6)
        assertEquals(3.0, EqHeadroom.maxBoostDb(true, -3f, floatArrayOf(0f), 6f, 0f), 1e-6)
        assertEquals(0.0, EqHeadroom.maxBoostDb(true, -6f, floatArrayOf(3f), 0f, 0f), 1e-6)
        assertEquals(0.0, EqHeadroom.maxBoostDb(false, 0f, floatArrayOf(12f), 0f, 0f), 1e-6)
        // Bass, treble and preamp stay active when EQ is off, so headroom still covers them.
        assertEquals(9.0, EqHeadroom.maxBoostDb(false, 0f, floatArrayOf(12f), 9f, 0f), 1e-6)
        assertEquals(12.0, EqHeadroom.maxBoostDb(false, 4f, floatArrayOf(12f), 0f, 8f), 1e-6)
        assertEquals(3.0, EqHeadroom.maxBoostDb(false, 3f, floatArrayOf(12f), -2f, 0f), 1e-6)
    }

    @Test
    fun noReductionWellBelowClipping() {
        assertEquals(0.0, EqHeadroom.reductionDb(-20.0, 6.0), 1e-9)
        assertEquals(0.0, EqHeadroom.reductionDb(0.0, 0.0), 1e-9)
    }

    @Test
    fun fullReductionAboveTheKnee() {
        // Full volume with a 6 dB boost: lower by the whole 6 dB, so the peak lands at 0 dBFS.
        assertEquals(6.0, EqHeadroom.reductionDb(0.0, 6.0), 1e-9)
        assertEquals(10.0, EqHeadroom.reductionDb(4.0, 6.0), 1e-9)
    }

    @Test
    fun kneeIsSmoothAndMonotonic() {
        var last = -1.0
        var v = -15.0
        while (v <= 3.0) {
            val r = EqHeadroom.reductionDb(v, 6.0)
            assertTrue(r >= last)
            // The result never clips by more than the knee allows.
            assertTrue(v + 6.0 - r <= EqHeadroom.KNEE_DB / 2 + 1e-9)
            last = r
            v += 0.25
        }
        // Continuous at both knee edges.
        assertEquals(0.0, EqHeadroom.reductionDb(-9.0, 6.0), 1e-9)
        assertEquals(3.0, EqHeadroom.reductionDb(-3.0, 6.0), 1e-9)
    }
}
