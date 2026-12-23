package com.madmax.player.core.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalOrderTest {

    @Test
    fun numbersCompareAsNumbers() {
        assertEquals(
                listOf("1.a", "2.b", "10.c", "11.d"),
                listOf("11.d", "1.a", "10.c", "2.b").sortedWith(NaturalOrder.COMPARATOR))
        assertTrue(NaturalOrder.compare("Track 2", "track 10") < 0)
    }

    @Test
    fun plainText() {
        assertTrue(NaturalOrder.compare("abc", "abd") < 0)
        assertEquals(0, NaturalOrder.compare("ABC", "abc"))
    }

    @Test
    fun nullsLast() {
        assertEquals(listOf("a", null), listOf(null, "a").sortedWith(NaturalOrder.COMPARATOR))
    }

    @Test
    fun equalNumbersShorterTextFirst() {
        assertTrue(NaturalOrder.compare("7", "007") < 0)
        assertTrue(NaturalOrder.compare("007", "7") > 0)
    }

    @Test
    fun hugeDigitRunsDoNotOverflow() {
        assertTrue(NaturalOrder.compare("99999999999999999999999", "100000000000000000000000") < 0)
    }
}
