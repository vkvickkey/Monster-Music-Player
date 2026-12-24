package com.madmax.player.core.audioinfo

import org.junit.Assert.assertEquals
import org.junit.Test

class LiveLevelsTest {

    @Test
    fun meterRisesAtOnceAndFallsTwentyDbPerSecond() {
        val m = MeterBallistics()
        assertEquals(-6f, m.update(-6f, 16f), 1e-4f)
        assertEquals(-8f, m.update(-30f, 100f), 1e-4f)
        assertEquals(-3f, m.update(-3f, 16f), 1e-4f)
    }

    @Test
    fun meterNeverGoesBelowTheFloor() {
        val m = MeterBallistics()
        m.update(-10f, 16f)
        assertEquals(MeterBallistics.FLOOR_DB, m.update(Float.NEGATIVE_INFINITY, 10_000f), 0f)
    }

    @Test
    fun peakDbAndStaleness() {
        assertEquals(0f, LiveLevels.toDb(1f), 1e-6f)
        assertEquals(-6.0206f, LiveLevels.toDb(0.5f), 1e-3f)
        assertEquals(Float.NEGATIVE_INFINITY, LiveLevels.toDb(0f), 0f)
        LiveLevels.publish(0.5f, 0.25f, nowNanos = 1_000_000_000L)
        assertEquals(0.5f, LiveLevels.left(nowNanos = 1_100_000_000L), 0f)
        assertEquals(0.25f, LiveLevels.right(nowNanos = 1_100_000_000L), 0f)
        // Nothing published for over 300 ms (paused): silence.
        assertEquals(0f, LiveLevels.left(nowNanos = 1_400_000_001L), 0f)
    }

    @Test
    fun meterFillIsLinearInDecibelsFromTheFloor() {
        assertEquals(1f, MeterBallistics.fill(0f), 0f)
        assertEquals(0.5f, MeterBallistics.fill(-30f), 1e-6f)
        assertEquals(0f, MeterBallistics.fill(-90f), 0f)
        assertEquals(1f, MeterBallistics.fill(3f), 0f)
    }
}
