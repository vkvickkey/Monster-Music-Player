package com.madmax.player.core.cue

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CueLibraryTest {

    private val sheetText = """
        REM GENRE "Jazz"
        REM DATE 1959
        PERFORMER "The  Quintet"
        TITLE "Album Name"
        FILE "Album Name.wav" WAVE
          TRACK 01 AUDIO
            TITLE "So  What"
            INDEX 01 00:00:00
          TRACK 02 AUDIO
            TITLE "Freddie"
            PERFORMER "Guest"
            INDEX 00 09:20:00
            INDEX 01 09:22:37
          TRACK 03 AUDIO
            TITLE "Blue"
            INDEX 01 15:00:00
    """.trimIndent()

    @Test
    fun parsesSheetAndTracks() {
        val sheet = CueParser.parse(sheetText)
        assertEquals("Album Name", sheet.title)
        assertEquals("The  Quintet", sheet.performer)
        assertEquals("1959", sheet.date)
        assertEquals("Jazz", sheet.genre)
        assertEquals(1, sheet.files.size)
        assertEquals(3, sheet.tracks.size)
        assertEquals("So  What", sheet.tracks[0].title)
        assertEquals(9 * 60_000L + 22_000L + 37 * 1000L / 75, sheet.tracks[1].startMs)
        // Must not recurse through CueFile <-> CueTrack.
        sheet.hashCode(); sheet.toString()
    }

    @Test
    fun plansRangesAndPerformers() {
        val sheet = CueParser.parse(sheetText)
        val plan = CueLibrary.plan(sheet, sheet.files[0], 20 * 60_000L)
        assertEquals(3, plan.size)
        assertEquals(0L, plan[0].startMs)
        assertEquals(plan[1].startMs, plan[0].endMs)
        assertEquals(20 * 60_000L, plan[2].endMs)
        assertEquals("The  Quintet", plan[0].performer)
        assertEquals("Guest", plan[1].performer)
    }

    @Test
    fun dropsTracksBeyondTheFile() {
        val sheet = CueParser.parse(sheetText)
        val plan = CueLibrary.plan(sheet, sheet.files[0], 14 * 60_000L)
        assertEquals(listOf(1, 2), plan.map { it.number })
        assertEquals(14 * 60_000L, plan[1].endMs)
    }

    @Test
    fun trackUris() {
        val base = "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2Fa.flac"
        val uri = CueLibrary.trackUri(base, 7)
        assertTrue(CueLibrary.isCueTrack(uri))
        assertFalse(CueLibrary.isCueTrack(base))
        assertEquals(base, CueLibrary.baseUri(uri))
        assertEquals(base, CueLibrary.baseUri(base))
    }

    @Test
    fun matchesAudioFile() {
        val names = listOf("Album Name.flac", "cover.flac.txt", "Other.ape")
        assertEquals("Album Name.flac", CueLibrary.matchAudioFile("Album Name.wav", names, 1))
        assertEquals("Other.ape", CueLibrary.matchAudioFile("sub\\OTHER.APE", names, 2))
        assertNull(CueLibrary.matchAudioFile("Missing.wav", names, 1))
        assertEquals("x.flac", CueLibrary.matchAudioFile("Missing.wav", listOf("x.flac"), 1))
    }

    @Test
    fun decodesUtf8AndWindows1252() {
        assertEquals("Café", CueLibrary.decode("\uFEFFCafé".toByteArray(Charsets.UTF_8)))
        assertEquals("Café", CueLibrary.decode(byteArrayOf(0x43, 0x61, 0x66, 0xE9.toByte())))
    }
}
