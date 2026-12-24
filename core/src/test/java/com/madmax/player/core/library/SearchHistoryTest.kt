package com.madmax.player.core.library

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchHistoryTest {

    @Test
    fun newestFirstNoDuplicatesCapped() {
        var h = emptyList<String>()
        h = SearchHistory.add(h, "beatles")
        h = SearchHistory.add(h, "Queen ")
        h = SearchHistory.add(h, "Beatles")
        assertEquals(listOf("Beatles", "Queen"), h)
        repeat(20) { h = SearchHistory.add(h, "q$it") }
        assertEquals(SearchHistory.MAX, h.size)
        assertEquals("q19", h.first())
    }

    @Test
    fun tooShortOrBlankIsIgnoredAndRemoveWorks() {
        val h = SearchHistory.add(listOf("abba"), " a ")
        assertEquals(listOf("abba"), h)
        assertEquals(emptyList<String>(), SearchHistory.remove(h, "ABBA"))
    }

    @Test
    fun encodeDecodeRoundTripsAndDropsNewlines() {
        val h = SearchHistory.add(emptyList(), "two\nlines")
        assertEquals(listOf("two lines"), h)
        assertEquals(h, SearchHistory.decode(SearchHistory.encode(h)))
        assertEquals(emptyList<String>(), SearchHistory.decode(""))
        assertEquals(emptyList<String>(), SearchHistory.decode(null))
    }
}
