package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicalBalanceTest {

    @Test
    fun clampEnforcesRange() {
        assertEquals(-12, MusicalBalance.clampDb(-25))
        assertEquals(0, MusicalBalance.clampDb(0))
        assertEquals(12, MusicalBalance.clampDb(20))
        assertEquals(-12f, MusicalBalance.clampDb(-30f), 0.001f)
        assertEquals(12f, MusicalBalance.clampDb(30f), 0.001f)
    }

    @Test
    fun activeOnlyWhenAnyBandIsNonZero() {
        assertFalse(MusicalBalance.isActive(0f, 0f, 0f, 0f))
        assertTrue(MusicalBalance.isActive(2f, 0f, 0f, 0f))
        assertTrue(MusicalBalance.isActive(0f, -3f, 0f, 0f))
        assertTrue(MusicalBalance.isActive(0f, 0f, 1.5f, 0f))
        assertTrue(MusicalBalance.isActive(0f, 0f, 0f, 4f))
    }

    @Test
    fun formatAndSummaryMatchExpectedLabels() {
        assertEquals("+4 dB", MusicalBalance.formatDb(4))
        assertEquals("0 dB", MusicalBalance.formatDb(0))
        assertEquals("-6 dB", MusicalBalance.formatDb(-6))
        assertNull(MusicalBalance.summary(0, 0, 0, 0))
        assertEquals(
                "Musical Balance (Beat +2 dB, Bass +5 dB, Harmony -1 dB, Melody +3 dB)",
                MusicalBalance.summary(2, 5, -1, 3)
        )
    }
}
