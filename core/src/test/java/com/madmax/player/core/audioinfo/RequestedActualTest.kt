package com.madmax.player.core.audioinfo

import com.madmax.player.core.audioinfo.RequestedActual.Row
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RequestedActualTest {

    @Test
    fun matchingRowsSayAsSet() {
        val r = Row("Output", "AAudio", "AAudio")
        assertFalse(r.differs)
        assertEquals("Output: AAudio, as set", r.label())
    }

    @Test
    fun aRefusedRequestIsSaidPlainly() {
        val r = Row("Sample format", RequestedActual.bits(24), RequestedActual.bits(0))
        assertTrue(r.differs)
        assertEquals("Sample format: set 24-bit integer, running 32-bit float", r.label())
    }

    @Test
    fun unreportedIsNeitherAMatchNorAMismatch() {
        val r = Row("Sample rate", RequestedActual.rate(96_000), RequestedActual.rate(0))
        assertFalse(r.differs)
        assertEquals("Sample rate: 96 kHz (not reported back)", r.label())
    }

    @Test
    fun emptyRowsAreDropped() {
        val rows = RequestedActual.rows(Row("A", "", ""), null, Row("B", "", "x"))
        assertEquals(listOf("B: x"), rows.map { it.label() })
    }

    @Test
    fun helpers() {
        assertEquals("44.1 kHz", RequestedActual.rate(44_100))
        assertEquals("", RequestedActual.bits(-1))
        assertEquals("80 ms", RequestedActual.ms(79))
        assertEquals("", RequestedActual.ms(0))
    }
}
