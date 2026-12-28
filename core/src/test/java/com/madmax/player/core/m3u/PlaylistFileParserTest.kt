package com.madmax.player.core.m3u

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistFileParserTest {

    @Test
    fun parsesM3u8WithBomPlaylistNameStreamsAndFractionalDuration() {
        val content = "\uFEFF#EXTM3U\n" +
                "#PLAYLIST:Night Drive\n" +
                "#EXTINF:237.8,Artist - Song, Pt. 1\n" +
                "/Music/song1.flac\n" +
                "#EXTINF:-1,Chill Radio\n" +
                "https://radio.example.com/stream.mp3\n" +
                "#EXTINF:180\n" +
                "icy://shout.example.org:8000/live\n"

        val parsed = PlaylistFileParser.parse("mix.m3u8", content)
        assertEquals("Night Drive", parsed.name)
        assertEquals(3, parsed.entries.size)
        assertEquals(237L, parsed.entries[0].durationSeconds)
        assertEquals("Artist - Song, Pt. 1", parsed.entries[0].title)
        assertEquals("https://radio.example.com/stream.mp3", parsed.entries[1].path)
        assertEquals(180L, parsed.entries[2].durationSeconds)
        assertNull(parsed.entries[2].title)
    }

    @Test
    fun roundTripsThroughM3uWriter() {
        val original = M3uPlaylist(
                name = "Favorites",
                entries = listOf(
                        M3uEntry("/Music/a.flac", "Artist A - Track 1", 215L),
                        M3uEntry("https://stream.example.com/live", "Live Stream", -1L)
                )
        )
        val parsed = M3uParser.parse(M3uWriter.write(original))
        assertEquals(original.name, parsed.name)
        assertEquals(original.entries, parsed.entries)
    }

    @Test
    fun parsesOutOfOrderPlsRadioEntries() {
        val pls = """
            [playlist]
            File2=https://radio.example.com/two
            Title2=Station Two
            Length2=-1
            File1=http://radio.example.com/one
            Title1=Station One
            Length1=120
            NumberOfEntries=2
            Version=2
        """.trimIndent()
        val parsed = PlaylistFileParser.parse("stations.pls", pls)
        assertNull(parsed.name)
        assertEquals(2, parsed.entries.size)
        assertEquals("http://radio.example.com/one", parsed.entries[0].path)
        assertEquals("Station One", parsed.entries[0].title)
        assertEquals(120L, parsed.entries[0].durationSeconds)
        assertEquals("https://radio.example.com/two", parsed.entries[1].path)
    }

    @Test
    fun recognizesHttpHttpsIcyAndIcyxStreamUrls() {
        assertTrue(PlaylistFileParser.isStreamUrl("http://example.com/stream"))
        assertTrue(PlaylistFileParser.isStreamUrl("HTTPS://example.com/stream.m3u8"))
        assertTrue(PlaylistFileParser.isStreamUrl("icy://example.com:8000/live"))
        assertTrue(PlaylistFileParser.isStreamUrl("icyx://example.com:8000/live"))
        assertFalse(PlaylistFileParser.isStreamUrl("/storage/emulated/0/Music/song.flac"))
        assertFalse(PlaylistFileParser.isStreamUrl("file:///Music/song.mp3"))
    }
}
