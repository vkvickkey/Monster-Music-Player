package com.madmax.player.repository.sort

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SortKeyTest {

    @Test
    fun offKeepsTheOldKey() {
        assertEquals("the beatles", SortKey.of("The Beatles", false))
        assertNull(SortKey.of(null, false))
    }

    @Test
    fun stripsLeadingArticles() {
        assertEquals("beatles", SortKey.of("The Beatles", true))
        assertEquals("tribe called quest", SortKey.of("A Tribe Called Quest", true))
        assertEquals("american in paris", SortKey.of("An American in Paris", true))
        assertEquals("beatles", SortKey.of("  the   Beatles", true))
    }

    @Test
    fun leavesWordsThatOnlyStartLikeArticles() {
        assertEquals("theory of a deadman", SortKey.of("Theory of a Deadman", true))
        assertEquals("a-ha", SortKey.of("a-ha", true))
        assertEquals("anthrax", SortKey.of("Anthrax", true))
        assertEquals("abba", SortKey.of("ABBA", true))
    }

    @Test
    fun keepsANameThatIsOnlyAnArticle() {
        assertEquals("the", SortKey.of("The", true))
        assertEquals("the", SortKey.of("The ", true))
        assertEquals("a", SortKey.of("A", true))
    }

    @Test
    fun stripsOnlyOneArticle() {
        assertEquals("the", SortKey.of("The The", true))
    }

    @Test
    fun sortsAsExpected() {
        val names = listOf("The Beatles", "ABBA", "A Tribe Called Quest", "Coldplay", "The Cure")
        val sorted = names.sortedBy { SortKey.of(it, true) }
        assertEquals(listOf("ABBA", "The Beatles", "Coldplay", "The Cure", "A Tribe Called Quest"), sorted)
    }
}
