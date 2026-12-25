package com.madmax.player.engine.processors

import org.junit.Assert.assertArrayEquals
import org.junit.Test

class KaraokeFloatTest {

    @Test
    fun removesTheCentreFromStereoFloat() {
        val k = KaraokeProcessor()
        k.setKaraokeModeEnabled(true)
        val s = floatArrayOf(0.5f, 0.5f, 0.6f, 0.2f)
        k.processFloatInPlace(s, 4, 2)
        assertArrayEquals(floatArrayOf(0f, 0f, 0.2f, -0.2f), s, 1e-6f)
    }

    @Test
    fun offOrMonoLeavesSamplesAlone() {
        val k = KaraokeProcessor()
        val s = floatArrayOf(0.6f, 0.2f)
        k.processFloatInPlace(s, 2, 2)
        assertArrayEquals(floatArrayOf(0.6f, 0.2f), s, 0f)
        k.setKaraokeModeEnabled(true)
        val m = floatArrayOf(0.6f, 0.2f)
        k.processFloatInPlace(m, 2, 1)
        assertArrayEquals(floatArrayOf(0.6f, 0.2f), m, 0f)
    }
}
