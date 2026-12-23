package com.madmax.player.core.playback

import kotlin.random.Random

/** Rules for where songs land in the play queue and what happens when it runs out. */
object QueuePolicy {

    /** When the last song of the queue ends (repeat off): go back to the first song, paused. */
    const val END_GO_TO_FIRST = 0

    /** When the last song of the queue ends (repeat off): stay on the last song, paused at its start. */
    const val END_STAY_ON_LAST = 1

    val END_ACTIONS = intArrayOf(END_GO_TO_FIRST, END_STAY_ON_LAST)

    /**
     * Index at which a "Play next" song is inserted.
     *
     * Normally right after the playing song ([current] + 1). With [keepOrder], a song sent to
     * "Play next" while earlier "Play next" songs are still waiting goes after the last of
     * them ([lastPlayNextIndex]), so several songs play in the order they were chosen
     * instead of in reverse.
     */
    fun playNextIndex(current: Int, size: Int, lastPlayNextIndex: Int, keepOrder: Boolean): Int {
        val afterCurrent = (current + 1).coerceIn(0, size)
        if (!keepOrder || lastPlayNextIndex <= current || lastPlayNextIndex >= size) return afterCurrent
        return lastPlayNextIndex + 1
    }

    /** Queue index to stop on when the queue has ended (repeat off), for a queue of [size] songs. */
    fun endIndex(action: Int, size: Int): Int =
        if (action == END_STAY_ON_LAST && size > 0) size - 1 else 0

    /**
     * Random index for a song added to a queue of [size] songs while shuffle is on, somewhere
     * after the playing song ([current]) and at most at the end. Used when added songs should
     * be scattered among the upcoming songs instead of appended in order.
     */
    fun randomUpcomingIndex(current: Int, size: Int, random: Random = Random.Default): Int {
        val from = (current + 1).coerceIn(0, size)
        return random.nextInt(from, size + 1)
    }
}
