package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTapsTest {

    @Test
    fun previousRestartsOnlyPastTheThreshold() {
        assertTrue(PlayerTaps.previousRestarts(3001L, 3000L))
        assertFalse(PlayerTaps.previousRestarts(3000L, 3000L))
        assertFalse(PlayerTaps.previousRestarts(60_000L, 0L))   // Off: always go back a song
        assertTrue(PlayerTaps.previousRestarts(5001L, 5000L))
    }

    @Test
    fun previousFromHeadsetOrWidgetFollowsTheSameSetting() {
        assertEquals(PlayerTaps.PREVIOUS_SONG, PlayerTaps.previousAction(60_000L, 0L, hasPrevious = true))   // Never
        assertEquals(PlayerTaps.RESTART, PlayerTaps.previousAction(6_000L, 5_000L, hasPrevious = true))
        assertEquals(PlayerTaps.PREVIOUS_SONG, PlayerTaps.previousAction(4_000L, 5_000L, hasPrevious = true))
        assertEquals(PlayerTaps.RESTART, PlayerTaps.previousAction(1_000L, 3_000L, hasPrevious = false))   // first song
    }

    @Test
    fun unknownStoredValuesFallBackToSafeOnes() {
        assertEquals(PlayerTaps.TITLE_TAP_NONE, PlayerTaps.titleTapOrDefault(99))
        assertEquals(PlayerTaps.TITLE_TAP_ARTIST, PlayerTaps.titleTapOrDefault(PlayerTaps.TITLE_TAP_ARTIST))
        assertEquals(PlayerTaps.DEFAULT_PREVIOUS_RESTART_MS, PlayerTaps.previousRestartOrDefault(1234L))
        assertEquals(0L, PlayerTaps.previousRestartOrDefault(0L))
    }
}
