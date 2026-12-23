package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaButtonLogTest {

    @Test
    fun keepsTheNewestEntriesFirst() {
        MediaButtonLog.clear()
        for (i in 0 until MediaButtonLog.CAPACITY + 5) MediaButtonLog.add(i.toLong(), "KEY$i", "ok")
        val recent = MediaButtonLog.recent()
        assertEquals(MediaButtonLog.CAPACITY, recent.size)
        assertEquals("KEY${MediaButtonLog.CAPACITY + 4}", recent.first().key)
        assertEquals("KEY5", recent.last().key)
    }

    @Test
    fun bluetoothGraceWindow() {
        assertTrue(MediaButtonLog.inBluetoothGrace(10_500, 10_000, 2000))
        assertFalse(MediaButtonLog.inBluetoothGrace(12_000, 10_000, 2000))
        assertFalse(MediaButtonLog.inBluetoothGrace(10_500, 10_000, 0))
        assertFalse(MediaButtonLog.inBluetoothGrace(10_500, 0, 2000))
    }
}
