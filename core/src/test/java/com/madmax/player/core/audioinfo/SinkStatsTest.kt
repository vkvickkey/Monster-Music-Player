package com.madmax.player.core.audioinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

class SinkStatsTest {

    @Test
    fun buffersReadLikeCountTimesSizeAndFrames() {
        assertEquals("2x (80 ms, 3840 frames)", SinkStats(2, 3840, 48000, 160).buffersLabel())
    }

    @Test
    fun aBufferCountBelowOneIsShownAsOne() {
        assertEquals("1x (20 ms, 882 frames)", SinkStats(0, 882, 44100, 20).buffersLabel())
    }

    @Test
    fun unknownRateOrFramesShowADash() {
        assertEquals("—", SinkStats(2, 3840, 0, 0).buffersLabel())
        assertEquals("—", SinkStats(2, 0, 48000, 0).buffersLabel())
    }

    @Test
    fun totalTimeIsWorkedOutFromAllFramesNotFromARoundedBuffer() {
        // 4 x 192 frames at 44.1 kHz = 768 frames = 17.4 ms, not 4 x 4 ms
        assertEquals(17, SinkStats(4, 192, 44100, 0).totalBufferMs)
    }

    @Test
    fun burstsShorterThanAMillisecondStillShowAsMeasured() {
        assertEquals("2x (0.7 ms, 32 frames)", SinkStats(2, 32, 48000, 0).buffersLabel())
        assertEquals("2x (4.4 ms, 192 frames)", SinkStats(2, 192, 44100, 0).buffersLabel())
    }

    @Test
    fun totalBufferedTimeIsCountTimesBufferTime() {
        assertEquals(160, SinkStats(2, 3840, 48000, 0).totalBufferMs)
    }

    @Test
    fun unchangedNumbersReuseTheSameObject() {
        // The 500 ms stats refresh on the mixer thread must not allocate while nothing changes.
        val first = SinkStats.reuseOrNew(null, 2, 192, 48000, 12, 0, 0, 7)
        assertSame(first, SinkStats.reuseOrNew(first, 2, 192, 48000, 12, 0, 0, 7))
        assertEquals(SinkStats(2, 192, 48000, 12, 0, 0, 7), first)
    }

    @Test
    fun anyChangedNumberGivesANewObject() {
        val first = SinkStats.reuseOrNew(null, 2, 192, 48000, 12, 0, 0, 7)
        val changed = listOf(
                SinkStats.reuseOrNew(first, 3, 192, 48000, 12, 0, 0, 7),
                SinkStats.reuseOrNew(first, 2, 96, 48000, 12, 0, 0, 7),
                SinkStats.reuseOrNew(first, 2, 192, 44100, 12, 0, 0, 7),
                SinkStats.reuseOrNew(first, 2, 192, 48000, 13, 0, 0, 7),
                SinkStats.reuseOrNew(first, 2, 192, 48000, 12, 1, 0, 7),
                SinkStats.reuseOrNew(first, 2, 192, 48000, 12, 0, 16, 7),
                SinkStats.reuseOrNew(first, 2, 192, 48000, 12, 0, 0, 8))
        for (c in changed) {
            assertNotSame(first, c)
            assertNotEquals(first, c)
        }
    }
}
