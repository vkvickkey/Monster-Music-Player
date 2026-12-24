package com.madmax.player.core.audioinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsReportTest {

    @Test
    fun redactRemovesFilePathsAndUris() {
        assertEquals("File: [path removed]", DiagnosticsReport.redact("File: /storage/emulated/0/Music/a b.flac"))
        assertEquals("[path removed] ok", DiagnosticsReport.redact("content://media/external/audio/media/12 ok"))
        assertEquals("x [path removed]", DiagnosticsReport.redact("x file:///sdcard/Music/x.mp3"))
        assertEquals("[path removed]", DiagnosticsReport.redact("/sdcard/Download/song.mp3"))
        assertEquals("44.1 kHz → 48 kHz / 24 bit", DiagnosticsReport.redact("44.1 kHz → 48 kHz / 24 bit"))
    }

    @Test
    fun redactRemovesUrlsSafIdsAndEncodedPaths() {
        assertEquals("radio [path removed]", DiagnosticsReport.redact("radio https://user:pw@host/s?token=abc"))
        assertEquals("[path removed]", DiagnosticsReport.redact("primary:Music/Albums"))
        assertEquals("[path removed]", DiagnosticsReport.redact("1A2B-3C4D:Music"))
        assertEquals("uri [path removed]", DiagnosticsReport.redact("uri tree%2Fstorage%2Femulated"))
        assertEquals("x[path removed]", DiagnosticsReport.redact("x/storage/emulated/0/a.mp3"))
        assertEquals("Stream: 24-bit integer", DiagnosticsReport.redact("Stream: 24-bit integer"))
        assertEquals("Latency: 12 ms", DiagnosticsReport.redact("Latency: 12 ms"))
    }

    @Test
    fun settingsAreSortedAndRedacted() {
        val text = DiagnosticsReport.settingsLines(mapOf(
                "output_sink" to 1, "eq_enabled" to true,
                "last_folder" to "/storage/emulated/0/Music", "rates" to setOf("48000", "44100")))
        assertEquals("eq_enabled = true\nlast_folder = [path removed]\noutput_sink = 1\nrates = [44100, 48000]\n", text)
    }

    @Test
    fun reportHasTitledSections() {
        val r = DiagnosticsReport.build(listOf("Device" to "Pixel 8\nAndroid 15", "Audio Info" to "Output\n  AAudio"))
        assertTrue(r.startsWith("MadMax diagnostics\n"))
        assertTrue(r.contains("\n== Device ==\nPixel 8\nAndroid 15\n"))
        assertTrue(r.contains("\n== Audio Info ==\nOutput\n  AAudio\n"))
        assertFalse(r.contains("/storage"))
    }
}
