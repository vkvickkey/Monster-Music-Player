package com.madmax.player.core.playback

/**
 * The extra buttons in the media notification and lock-screen controls (Settings > Audio >
 * Notification). Android shows play/pause, previous and next itself, plus two slots chosen here.
 */
object NotificationButtons {

    const val NONE = 0
    const val REPEAT = 1
    const val FAVORITE = 2
    const val SHUFFLE = 3
    const val REWIND = 4
    const val FORWARD = 5

    val CHOICES = intArrayOf(NONE, REPEAT, FAVORITE, SHUFFLE, REWIND, FORWARD)

    const val DEFAULT_LEFT = REPEAT
    const val DEFAULT_RIGHT = FAVORITE

    /** How far the rewind and forward buttons jump, in milliseconds. */
    const val SEEK_STEP_MS = 10_000L

    fun isValid(button: Int) = button in CHOICES

    /** The buttons to show, left to right: empty slots and a repeated button are dropped. */
    fun slots(left: Int, right: Int): List<Int> =
        listOf(left, right).filter { it != NONE && isValid(it) }.distinct()

    /** Position after a rewind or forward press, kept inside the track. */
    fun seekTarget(positionMs: Long, durationMs: Long, forward: Boolean): Long {
        val target = if (forward) positionMs + SEEK_STEP_MS else positionMs - SEEK_STEP_MS
        val end = if (durationMs > 0) durationMs else Long.MAX_VALUE
        return target.coerceIn(0L, end)
    }
}
