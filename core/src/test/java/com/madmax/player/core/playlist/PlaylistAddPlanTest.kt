package com.madmax.player.core.playlist

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistAddPlanTest {

    @Test
    fun appendsSkippingSongsAlreadyThere() {
        val plan = PlaylistAddPlan.plan(setOf(1L, 2L), 1, listOf(2L, 3L, 4L, 3L), atStart = false)
        assertEquals(0, plan.shiftExistingBy)
        assertEquals(listOf(3L to 2, 4L to 3), plan.entries)
    }

    @Test
    fun insertsAtStartAndShiftsTheRest() {
        val plan = PlaylistAddPlan.plan(setOf(1L), 0, listOf(5L, 6L), atStart = true)
        assertEquals(2, plan.shiftExistingBy)
        assertEquals(listOf(5L to 0, 6L to 1), plan.entries)
    }

    @Test
    fun emptyPlaylistAndNothingNew() {
        assertEquals(listOf(7L to 0), PlaylistAddPlan.plan(emptySet(), -1, listOf(7L), false).entries)
        val none = PlaylistAddPlan.plan(setOf(7L), 0, listOf(7L), true)
        assertEquals(0, none.shiftExistingBy)
        assertTrue(none.entries.isEmpty())
    }
}
