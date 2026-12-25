package com.madmax.player.utils.queuedrag

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Source checks for drag-to-queue: every list of songs or song collections offers it, the
 * playing queue (which has its own reorder/swipe) does not, and screens get it from
 * MediaFragment, so no screen file (Search included) needs its own code.
 */
class QueueDragWiringTest {

    private val adapters = "src/main/java/com/madmax/player/adapters"

    private fun source(path: String): String =
            listOf(File(path), File("music/$path")).first { it.isFile }.readText()

    @Test
    fun everySongAndCollectionListIsADragSource() {
        val lists = listOf(
                "AdapterSongs", "AdapterFavorites", "AdapterRecentlyAdded", "AdapterSelections",
                "AdapterMostPlayed", "AdapterMostSkipped", "AdapterRecentlyPlayed",
                "AdapterSongsWithStat", "AdapterBookmarks", "AdapterSearch", "AdapterFolderHierarchy",
                "AdapterAlbums", "AdapterArtists", "AdapterAlbumArtists", "AdapterComposers",
                "AdapterPlaylists", "AdapterFolders", "AdapterGenres", "AdapterYear"
        ).map { "$adapters/ui/lists/$it.kt" } + "$adapters/ui/page/PageAdapter.kt"
        val missing = lists.filterNot {
            val s = source(it)
            s.contains("QueueDragSource {") && s.contains("override fun queueDragItem(position: Int)")
        }
        assertTrue("Not drag sources: $missing", missing.isEmpty())
    }

    @Test
    fun playingQueueIsNotADragSource() {
        assertFalse(source("$adapters/ui/lists/AdapterPlayingQueue.kt").contains("QueueDragSource"))
    }

    @Test
    fun mediaFragmentAttachesItToEveryScreen() {
        val s = source("src/main/java/com/madmax/player/extensions/fragments/MediaFragment.kt")
        assertTrue(s.contains("QueueDragController.attachToLists(view)"))
        // The same queue calls as the menus: append, never replace or jump.
        assertTrue(s.contains("is QueueDragItem.Song -> MediaPlaybackManager.addToQueue(item.audio)"))
        val drop = s.substringAfter("private fun addDraggedToQueue").substringBefore("\n    /**")
        assertFalse(drop.contains("setMediaItems") || drop.contains("insertAndPlay") || drop.contains("playNext"))
    }
}
