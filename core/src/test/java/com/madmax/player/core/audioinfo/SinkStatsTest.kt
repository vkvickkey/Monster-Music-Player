package com.madmax.player.core.audioinfo

import org.junit.Assert.assertEquals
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
}
