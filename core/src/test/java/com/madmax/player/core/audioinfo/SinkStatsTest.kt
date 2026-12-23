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
    fun totalBufferedTimeIsCountTimesBufferTime() {
        assertEquals(160, SinkStats(2, 3840, 48000, 0).totalBufferMs)
    }
}
