package com.madmax.player.core.eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackEqBindingsTest {

    @Test
    fun roundTripsBindingsAndIgnoresMalformedLines() {
        val raw = "abc123=7\nbadline\nempty=\nneg=-2\nzero=0\nxyz999=42"
        val map = TrackEqBindings.parse(raw)
        assertEquals(2, map.size)
        assertEquals(7L, map["abc123"])
        assertEquals(42L, map["xyz999"])

        val serialized = TrackEqBindings.serialize(map)
        assertEquals(map, TrackEqBindings.parse(serialized))
    }

    @Test
    fun withAndWithoutBindingUpdatesAndResolvesFallback() {
        var raw = TrackEqBindings.withBinding(null, "hashA", 11L)
        raw = TrackEqBindings.withBinding(raw, "hashB", 22L)
        assertEquals(11L, TrackEqBindings.resolvePresetId(raw, "hashA", -1L))
        assertEquals(22L, TrackEqBindings.resolvePresetId(raw, "hashB", -1L))
        assertEquals(99L, TrackEqBindings.resolvePresetId(raw, "hashC", 99L))

        raw = TrackEqBindings.withBinding(raw, "hashA", 33L)
        assertEquals(33L, TrackEqBindings.resolvePresetId(raw, "hashA", -1L))

        raw = TrackEqBindings.withoutBinding(raw, "hashA")
        assertEquals(-1L, TrackEqBindings.resolvePresetId(raw, "hashA", -1L))
        assertEquals(22L, TrackEqBindings.resolvePresetId(raw, "hashB", -1L))
    }

    @Test
    fun enforcesMaxEntriesByEvictingOldest() {
        var map = LinkedHashMap<String, Long>()
        for (i in 1..TrackEqBindings.MAX_ENTRIES) {
            map["h$i"] = i.toLong()
        }
        val updated = TrackEqBindings.withBinding(TrackEqBindings.serialize(map), "newest", 9999L)
        val parsed = TrackEqBindings.parse(updated)
        assertEquals(TrackEqBindings.MAX_ENTRIES, parsed.size)
        assertTrue(!parsed.containsKey("h1"))
        assertEquals(9999L, parsed["newest"])
    }
}
