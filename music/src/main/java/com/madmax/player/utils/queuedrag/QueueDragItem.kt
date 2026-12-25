package com.madmax.player.utils.queuedrag

import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.sort.PageSort.sortedForAlbumPage
import com.madmax.player.repository.sort.PageSort.sortedForArtistPage
import com.madmax.player.repository.sort.PageSort.sortedForComposerPage
import com.madmax.player.repository.sort.PageSort.sortedForFolderPage
import com.madmax.player.repository.sort.PageSort.sortedForGenrePage
import com.madmax.player.repository.sort.PageSort.sortedForYearPage

/** What a row adds to the queue when it is dragged onto the "Add to queue" target. */
sealed class QueueDragItem {

    /** One song: appended with MediaPlaybackManager.addToQueue. */
    class Song(val audio: Audio) : QueueDragItem()

    /** A playlist's songs, as its menu's "Add all to queue" adds them. */
    class Songs(val songs: List<Audio>) : QueueDragItem()

    /**
     * An album, artist, folder, genre, year or composer: its songs are looked up by path and
     * added in the order its own page shows them, like the menus' "Add all to queue".
     */
    class Paths(val songPaths: List<String>, val order: Order) : QueueDragItem()

    enum class Order(val sort: (List<Audio>) -> List<Audio>) {
        ALBUM({ it.sortedForAlbumPage() }),
        ARTIST({ it.sortedForArtistPage() }),
        COMPOSER({ it.sortedForComposerPage() }),
        FOLDER({ it.sortedForFolderPage() }),
        GENRE({ it.sortedForGenrePage() }),
        YEAR({ it.sortedForYearPage() })
    }
}

/**
 * Implemented by list adapters whose rows can be dragged to the queue. Returns null for rows
 * that can't (headers, carousels), and those rows behave exactly as before.
 */
interface QueueDragSource {
    fun queueDragItem(position: Int): QueueDragItem?
}
