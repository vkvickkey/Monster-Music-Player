package com.madmax.player.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartScreenTest {

    @Test
    fun playerOpensOnceAtColdStartWhenThereIsSomethingToPlay() {
        assertTrue(StartScreen.openPlayerNow(playerHome = true, coldStart = true, hasSongs = true, alreadyOpened = false, playerOnTop = false))
        assertFalse(StartScreen.openPlayerNow(true, true, hasSongs = false, alreadyOpened = false, playerOnTop = false)) // empty library: stay on the list
        assertFalse(StartScreen.openPlayerNow(true, true, true, alreadyOpened = true, playerOnTop = false))   // user went back to the library
        assertFalse(StartScreen.openPlayerNow(true, coldStart = false, hasSongs = true, alreadyOpened = false, playerOnTop = false)) // rotation
        assertFalse(StartScreen.openPlayerNow(playerHome = false, coldStart = true, hasSongs = true, alreadyOpened = false, playerOnTop = false))
        assertFalse(StartScreen.openPlayerNow(true, true, true, false, playerOnTop = true))
    }

    @Test
    fun playerOnlyLandsOnTheUntouchedLibraryList() {
        // A slow first scan: the user already went to Settings / Search / an album meanwhile.
        assertTrue(StartScreen.stillOnLibraryRoot(topIsLibraryList = true, backStackSize = 0))
        assertFalse(StartScreen.stillOnLibraryRoot(topIsLibraryList = false, backStackSize = 1))
        assertFalse(StartScreen.stillOnLibraryRoot(topIsLibraryList = true, backStackSize = 1))
    }

    @Test
    fun upgradesKeepTheOldHomeAndPlayerUnlessTheyPickedOne() {
        // Upgrade, never chose: keep the old defaults (Dashboard home, Carousel player).
        assertTrue(StartScreen.keepOldDefaults(freshInstall = false, alreadyDone = false, hasChoice = false))
        // Fresh install gets the new Player start; a saved choice is never overwritten.
        assertFalse(StartScreen.keepOldDefaults(freshInstall = true, alreadyDone = false, hasChoice = false))
        assertFalse(StartScreen.keepOldDefaults(freshInstall = false, alreadyDone = false, hasChoice = true))
        assertFalse(StartScreen.keepOldDefaults(freshInstall = false, alreadyDone = true, hasChoice = false))
    }

    @Test
    fun libraryCountsCountDistinctNamesIgnoringCaseAndBlanks() {
        data class S(val album: String?, val artist: String?, val genre: String?, val folder: String?)
        val songs = listOf(
                S("Abbey Road", "The Beatles", "Rock", "/m/beatles"),
                S("abbey road", "the beatles", "rock", "/m/beatles"),
                S("Kind of Blue", "Miles Davis", "Jazz", "/m/jazz"),
                S(null, " ", "", "/m/misc"),
        )
        val c = LibraryCounts.of(songs, { it.album }, { it.artist }, { it.genre }, { it.folder })
        assertEquals(4, c.songs)
        assertEquals(2, c.albums)
        assertEquals(2, c.artists)
        assertEquals(2, c.genres)
        assertEquals(3, c.folders)
    }

    @Test
    fun countLabelsAreShortForBigNumbers() {
        assertEquals("7", LibraryCounts.label(7, java.util.Locale.US))
        assertEquals("1,234", LibraryCounts.label(1234, java.util.Locale.US))
        assertEquals("", LibraryCounts.label(-1, java.util.Locale.US))
    }
}
