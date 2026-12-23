package com.madmax.player.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpectrogramBuilderTest {

    @Test
    fun putsATonesEnergyInTheRightBandAndLimitsColumns() {
        val b = SpectrogramBuilder(bins = 8, maxColumns = 10)
        for (f in 0 until 35) {
            val power = DoubleArray(65) { 1e-12 }
            power[40] = 0.25 // -6 dB, bin 40 of 64 -> band 4 of 8
            b.addFrame(power)
        }
        val grid = b.result()!!
        assertTrue(grid.size <= 10)
        assertEquals(9, grid.size)
        assertEquals(-6.02f, grid[0][4], 0.01f)
        assertEquals(-120f, grid[0][0], 0.01f)
    }

    @Test
    fun emptyGivesNull() {
        assertNull(SpectrogramBuilder().result())
    }
}
