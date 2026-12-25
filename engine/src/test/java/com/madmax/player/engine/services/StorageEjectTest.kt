package com.madmax.player.engine.services

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageEjectTest {

    private fun on(path: String?, volume: String?, scheme: String? = "file") =
            SystemEventReceiver.isOnVolume(scheme, path, volume)

    @Test
    fun aSongOnTheRemovedCardMatches() {
        assertTrue(on("/storage/1A2B-3C4D/Music/a.flac", "/storage/1A2B-3C4D"))
        assertTrue(on("/storage/1A2B-3C4D/Music/a.flac", "/storage/1A2B-3C4D/"))
    }

    @Test
    fun anotherDriveWithTheSamePrefixDoesNot() {
        assertFalse(on("/storage/1A2B-3C4D-2/Music/a.flac", "/storage/1A2B-3C4D"))
        assertFalse(on("/storage/emulated/0/Music/a.flac", "/storage/1A2B-3C4D"))
    }

    @Test
    fun contentAndStreamsAreLeftToTheReadError() {
        assertFalse(on("/external/audio/media/12", "/storage/1A2B-3C4D", scheme = "content"))
        assertFalse(on("/stream", "/storage/1A2B-3C4D", scheme = "https"))
        assertFalse(on(null, "/storage/1A2B-3C4D"))
        assertFalse(on("/storage/1A2B-3C4D/a.flac", null))
        assertFalse(on("/a.flac", "/"))
    }
}
