package com.madmax.player.repository.sort

import org.junit.Assert.assertEquals
import org.junit.Test

class NaturalSortTest {

    @Test
    fun ascendingUsesNumberOrder() {
        val names = listOf("10 Ten", "2 Two", "1 One", "11 Eleven")
        assertEquals(listOf("1 One", "2 Two", "10 Ten", "11 Eleven"),
                names.sortedWith(NaturalSort.by(true) { it }))
    }

    @Test
    fun descendingReversesNumberOrder() {
        val names = listOf("10", "2", "1")
        assertEquals(listOf("10", "2", "1"), names.sortedWith(NaturalSort.by(false) { it }))
    }

    @Test
    fun nullsLastInBothDirections() {
        val names = listOf(null, "b", "a")
        assertEquals(listOf("a", "b", null), names.sortedWith(NaturalSort.by(true) { it }))
        assertEquals(listOf("b", "a", null), names.sortedWith(NaturalSort.by(false) { it }))
    }

    @Test
    fun emptyTitlesLastInBothDirections() {
        val names = listOf("", "b", "a")
        assertEquals(listOf("a", "b", ""), names.sortedWith(NaturalSort.by(true) { it }))
        assertEquals(listOf("b", "a", ""), names.sortedWith(NaturalSort.by(false) { it }))
    }
}
