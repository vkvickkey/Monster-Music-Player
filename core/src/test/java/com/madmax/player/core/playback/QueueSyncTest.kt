package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueSyncTest {

    private data class Song(val id: Long, val favourite: Boolean = false)

    private fun songs(vararg ids: Long) = ids.map { Song(it) }
    private fun ids(list: List<Song>) = list.map { it.id }

    private fun reconcile(original: List<Song>, before: List<Song>, after: List<Song>, anchor: Long?) =
        QueueSync.reconcile(original, before, after, anchor) { it.id }

    @Test
    fun addedWhileShuffledIsKeptAtTheEnd() {
        val original = songs(1, 2, 3, 4)
        val shuffled = songs(3, 1, 4, 2)
        val edited = songs(3, 1, 9, 4, 2) // "Add to queue" scattered it among upcoming songs
        assertEquals(listOf(1L, 2, 3, 4, 9), ids(reconcile(original, shuffled, edited, null)))
    }

    @Test
    fun playNextGoesAfterThePlayingSong() {
        val original = songs(1, 2, 3, 4)
        val shuffled = songs(3, 1, 4, 2)
        val edited = songs(3, 7, 8, 1, 4, 2)
        assertEquals(listOf(1L, 2, 3, 7, 8, 4), ids(reconcile(original, shuffled, edited, 3)))
    }

    @Test
    fun removedSongLeavesTheOriginalToo() {
        val original = songs(1, 2, 3, 4)
        val shuffled = songs(3, 1, 4, 2)
        assertEquals(listOf(1L, 2, 3), ids(reconcile(original, shuffled, songs(3, 1, 2), null)))
    }

    @Test
    fun reorderDoesNotChangeTheOriginalOrder() {
        val original = songs(1, 2, 3, 4)
        val shuffled = songs(3, 1, 4, 2)
        assertEquals(listOf(1L, 2, 3, 4), ids(reconcile(original, shuffled, songs(3, 2, 4, 1), 3)))
    }

    @Test
    fun clearKeepsOnlyThePlayingSong() {
        val original = songs(1, 2, 3, 4)
        assertEquals(listOf(3L), ids(reconcile(original, songs(3, 1, 4, 2), songs(3), 3)))
    }

    @Test
    fun duplicatesAreCountedPerOccurrence() {
        val original = songs(1, 2, 1, 3)
        val shuffled = songs(1, 3, 2, 1)
        // One of the two copies of song 1 removed.
        assertEquals(listOf(2L, 1, 3), ids(reconcile(original, shuffled, songs(3, 2, 1), null)))
        // A third copy added.
        assertEquals(listOf(1L, 2, 1, 3, 1), ids(reconcile(original, shuffled, songs(1, 3, 2, 1, 1), null)))
    }

    @Test
    fun replacedObjectReachesTheOriginal() {
        val original = songs(1, 2, 3)
        val before = songs(2, 3, 1)
        val after = listOf(Song(2), Song(3, favourite = true), Song(1))
        val result = reconcile(original, before, after, null)
        assertEquals(listOf(1L, 2, 3), ids(result))
        assertEquals(true, result[2].favourite)
    }

    @Test
    fun missingAnchorAppends() {
        assertEquals(listOf(1L, 2, 5), ids(reconcile(songs(1, 2), songs(2, 1), songs(2, 5, 1), 42)))
    }
}
