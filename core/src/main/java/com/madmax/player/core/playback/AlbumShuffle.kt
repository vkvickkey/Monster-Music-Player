package com.madmax.player.core.playback

import kotlin.random.Random

/**
 * Album shuffle: the albums come in a random order, but the songs of one album stay together
 * and play in their album order. Plain Kotlin with no Android types, so callers pass the album
 * key and the in-album order as functions.
 */
object AlbumShuffle {

    /** Shuffle mode value: shuffle single songs (the classic shuffle). */
    const val MODE_SONGS = 0

    /** Shuffle mode value: shuffle the order of albums, keep each album in track order. */
    const val MODE_ALBUMS = 1

    val MODES = intArrayOf(MODE_SONGS, MODE_ALBUMS)

    /**
     * Returns [items] grouped by [key], with the groups in random order.
     *
     * @param items        Songs to shuffle.
     * @param key          Album key of a song; songs with equal keys form one album.
     * @param first        Song that has to come first (the tapped or playing song), or null.
     *                     Its album is played first, starting at that song. Songs of that album
     *                     placed before it go to the very end of the result, still in order.
     * @param inAlbumOrder Order inside one album. Null keeps the order the songs have in [items].
     * @param random       Source of randomness (seeded in tests).
     */
    fun <T, K> shuffle(
            items: List<T>,
            key: (T) -> K,
            first: T? = null,
            inAlbumOrder: Comparator<in T>? = null,
            random: Random = Random.Default
    ): List<T> {
        if (items.isEmpty()) return emptyList()

        val groups = LinkedHashMap<K, MutableList<T>>()
        for (item in items) {
            groups.getOrPut(key(item)) { mutableListOf() }.add(item)
        }

        val albums: MutableList<List<T>> = groups.values.map { group ->
            if (inAlbumOrder != null) group.sortedWith(inAlbumOrder) else group.toList()
        }.toMutableList()

        val result = ArrayList<T>(items.size)
        var tail: List<T> = emptyList()

        if (first != null) {
            val albumIndex = albums.indexOfFirst { album -> album.any { it == first } }
            if (albumIndex >= 0) {
                val album = albums.removeAt(albumIndex)
                val at = album.indexOfFirst { it == first }
                result.addAll(album.subList(at, album.size))
                tail = album.subList(0, at)
            }
        }

        albums.shuffle(random)
        for (album in albums) {
            result.addAll(album)
        }
        result.addAll(tail)
        return result
    }

    /**
     * Leading number of a tag such as a track or disc number ("3", "03" or "3/12"), or
     * [fallback] when there is none.
     */
    fun leadingNumber(text: String?, fallback: Int = Int.MAX_VALUE): Int {
        val digits = text?.trim()?.takeWhile { it.isDigit() }.orEmpty()
        return digits.toIntOrNull() ?: fallback
    }
}
