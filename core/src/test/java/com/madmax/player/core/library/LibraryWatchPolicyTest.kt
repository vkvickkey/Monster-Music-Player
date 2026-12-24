package com.madmax.player.core.library

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryWatchPolicyTest {

    @Test
    fun waitsForTheChangesToSettle() {
        // Copying an album fires one change per file: scan once, after the copying stops.
        assertEquals(10_000L + LibraryWatchPolicy.QUIET_MS,
                LibraryWatchPolicy.scanAt(lastChangeAt = 10_000, lastScanAt = LibraryWatchPolicy.NEVER))
    }

    @Test
    fun keepsAMinimumGapBetweenScans() {
        val lastScan = 100_000L
        assertEquals(lastScan + LibraryWatchPolicy.MIN_GAP_MS,
                LibraryWatchPolicy.scanAt(lastChangeAt = lastScan + 1_000, lastScanAt = lastScan))
        val late = lastScan + LibraryWatchPolicy.MIN_GAP_MS + 5_000
        assertEquals(late + LibraryWatchPolicy.QUIET_MS, LibraryWatchPolicy.scanAt(late, lastScan))
    }
}
