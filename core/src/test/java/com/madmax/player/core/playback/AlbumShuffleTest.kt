package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class AlbumShuffleTest {

    private data class Song(val album: String, val track: Int)

    private val library = listOf(
            Song("A", 1), Song("A", 2), Song("A", 3),
            Song("B", 1), Song("B", 2),
            Song("C", 1), Song("C", 2), Song("C", 3), Song("C", 4),
            Song("D", 1)
    )

    private val byTrack = compareBy<Song> { it.track }

    /** Splits a result into its runs of equal album keys. */
    private fun runs(list: List<Song>): List<List<Song>> {
        val out = mutableListOf<MutableList<Song>>()
        for (song in list) {
            if (out.isEmpty() || out.last().last().album != song.album) out.add(mutableListOf(song))
            else out.last().add(song)
        }
        return out
    }

    @Test
    fun keepsEverySongOnce() {
        for (seed in 0 until 20) {
            val result = AlbumShuffle.shuffle(library, { it.album }, null, byTrack, Random(seed))
            assertEquals(library.size, result.size)
            assertEquals(library.toSet(), result.toSet())
        }
    }

    @Test
    fun albumsStayTogetherInTrackOrder() {
        val scrambled = library.shuffled(Random(7))
        for (seed in 0 until 20) {
            val result = AlbumShuffle.shuffle(scrambled, { it.album }, null, byTrack, Random(seed))
            val runs = runs(result)
            assertEquals(4, runs.size)
            for (run in runs) {
                assertEquals(run.sortedBy { it.track }, run)
            }
        }
    }

    @Test
    fun albumOrderChangesWithSeed() {
        val orders = (0 until 30).map { seed ->
            runs(AlbumShuffle.shuffle(library, { it.album }, null, byTrack, Random(seed))).map { it.first().album }
        }.toSet()
        assertTrue(orders.size > 1)
    }

    @Test
    fun firstSongLeadsAndEarlierTracksGoLast() {
        val tapped = Song("C", 3)
        for (seed in 0 until 20) {
            val result = AlbumShuffle.shuffle(library, { it.album }, tapped, byTrack, Random(seed))
            assertEquals(tapped, result[0])
            assertEquals(Song("C", 4), result[1])
            assertEquals(listOf(Song("C", 1), Song("C", 2)), result.takeLast(2))
            assertEquals(library.size, result.size)
        }
    }

    @Test
    fun firstSongAtAlbumStartHasNoTail() {
        val result = AlbumShuffle.shuffle(library, { it.album }, Song("B", 1), byTrack, Random(3))
        assertEquals(listOf(Song("B", 1), Song("B", 2)), result.take(2))
        assertEquals(4, runs(result).size)
    }

    @Test
    fun withoutComparatorKeepsInputOrderInsideAlbum() {
        val input = listOf(Song("A", 3), Song("B", 1), Song("A", 1), Song("A", 2))
        val result = AlbumShuffle.shuffle(input, { it.album }, null, null, Random(1))
        assertEquals(listOf(Song("A", 3), Song("A", 1), Song("A", 2)), result.filter { it.album == "A" })
    }

    @Test
    fun emptyAndUnknownFirst() {
        assertEquals(emptyList<Song>(), AlbumShuffle.shuffle(emptyList<Song>(), { it.album }))
        val result = AlbumShuffle.shuffle(library, { it.album }, Song("Z", 1), byTrack, Random(5))
        assertEquals(library.size, result.size)
    }

    @Test
    fun leadingNumberParsesTags() {
        assertEquals(3, AlbumShuffle.leadingNumber("3"))
        assertEquals(3, AlbumShuffle.leadingNumber(" 03/12"))
        assertEquals(Int.MAX_VALUE, AlbumShuffle.leadingNumber(null))
        assertEquals(1, AlbumShuffle.leadingNumber("", 1))
        assertEquals(1, AlbumShuffle.leadingNumber("x", 1))
    }
}
