package com.madmax.player.core.library

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackNumbersTest {

    @Test
    fun albumPagesAndFoldersShowTheTrackNumberByDefault() {
        assertEquals("03. Come Together", TrackNumbers.title("Come Together", "3/17", null, TrackNumbers.MODE_ALBUMS, TrackNumbers.WHERE_ALBUM))
        assertEquals("Come Together", TrackNumbers.title("Come Together", "3/17", null, TrackNumbers.MODE_ALBUMS, TrackNumbers.WHERE_LIST))
        assertEquals("03. Come Together", TrackNumbers.title("Come Together", "3", null, TrackNumbers.MODE_ALL, TrackNumbers.WHERE_LIST))
        assertEquals("Come Together", TrackNumbers.title("Come Together", "3", null, TrackNumbers.MODE_OFF, TrackNumbers.WHERE_ALBUM))
    }

    @Test
    fun discNumberOnlyForMultiDiscAlbums() {
        assertEquals("2-05. Song", TrackNumbers.title("Song", "5", "2/2", TrackNumbers.MODE_ALBUMS, TrackNumbers.WHERE_ALBUM))
        assertEquals("05. Song", TrackNumbers.title("Song", "5", "1/1", TrackNumbers.MODE_ALBUMS, TrackNumbers.WHERE_ALBUM))
        assertEquals("05. Song", TrackNumbers.title("Song", "5", "1", TrackNumbers.MODE_ALBUMS, TrackNumbers.WHERE_ALBUM))
        assertEquals("2-05. Song", TrackNumbers.title("Song", "5", "2", TrackNumbers.MODE_ALBUMS, TrackNumbers.WHERE_ALBUM))
    }

    @Test
    fun aMultiDiscAlbumShowsTheDiscOnEveryRowEvenDiscOne() {
        assertEquals("1-05. Song", TrackNumbers.title("Song", "5", "1", TrackNumbers.MODE_ALBUMS, TrackNumbers.WHERE_ALBUM, multiDisc = true))
        assertEquals("2-05. Song", TrackNumbers.title("Song", "5", "2", TrackNumbers.MODE_ALBUMS, TrackNumbers.WHERE_ALBUM, multiDisc = true))
        assertEquals("05. Song", TrackNumbers.title("Song", "5", null, TrackNumbers.MODE_ALBUMS, TrackNumbers.WHERE_ALBUM, multiDisc = true))
    }

    @Test
    fun missingOrBadNumbersLeaveTheTitleAlone() {
        assertEquals("Song", TrackNumbers.title("Song", null, null, TrackNumbers.MODE_ALL, TrackNumbers.WHERE_ALBUM))
        assertEquals("Song", TrackNumbers.title("Song", "", null, TrackNumbers.MODE_ALL, TrackNumbers.WHERE_ALBUM))
        assertEquals("Song", TrackNumbers.title("Song", "0", null, TrackNumbers.MODE_ALL, TrackNumbers.WHERE_ALBUM))
        assertEquals("Song", TrackNumbers.title("Song", "A1", null, TrackNumbers.MODE_ALL, TrackNumbers.WHERE_ALBUM))
        assertEquals("112. Song", TrackNumbers.title("Song", "112", null, TrackNumbers.MODE_ALL, TrackNumbers.WHERE_ALBUM))
        assertEquals(null, TrackNumbers.title(null, "3", null, TrackNumbers.MODE_ALL, TrackNumbers.WHERE_ALBUM))
    }
}
