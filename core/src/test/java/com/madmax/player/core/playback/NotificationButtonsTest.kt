package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationButtonsTest {

    @Test
    fun slotsDropEmptyAndRepeatedButtons() {
        assertEquals(listOf(NotificationButtons.REPEAT, NotificationButtons.FAVORITE),
                NotificationButtons.slots(NotificationButtons.DEFAULT_LEFT, NotificationButtons.DEFAULT_RIGHT))
        assertEquals(listOf(NotificationButtons.SHUFFLE),
                NotificationButtons.slots(NotificationButtons.NONE, NotificationButtons.SHUFFLE))
        assertEquals(listOf(NotificationButtons.REWIND),
                NotificationButtons.slots(NotificationButtons.REWIND, NotificationButtons.REWIND))
        assertEquals(emptyList<Int>(), NotificationButtons.slots(NotificationButtons.NONE, 99))
    }

    @Test
    fun seekStaysInsideTheTrack() {
        assertEquals(15_000L, NotificationButtons.seekTarget(5_000, 60_000, forward = true))
        assertEquals(0L, NotificationButtons.seekTarget(5_000, 60_000, forward = false))
        assertEquals(60_000L, NotificationButtons.seekTarget(55_000, 60_000, forward = true))
        assertEquals(30_000L, NotificationButtons.seekTarget(20_000, 0, forward = true))
    }
}
