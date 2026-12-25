package com.madmax.player.engine.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProcessedBlockTest {

    private fun filled(block: ProcessedBlock, values: FloatArray, pts: Long) {
        block.load(values, values.size, pts)
    }

    @Test
    fun aBlockIsKeptUntilTheOutputTookAllOfIt() {
        val b = ProcessedBlock()
        assertTrue(b.isEmpty)
        filled(b, floatArrayOf(1f, 2f, 3f, 4f), pts = 100L)
        assertTrue(b.isFor(100L))
        assertFalse(b.isFor(200L))
        b.consume(3)
        assertEquals(1, b.remaining)
        assertEquals(3, b.start)
        // Still the same block: a retry must not run the chain again.
        assertTrue(b.isFor(100L))
        b.consume(1)
        assertTrue(b.isEmpty)
        assertFalse(b.isFor(100L))
    }

    @Test
    fun compactMovesTheUnwrittenRestToTheFront() {
        val b = ProcessedBlock()
        filled(b, floatArrayOf(1f, 2f, 3f, 4f, 5f), pts = 0L)
        b.consume(2)
        b.compact()
        assertEquals(0, b.start)
        assertEquals(3, b.remaining)
        assertArrayEquals(floatArrayOf(3f, 4f, 5f), b.data.copyOf(3), 0f)
    }

    @Test
    fun consumingMoreThanLeftOrClearingEmptiesIt() {
        val b = ProcessedBlock()
        filled(b, floatArrayOf(1f, 2f), pts = 5L)
        b.consume(10)
        assertTrue(b.isEmpty)
        filled(b, floatArrayOf(1f, 2f), pts = 6L)
        b.clear()
        assertTrue(b.isEmpty)
        assertFalse(b.isFor(6L))
    }

    @Test
    fun theStoreOnlyGrowsSoSmallerBlocksReuseIt() {
        val b = ProcessedBlock()
        b.load(FloatArray(8) { it.toFloat() }, 8, 1L)
        val first = b.data
        b.load(FloatArray(6) { 1f }, 6, 2L)
        assertTrue(first === b.data)
        assertEquals(6, b.remaining)
        // Only `count` samples are taken, and never more than the source holds.
        b.load(FloatArray(4), 10, 3L)
        assertEquals(4, b.remaining)
    }
}
