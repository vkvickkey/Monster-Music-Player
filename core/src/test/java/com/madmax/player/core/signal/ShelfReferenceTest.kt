package com.madmax.player.core.signal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfReferenceTest {

    private val fs = 48_000.0

    @Test
    fun halfTheGainAtTheCornerWhateverTheQ() {
        for (q in listOf(0.5, 0.707, 2.0)) {
            assertEquals(3.0, ShelfReference.gainDb(true, 200.0, 6.0, q, fs, 200.0), 1e-9)
            assertEquals(-4.0, ShelfReference.gainDb(false, 4000.0, -8.0, q, fs, 4000.0), 1e-9)
        }
    }

    @Test
    fun fullGainFarPastTheCornerAndNoneOnTheOtherSide() {
        assertEquals(6.0, ShelfReference.gainDb(true, 200.0, 6.0, 0.707, fs, 1.0), 0.01)
        assertEquals(0.0, ShelfReference.gainDb(true, 200.0, 6.0, 0.707, fs, 10_000.0), 0.02)
        assertEquals(6.0, ShelfReference.gainDb(false, 2000.0, 6.0, 0.707, fs, 23_999.0), 0.05)
        assertEquals(0.0, ShelfReference.gainDb(false, 4000.0, 6.0, 0.707, fs, 50.0), 0.01)
    }

    @Test
    fun aHigherQOvershoots() {
        // Above the corner of a +6 dB low shelf, Q 2 dips below 0 dB; Q 0.707 does not.
        assertTrue(ShelfReference.gainDb(true, 200.0, 6.0, 2.0, fs, 500.0) < -0.3)
        assertTrue(ShelfReference.gainDb(true, 200.0, 6.0, 0.707, fs, 500.0) > 0.0)
    }

    @Test
    fun aFlatBiquadIsZeroDb() {
        assertEquals(0.0, ShelfReference.biquadDb(1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0), 0.0)
    }
}
