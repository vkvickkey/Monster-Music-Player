package com.madmax.player.core.playback

/**
 * Keeps the unshuffled ("original") queue in step with edits made to the queue that is
 * actually playing.
 *
 * While shuffle is on, the playing queue is a shuffled copy. Songs added, removed or replaced
 * there must also be added, removed or replaced in the original order, or they are lost (or
 * come back) when shuffle is turned off. Reordering the shuffled queue does not change the
 * original order.
 */
object QueueSync {

    /**
     * Returns [original] with the edit that turned [before] into [after] applied to it.
     *
     * - Every song in [before] but not in [after] (counted per occurrence) is removed from the
     *   first matching place in [original].
     * - Every song in [after] but not in [before] is added: right after the song with key
     *   [anchorKey] when it is in [original] (Play next keeps the added songs after the playing
     *   song), otherwise at the end. Several added songs keep their order from [after].
     * - Songs present in both keep their place in [original], but take the object from [after],
     *   so changes such as a toggled favourite reach the original queue too.
     */
    fun <T> reconcile(
            original: List<T>,
            before: List<T>,
            after: List<T>,
            anchorKey: Long?,
            key: (T) -> Long,
    ): List<T> {
        val beforeCounts = counts(before, key)
        val afterCounts = counts(after, key)

        // Songs to remove from the original queue, per key.
        val toRemove = HashMap<Long, Int>()
        for ((k, n) in beforeCounts) {
            val left = n - (afterCounts[k] ?: 0)
            if (left > 0) toRemove[k] = left
        }

        // Songs to add, in the order they appear in the new queue.
        val seenAfter = HashMap<Long, Int>()
        val added = ArrayList<T>()
        for (item in after) {
            val k = key(item)
            val seen = (seenAfter[k] ?: 0) + 1
            seenAfter[k] = seen
            if (seen > (beforeCounts[k] ?: 0)) added.add(item)
        }

        val latest = HashMap<Long, T>()
        for (item in after) latest[key(item)] = item

        val result = ArrayList<T>(original.size + added.size)
        for (item in original) {
            val k = key(item)
            val pending = toRemove[k] ?: 0
            if (pending > 0) {
                toRemove[k] = pending - 1
                continue
            }
            result.add(latest[k] ?: item)
        }

        if (added.isEmpty()) return result

        val anchorIndex = if (anchorKey == null) -1 else result.indexOfFirst { key(it) == anchorKey }
        if (anchorIndex >= 0) {
            result.addAll(anchorIndex + 1, added)
        } else {
            result.addAll(added)
        }
        return result
    }

    private fun <T> counts(items: List<T>, key: (T) -> Long): HashMap<Long, Int> {
        val map = HashMap<Long, Int>()
        for (item in items) {
            val k = key(item)
            map[k] = (map[k] ?: 0) + 1
        }
        return map
    }
}
