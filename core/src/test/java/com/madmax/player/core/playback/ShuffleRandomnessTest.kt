package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.random.Random

class ShuffleRandomnessTest {

    private val list = (1..50).toList()

    @Test
    fun zeroKeepsTheSpreadOrder() {
        assertSame(list, ShuffleRandomness.mix(list, 0))
    }

    @Test
    fun keepsEverySongExactlyOnce() {
        for (r in listOf(10, 50, 100)) {
            val mixed = ShuffleRandomness.mix(list, r, random = Random(r))
            assertEquals(list.sorted(), mixed.sorted())
        }
    }

    @Test
    fun keepsThePlayingSongFirst() {
        repeat(20) { seed ->
            assertEquals(1, ShuffleRandomness.mix(list, 100, keepFirst = 1, random = Random(seed))[0])
        }
    }

    @Test
    fun fullRandomnessChangesTheOrder() {
        assertNotEquals(list, ShuffleRandomness.mix(list, 100, random = Random(7)))
    }

    @Test
    fun lowRandomnessMovesFewerSongs() {
        fun moved(r: Int) = (0 until 200).sumOf { seed ->
            ShuffleRandomness.mix(list, r, random = Random(seed)).withIndex().count { (i, v) -> list[i] != v }
        }
        val low = moved(10)
        val high = moved(90)
        assert(low < high) { "low=$low high=$high" }
    }
}
