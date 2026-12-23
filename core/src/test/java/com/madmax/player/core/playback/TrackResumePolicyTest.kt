package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackResumePolicyTest {

    private val hour = 3_600_000L

    @Test
    fun eligibility() {
        assertTrue(TrackResumePolicy.isEligible(20 * 60_000L, 20))
        assertFalse(TrackResumePolicy.isEligible(19 * 60_000L, 20))
        assertFalse(TrackResumePolicy.isEligible(hour, 0))
    }

    @Test
    fun savesOnlyMeaningfulPositions() {
        assertNull(TrackResumePolicy.positionToSave(5_000L, hour))
        assertEquals(600_000L, TrackResumePolicy.positionToSave(600_000L, hour))
        // 2 % of an hour is 72 s: the last 72 s count as finished.
        assertNull(TrackResumePolicy.positionToSave(hour - 60_000L, hour))
        assertEquals(hour - 100_000L, TrackResumePolicy.positionToSave(hour - 100_000L, hour))
    }

    @Test
    fun finishedOnlyNearTheEnd() {
        assertTrue(TrackResumePolicy.isFinished(hour - 60_000L, hour))
        assertFalse(TrackResumePolicy.isFinished(5_000L, hour))
        assertFalse(TrackResumePolicy.isFinished(5_000L, -1L))
    }

    @Test
    fun resumeRewindsAndClamps() {
        assertEquals(595_000L, TrackResumePolicy.resumeTarget(600_000L, hour, 5))
        assertEquals(600_000L, TrackResumePolicy.resumeTarget(600_000L, hour, 0))
        assertEquals(0L, TrackResumePolicy.resumeTarget(12_000L, hour, 30))
        assertNull(TrackResumePolicy.resumeTarget(hour - 1_000L, hour, 5))
        assertNull(TrackResumePolicy.resumeTarget(2_000L, hour, 5))
    }
}
