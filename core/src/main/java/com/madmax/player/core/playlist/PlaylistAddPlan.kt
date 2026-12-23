package com.madmax.player.core.playlist

/**
 * Plans adding songs to a playlist. By default a playlist holds each song once (keyed by its
 * hash), so songs already in it are skipped and keep their place, and repeated songs in the
 * request are added once. With allowDuplicates (Settings > Library > Allow Duplicates In
 * Playlists) every requested song is added, repeats included.
 */
object PlaylistAddPlan {

    /**
     * @property shiftExistingBy How far the songs already in the playlist move down (adding at the start).
     * @property entries Songs to add as (hash, position), in order.
     */
    data class Plan(val shiftExistingBy: Int, val entries: List<Pair<Long, Int>>)

    fun plan(
            existing: Set<Long>,
            maxPosition: Int,
            newHashes: List<Long>,
            atStart: Boolean,
            allowDuplicates: Boolean = false,
    ): Plan {
        val fresh = if (allowDuplicates) newHashes else newHashes.distinct().filterNot { it in existing }
        if (fresh.isEmpty()) return Plan(0, emptyList())
        return if (atStart) {
            Plan(fresh.size, fresh.mapIndexed { i, hash -> hash to i })
        } else {
            val start = maxPosition.coerceAtLeast(-1) + 1
            Plan(0, fresh.mapIndexed { i, hash -> hash to start + i })
        }
    }
}
