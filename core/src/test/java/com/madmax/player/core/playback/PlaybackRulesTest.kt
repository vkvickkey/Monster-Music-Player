package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRulesTest {

    @Test
    fun speedKnobEndsAndCentre() {
        assertEquals(0.5f, SpeedScale.knobToSpeed(0f), 1e-4f)
        assertEquals(1.0f, SpeedScale.knobToSpeed(50f), 1e-4f)
        assertEquals(3.0f, SpeedScale.knobToSpeed(100f), 1e-4f)
        assertEquals(3.0f, SpeedScale.knobToSpeed(150f), 1e-4f)
    }

    @Test
    fun speedKnobRoundTrips() {
        for (speed in floatArrayOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 2.5f, 3f)) {
            assertEquals(speed, SpeedScale.knobToSpeed(SpeedScale.speedToKnob(speed)), 1e-3f)
        }
        assertEquals(50f, SpeedScale.speedToKnob(1f), 1e-4f)
        assertEquals(100f, SpeedScale.speedToKnob(9f), 1e-4f)
    }

    @Test
    fun zeroPercentCountsAtStart() {
        assertTrue(PlayCountPolicy.isCounted(0L, 200_000L, 0))
    }

    @Test
    fun percentOfDuration() {
        assertFalse(PlayCountPolicy.isCounted(99_999L, 200_000L, 50))
        assertTrue(PlayCountPolicy.isCounted(100_000L, 200_000L, 50))
        assertEquals(190_000L, PlayCountPolicy.thresholdMs(200_000L, 100)) // capped at 95 %
    }

    @Test
    fun unknownDurationUsesFixedThreshold() {
        assertFalse(PlayCountPolicy.isCounted(29_000L, -1L, 50))
        assertTrue(PlayCountPolicy.isCounted(30_000L, -1L, 50))
    }
}
