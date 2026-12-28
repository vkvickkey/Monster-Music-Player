package com.madmax.player.repository.scanners

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioScannerFormatsTest {

    @Test
    fun rawUnsupportedSurroundStreamsAreNotIndexedAsPlayable() {
        for (ext in listOf("dts", "DTS", "thd", "truehd", "TRUEHD")) {
            assertTrue(ext, ext.lowercase() in AudioScanner.UNSUPPORTED_RAW_SURROUND_EXTENSIONS)
            assertFalse("Raw .$ext lacks a standalone extractor (BUG-17)", AudioScanner.isAudioExtension(ext))
        }
    }

    @Test
    fun supportedContainerAndStandardFormatsRemainIndexed() {
        for (ext in listOf("mp3", "flac", "wav", "m4a", "aac", "alac", "opus", "ogg", "mka", "ac3", "eac3", "dsf", "dff", "aiff")) {
            assertTrue("Expected .$ext to remain indexed", AudioScanner.isAudioExtension(ext))
        }
    }
}
