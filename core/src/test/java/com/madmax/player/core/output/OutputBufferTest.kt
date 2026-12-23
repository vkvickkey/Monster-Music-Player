package com.madmax.player.core.output

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputBufferTest {

    @Test
    fun targetMsPerModeAndRoute() {
        assertEquals(200, OutputBuffer.targetMs(OutputBuffer.MODE_NORMAL, bluetooth = false))
        assertEquals(40, OutputBuffer.targetMs(OutputBuffer.MODE_LOW_LATENCY, bluetooth = false))
        assertEquals(200, OutputBuffer.targetMs(OutputBuffer.MODE_NORMAL, bluetooth = true))
        assertEquals(80, OutputBuffer.targetMs(OutputBuffer.MODE_LOW_LATENCY, bluetooth = true))
    }

    @Test
    fun framesRoundUpToWholeBurstsWithTwoBurstFloor() {
        assertEquals(9_600, OutputBuffer.frames(200, 48_000, 192, 100_000))
        assertEquals(384, OutputBuffer.frames(1, 48_000, 192, 100_000))
    }

    @Test
    fun capsAtCapacity() {
        assertEquals(4_096, OutputBuffer.frames(200, 48_000, 192, 4_096))
    }

    @Test
    fun sharedModeForNormalOrBluetooth() {
        assertTrue(OutputBuffer.useSharedMode(OutputBuffer.MODE_NORMAL, false))
        assertFalse(OutputBuffer.useSharedMode(OutputBuffer.MODE_LOW_LATENCY, false))
        assertTrue(OutputBuffer.useSharedMode(OutputBuffer.MODE_LOW_LATENCY, true))
    }
}
