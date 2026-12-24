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
    fun emptyAndBlankTitlesSortWithMissingOnesAtTheEnd() {
        assertTrue(NaturalOrder.compare("", "a") > 0)
        assertTrue(NaturalOrder.compare("a", "  ") < 0)
        assertEquals(0, NaturalOrder.compare("", null))
        assertEquals(0, NaturalOrder.compare(" ", ""))
        assertEquals(listOf("a", "b", "", null), listOf("", "b", null, "a").sortedWith(NaturalOrder.COMPARATOR))
    }

    @Test
    fun equalNumbersShorterTextFirst() {
        assertTrue(NaturalOrder.compare("7", "007") < 0)
        assertTrue(NaturalOrder.compare("007", "7") > 0)
    }

    @Test
    fun nonAsciiDigitsStayTransitive() {
        // Arabic-Indic two, ASCII ten, letter a: must order consistently (no cycle).
        val a = "\u0662"
        val b = "10"
        val c = "a"
        val ab = NaturalOrder.compare(a, b) < 0
        val bc = NaturalOrder.compare(b, c) < 0
        val ac = NaturalOrder.compare(a, c) < 0
        if (ab && bc) assertTrue("cycle: a<b<c but a>=c", ac)
        // Full-width digits sort as plain text, so a list holding them sorts without throwing.
        val names = (1..40).map { if (it % 3 == 0) "\uFF12$it" else if (it % 3 == 1) "$it" else "a$it" }
        names.sortedWith(NaturalOrder.COMPARATOR)
    }

    @Test
    fun hugeDigitRunsDoNotOverflow() {
        assertTrue(NaturalOrder.compare("99999999999999999999999", "100000000000000000000000") < 0)
    }
}
