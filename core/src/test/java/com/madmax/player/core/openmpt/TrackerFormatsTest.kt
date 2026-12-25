package com.madmax.player.core.openmpt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerFormatsTest {

    @Test
    fun theCommonModuleTypesAreKnown() {
        for (n in listOf("a.mod", "b.S3M", "Album/c.xm", "d.it", "e.mptm", "f.669", "primary:Music/g.umx")) {
            assertTrue(n, TrackerFormats.hasExtension(n))
        }
    }

    @Test
    fun otherFilesAndMidiAreNot() {
        for (n in listOf("a.flac", "b.mid", "c.xmf", "folder.mod/song.mp3", "noext", "dot.", null)) {
            assertFalse(n.toString(), TrackerFormats.hasExtension(n))
        }
        assertNull(TrackerFormats.extensionOf("dot."))
        assertEquals("xm", TrackerFormats.extensionOf("/x/Y.XM"))
    }

    @Test
    fun labels() {
        assertEquals("IT (Impulse Tracker)", TrackerFormats.label("it", "Impulse Tracker"))
        assertEquals("XM", TrackerFormats.label("xm", null))
        assertEquals("MOD", TrackerFormats.label("mod", "mod"))
        assertEquals("ProTracker", TrackerFormats.label(null, "ProTracker"))
        assertEquals("Tracker module", TrackerFormats.label(" ", null))
    }

    @Test
    fun pacingPositionFollowsTime() {
        assertEquals(0L, TrackerFormats.bytePositionAt(0, 300_000_000, 300_000))
        assertEquals(150_000L, TrackerFormats.bytePositionAt(150_000_000, 300_000_000, 300_000))
        assertEquals(300_000L, TrackerFormats.bytePositionAt(400_000_000, 300_000_000, 300_000))
        assertEquals(0L, TrackerFormats.bytePositionAt(5, 0, 300_000))
        assertEquals(0L, TrackerFormats.bytePositionAt(5, 300_000_000, 0))
        // 64 MB over 20 minutes: no overflow, halfway is half.
        assertEquals(32L * 1024 * 1024, TrackerFormats.bytePositionAt(600_000_000, 1_200_000_000, 64L * 1024 * 1024))
    }

    @Test
    fun fallbackTitleDropsTheExtension() {
        assertEquals("space debris", TrackerFormats.fallbackTitle("/sd/Music/space debris.mod"))
        assertEquals(".hidden", TrackerFormats.fallbackTitle(".hidden"))
    }
}
