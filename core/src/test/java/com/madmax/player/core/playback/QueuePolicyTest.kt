package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueuePolicyTest {

    @Test
    fun playNextKeepsChosenOrder() {
        // Playing index 3 of 10; first "Play next" lands at 4.
        assertEquals(4, QueuePolicy.playNextIndex(3, 10, -1, true))
        // The next one goes after it, then after that one.
        assertEquals(5, QueuePolicy.playNextIndex(3, 11, 4, true))
        assertEquals(6, QueuePolicy.playNextIndex(3, 12, 5, true))
        // Without keep-order each goes straight after the playing song.
        assertEquals(4, QueuePolicy.playNextIndex(3, 12, 5, false))
    }

    @Test
    fun staleMarkerIsIgnored() {
        // The marked song has already played (playing index moved past it).
        assertEquals(8, QueuePolicy.playNextIndex(7, 12, 5, true))
        // Marker beyond the queue (songs removed).
        assertEquals(4, QueuePolicy.playNextIndex(3, 5, 9, true))
        // Empty queue.
        assertEquals(0, QueuePolicy.playNextIndex(-1, 0, -1, true))
    }

    @Test
    fun queueEnd() {
        assertEquals(0, QueuePolicy.endIndex(QueuePolicy.END_GO_TO_FIRST, 10))
        assertEquals(9, QueuePolicy.endIndex(QueuePolicy.END_STAY_ON_LAST, 10))
        assertEquals(0, QueuePolicy.endIndex(QueuePolicy.END_STAY_ON_LAST, 0))
    }

    @Test
    fun randomUpcomingIndexStaysAfterPlayingSong() {
        val random = Random(11)
        val seen = mutableSetOf<Int>()
        repeat(500) {
            val index = QueuePolicy.randomUpcomingIndex(3, 10, random)
            assertTrue(index in 4..10)
            seen.add(index)
        }
        // Every slot from right after the playing song up to the end gets used.
        assertEquals((4..10).toSet(), seen)
        // Playing the last song: the only slot is the end.
        assertEquals(10, QueuePolicy.randomUpcomingIndex(9, 10, random))
        // Empty queue / nothing playing.
        assertEquals(0, QueuePolicy.randomUpcomingIndex(-1, 0, random))
    }
}
