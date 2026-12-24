package com.madmax.player.core.output

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputBufferTest {

    @Test
    fun savedValueBecomesMillisecondsAndOldModesStillWork() {
        assertEquals(200, OutputBuffer.msFromStored(OutputBuffer.MODE_NORMAL))
        assertEquals(40, OutputBuffer.msFromStored(OutputBuffer.MODE_LOW_LATENCY))
        assertEquals(120, OutputBuffer.msFromStored(120))
        assertEquals(500, OutputBuffer.msFromStored(500))
        // Anything else snaps to the nearest preset.
        assertEquals(80, OutputBuffer.msFromStored(90))
        assertEquals(500, OutputBuffer.msFromStored(9000))
    }

    @Test
    fun presetsAndBluetoothFloor() {
        assertEquals(listOf(40, 60, 80, 120, 200, 300, 500), OutputBuffer.PRESETS_MS.toList())
        assertEquals(60, OutputBuffer.targetMsFor(60, bluetooth = false))
        assertEquals(80, OutputBuffer.targetMsFor(60, bluetooth = true))
        assertEquals(300, OutputBuffer.targetMsFor(300, bluetooth = true))
    }

    @Test
    fun onlyTheLowLatencyPresetAsksForAnExclusiveStream() {
        assertFalse(OutputBuffer.useSharedModeFor(40, bluetooth = false))
        assertTrue(OutputBuffer.useSharedModeFor(40, bluetooth = true))
        assertTrue(OutputBuffer.useSharedModeFor(60, bluetooth = false))
        assertTrue(OutputBuffer.useSharedModeFor(200, bluetooth = false))
    }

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

    @Test
    fun bluetoothOnlyChangesTheStreamAtSmallBuffers() {
        // 80 ms and up open the same stream with or without Bluetooth: no reopen needed.
        assertTrue(OutputBuffer.sameStream(200, wasBluetooth = false, nowBluetooth = true))
        assertTrue(OutputBuffer.sameStream(80, wasBluetooth = true, nowBluetooth = false))
        assertFalse(OutputBuffer.sameStream(60, wasBluetooth = false, nowBluetooth = true))
        assertFalse(OutputBuffer.sameStream(40, wasBluetooth = true, nowBluetooth = false))
        assertTrue(OutputBuffer.sameStream(40, wasBluetooth = false, nowBluetooth = false))
    }
}
