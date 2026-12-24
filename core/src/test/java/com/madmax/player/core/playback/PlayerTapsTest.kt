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
    fun unknownStoredValuesFallBackToSafeOnes() {
        assertEquals(PlayerTaps.TITLE_TAP_NONE, PlayerTaps.titleTapOrDefault(99))
        assertEquals(PlayerTaps.TITLE_TAP_ARTIST, PlayerTaps.titleTapOrDefault(PlayerTaps.TITLE_TAP_ARTIST))
        assertEquals(PlayerTaps.DEFAULT_PREVIOUS_RESTART_MS, PlayerTaps.previousRestartOrDefault(1234L))
        assertEquals(0L, PlayerTaps.previousRestartOrDefault(0L))
    }
}
