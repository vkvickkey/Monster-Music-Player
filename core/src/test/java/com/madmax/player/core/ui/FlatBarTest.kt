package com.madmax.player.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FlatBarTest {

    @Test
    fun fillEndFollowsProgressInsideTheTrack() {
        assertEquals(10f, FlatBar.fillEnd(0f, 100f, 10f), 0.001f)
        assertEquals(90f, FlatBar.fillEnd(1f, 100f, 10f), 0.001f)
        assertEquals(50f, FlatBar.fillEnd(0.5f, 100f, 10f), 0.001f)
        assertEquals(90f, FlatBar.fillEnd(2f, 100f, 10f), 0.001f)
    }

    @Test
    fun dragAcrossTheWholeTrackMovesTheWholeSong() {
        assertEquals(1f, FlatBar.dragFraction(80f, 100f, 10f, 10f), 0.001f)
        assertEquals(-0.5f, FlatBar.dragFraction(-40f, 100f, 10f, 10f), 0.001f)
        assertEquals(0.5f, FlatBar.dragFraction(40f, 100f, 0f, 20f), 0.001f)
        assertEquals(0f, FlatBar.dragFraction(40f, 20f, 10f, 10f), 0.001f)
    }

    @Test
    fun fractionAtMapsTouchToProgress() {
        assertEquals(0.5f, FlatBar.fractionAt(50f, 100f, 10f), 0.001f)
        assertEquals(0f, FlatBar.fractionAt(0f, 100f, 10f), 0.001f)
        assertEquals(1f, FlatBar.fractionAt(500f, 100f, 10f), 0.001f)
        assertEquals(0f, FlatBar.fractionAt(5f, 10f, 10f), 0.001f)
    }
}
