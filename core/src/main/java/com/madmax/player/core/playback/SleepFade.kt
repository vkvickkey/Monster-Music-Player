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

    /** The fade is running but no longer wanted (set to Off, or "finish the last song" turned on). */
    fun shouldCancel(windowMs: Long, fading: Boolean): Boolean = fading && windowMs <= 0

    /**
     * Where a fade restarted mid-window (after a resume or a seek) begins: the level the fade
     * would have reached by now, so it neither jumps to full volume nor stays silent.
     */
    fun restartGain(remainingMs: Long, windowMs: Long): Double =
        if (windowMs <= 0) 1.0 else (remainingMs.toDouble() / windowMs).coerceIn(0.0, 1.0)

    fun label(seconds: Int): String = when {
        seconds <= 0 -> "Off"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "$seconds s"
    }
}
