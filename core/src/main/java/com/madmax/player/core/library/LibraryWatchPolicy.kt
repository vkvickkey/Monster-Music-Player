package com.madmax.player.core.library

/**
 * When to run the library scan after music files change (Settings > Library > Scan when music
 * files change). Copying an album fires one change per file, so the scan waits until the
 * changes have been quiet for [QUIET_MS], and two such scans are at least [MIN_GAP_MS] apart
 * (a scan walks every music folder).
 */
object LibraryWatchPolicy {

    const val QUIET_MS = 8_000L
    const val MIN_GAP_MS = 60_000L
    const val NEVER = Long.MIN_VALUE

    /** The time to start the scan, on the same clock as the arguments. */
    fun scanAt(lastChangeAt: Long, lastScanAt: Long): Long {
        val settled = lastChangeAt + QUIET_MS
        return if (lastScanAt == NEVER) settled else maxOf(settled, lastScanAt + MIN_GAP_MS)
    }
}
