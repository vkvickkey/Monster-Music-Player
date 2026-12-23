package com.madmax.player.core.library

import org.junit.Assert.assertEquals
import org.junit.Test

class RatingTest {

    @Test
    fun clampKeepsZeroToFive() {
        assertEquals(0, Rating.clamp(-1))
        assertEquals(5, Rating.clamp(7))
        assertEquals(3, Rating.clamp(3))
    }

    @Test
    fun tapSetsChangesOrClears() {
        assertEquals(4, Rating.afterTap(0, 4))
        assertEquals(2, Rating.afterTap(4, 2))
        assertEquals(0, Rating.afterTap(4, 4))
        assertEquals(5, Rating.afterTap(2, 9))
    }
}
