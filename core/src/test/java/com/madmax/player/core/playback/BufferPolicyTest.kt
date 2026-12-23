package com.madmax.player.core.playback

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BufferPolicyTest {

    @Test
    fun automaticKeepsTheOldValues() {
        assertArrayEquals(intArrayOf(5_000, 15_000, 2_000, 3_000), BufferPolicy.durations(0, true))
        assertArrayEquals(intArrayOf(2_500, 10_000, 1_000, 2_000), BufferPolicy.durations(0, false))
    }

    @Test
    fun fixedSizesStayValidForMedia3() {
        for (s in BufferPolicy.CHOICES.filter { it > 0 } + 1 + 500) {
            for (hires in listOf(true, false)) {
                val d = BufferPolicy.durations(s, hires)
                // Media3 requires: start, rebuffer <= min <= max.
                assertTrue(d[2] <= d[0] && d[3] <= d[0] && d[0] <= d[1] && d[2] > 0)
            }
        }
        assertArrayEquals(intArrayOf(30_000, 60_000, 1_000, 2_000), BufferPolicy.durations(60, false))
    }
}
