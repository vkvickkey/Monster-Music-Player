package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReverbPresetsTest {

    @Test
    fun allPresetsHaveUniqueIdsAndValidRanges() {
        val ids = ReverbPresets.ALL.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        for (p in ReverbPresets.ALL) {
            assertTrue("${p.id} mix out of range", p.mix in 0f..1f)
            assertTrue("${p.id} decay out of range", p.decay in 0f..1f)
            assertTrue("${p.id} damp out of range", p.damp in 0f..1f)
            assertTrue("${p.id} size out of range", p.size in 0f..1f)
        }
    }

    @Test
    fun offPresetHasZeroMixAndHallIsLargerThanRoom() {
        val off = ReverbPresets.byId("off")
        assertNotNull(off)
        assertEquals(0f, off!!.mix, 0f)

        val room = ReverbPresets.byId("room")!!
        val hall = ReverbPresets.byId("hall")!!
        assertTrue(hall.size > room.size)
        assertTrue(hall.decay > room.decay)
    }

    @Test
    fun matchDetectsExactPresetAndReturnsNullForCustom() {
        val plate = ReverbPresets.byId("plate")!!
        assertEquals("plate", ReverbPresets.match(plate.mix, plate.decay, plate.damp, plate.size)?.id)
        assertNull(ReverbPresets.match(0.41f, 0.73f, 0.12f, 0.67f))
    }
}
