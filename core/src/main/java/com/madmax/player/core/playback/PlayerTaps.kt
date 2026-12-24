package com.madmax.player.core.playback

/** Player-screen tap options: what tapping the song title does, and when Previous restarts. */
object PlayerTaps {

    const val TITLE_TAP_NONE = 0
    const val TITLE_TAP_ALBUM = 1
    const val TITLE_TAP_ARTIST = 2
    const val TITLE_TAP_QUEUE = 3
    const val TITLE_TAP_INFO = 4
    val TITLE_TAPS = intArrayOf(TITLE_TAP_NONE, TITLE_TAP_ALBUM, TITLE_TAP_ARTIST, TITLE_TAP_QUEUE, TITLE_TAP_INFO)

    const val DEFAULT_PREVIOUS_RESTART_MS = 3000L
    /** 0 = Previous always goes to the previous song. */
    val PREVIOUS_RESTART_CHOICES = longArrayOf(0L, 2000L, 3000L, 5000L, 10_000L)

    fun titleTapOrDefault(stored: Int): Int = if (stored in TITLE_TAPS) stored else TITLE_TAP_NONE

    fun previousRestartOrDefault(stored: Long): Long =
        if (stored in PREVIOUS_RESTART_CHOICES) stored else DEFAULT_PREVIOUS_RESTART_MS

    const val RESTART = 0
    const val PREVIOUS_SONG = 1

    /**
     * What Previous does from the headset, notification, Bluetooth or widget: [RESTART] this
     * song or go to the [PREVIOUS_SONG]. The first song in the queue can only restart.
     */
    fun previousAction(positionMs: Long, thresholdMs: Long, hasPrevious: Boolean): Int =
        if (!hasPrevious || previousRestarts(positionMs, thresholdMs)) RESTART else PREVIOUS_SONG

    /** True when Previous should go back to the start of this song instead of the song before. */
    fun previousRestarts(positionMs: Long, thresholdMs: Long): Boolean =
        thresholdMs > 0L && positionMs > thresholdMs
}
