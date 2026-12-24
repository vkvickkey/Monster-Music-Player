package com.madmax.player.core.playback

/**
 * Sleep timer fade-out: the volume fades to silence over the last [windowMs] of the timer, so
 * the music doesn't stop with a jolt. Off when "finish the last song" is on, because the song
 * keeps playing after the timer ends.
 */
object SleepFade {

    val CHOICES_SEC = intArrayOf(0, 10, 30, 60)
    const val DEFAULT_SEC = 30

    fun windowMs(seconds: Int, finishLastSong: Boolean): Long =
        if (finishLastSong || seconds <= 0) 0L else seconds * 1000L

    /** True on the first timer tick inside the window while music is playing. */
    fun shouldStart(remainingMs: Long, windowMs: Long, fading: Boolean, playing: Boolean): Boolean =
        windowMs > 0 && playing && !fading && remainingMs in 1..windowMs

    fun label(seconds: Int): String = when {
        seconds <= 0 -> "Off"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "$seconds s"
    }
}
