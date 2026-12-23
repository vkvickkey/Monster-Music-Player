package com.madmax.player.core.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryNamesTest {

    private fun split(field: String, mode: Int): List<String> =
        LibraryNames.splitArtists(field, LibraryNames.artistSplitPattern(mode)?.let { Regex(it, RegexOption.IGNORE_CASE) })

    @Test
    fun unknownNames() {
        assertTrue(LibraryNames.isUnknown(null))
        assertTrue(LibraryNames.isUnknown(""))
        assertTrue(LibraryNames.isUnknown("   "))
        assertTrue(LibraryNames.isUnknown("<unknown>"))
        assertTrue(LibraryNames.isUnknown(" <Unknown> "))
        assertTrue(LibraryNames.isUnknown("Unknown Artist"))
        assertTrue(LibraryNames.isUnknown("unknown album"))
        assertFalse(LibraryNames.isUnknown("Unknown Mortal Orchestra"))
        assertFalse(LibraryNames.isUnknown("Daft Punk"))
    }

    @Test
    fun splitAllMatchesLongStandingBehaviour() {
        // The exact pattern the library used before the split option existed.
        val previous = "\\s*[;,+/\\\\|]\\s*|\\s+&\\s+|\\s+and\\s+|\\s+with\\s+|\\s+w/\\s+|\\s+vs\\.?\\s+|\\s+x\\s+" +
                "|\\s+feat\\.?\\s+|\\s+ft\\.?\\s+|\\s+featuring\\s+|\\s+pres\\.?\\s+|\\s+starring\\s+"
        assertEquals(previous, LibraryNames.artistSplitPattern(LibraryNames.SPLIT_ALL))
        assertEquals(listOf("A", "B", "C"), split("A; B / C", LibraryNames.SPLIT_ALL))
        assertEquals(listOf("Akon", "Wyclef"), split("Akon feat. Wyclef", LibraryNames.SPLIT_ALL))
        assertEquals(listOf("A", "B"), split("A x B", LibraryNames.SPLIT_ALL))
        assertEquals(listOf("A", "B"), split("A & B", LibraryNames.SPLIT_ALL))
        assertEquals(listOf("A", "B"), split("A and B", LibraryNames.SPLIT_ALL))
        assertEquals(listOf("Lil Nas X"), split("Lil Nas X", LibraryNames.SPLIT_ALL))
        assertEquals(listOf("A&M"), split("A&M", LibraryNames.SPLIT_ALL))
    }

    @Test
    fun symbolsOnly() {
        assertEquals(listOf("A", "B"), split("A, B", LibraryNames.SPLIT_SYMBOLS))
        assertEquals(listOf("A", "B"), split("A & B", LibraryNames.SPLIT_SYMBOLS))
        assertEquals(listOf("Simon and Garfunkel"), split("Simon and Garfunkel", LibraryNames.SPLIT_SYMBOLS))
        assertEquals(listOf("A feat. B"), split("A feat. B", LibraryNames.SPLIT_SYMBOLS))
    }

    @Test
    fun semicolonAndSlash() {
        assertEquals(listOf("A", "B", "C"), split("A;B / C", LibraryNames.SPLIT_SEMICOLON_SLASH))
        assertEquals(listOf("Earth, Wind & Fire"), split("Earth, Wind & Fire", LibraryNames.SPLIT_SEMICOLON_SLASH))
        assertEquals(listOf("A", "B / C"), split("A; B / C", LibraryNames.SPLIT_SEMICOLON))
    }

    @Test
    fun guestsOnly() {
        assertEquals(listOf("A", "B"), split("A ft. B", LibraryNames.SPLIT_GUESTS))
        assertEquals(listOf("A", "B"), split("A Featuring B", LibraryNames.SPLIT_GUESTS))
        assertEquals(listOf("A & B"), split("A & B", LibraryNames.SPLIT_GUESTS))
    }

    @Test
    fun noSplit() {
        assertNull(LibraryNames.artistSplitPattern(LibraryNames.SPLIT_NONE))
        assertEquals(listOf("A; B feat. C"), split(" A; B feat. C ", LibraryNames.SPLIT_NONE))
        assertEquals(emptyList<String>(), split("  ", LibraryNames.SPLIT_NONE))
    }

    @Test
    fun unknownModeFallsBackToAll() {
        assertFalse(LibraryNames.isValidSplitMode(42))
        assertEquals(LibraryNames.artistSplitPattern(LibraryNames.SPLIT_ALL), LibraryNames.artistSplitPattern(42))
    }
}
