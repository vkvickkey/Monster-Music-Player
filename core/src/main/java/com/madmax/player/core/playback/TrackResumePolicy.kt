package com.madmax.player.core.playback

/**
 * Rules for remembering where each long track was left (Poweramp: Restore track position),
 * so audiobooks, podcasts and long mixes continue where they stopped.
 */
object TrackResumePolicy {

    /** "Remember for tracks longer than" choices in minutes; 0 turns the feature off. */
    val MIN_MINUTES_CHOICES = intArrayOf(0, 5, 10, 20, 30, 60)
    const val DEFAULT_MIN_MINUTES = 20

    /** "Rewind when resuming" choices in seconds. */
    val REWIND_SECONDS_CHOICES = intArrayOf(0, 3, 5, 10, 30)
    const val DEFAULT_REWIND_SECONDS = 5

    /** Positions before this are "barely started" and not worth remembering. */
    const val MIN_SAVED_POSITION_MS = 10_000L

    /** Within this distance of the end (or 2 % of the track, whichever is more) it counts as finished. */
    const val END_MARGIN_MS = 10_000L

    fun isEligible(durationMs: Long, minMinutes: Int): Boolean =
        minMinutes > 0 && durationMs >= minMinutes * 60_000L

    private fun endMarginMs(durationMs: Long): Long = maxOf(END_MARGIN_MS, durationMs / 50)

    /** True when a track left at [positionMs] was (practically) played to the end: forget its position. */
    fun isFinished(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs >= durationMs - endMarginMs(durationMs)

    /**
     * The position to store for a track left at [positionMs], or null when there is nothing
     * worth storing (barely started, or finished — see [isFinished]).
     */
    fun positionToSave(positionMs: Long, durationMs: Long): Long? = when {
        positionMs < MIN_SAVED_POSITION_MS -> null
        durationMs > 0 && positionMs >= durationMs - endMarginMs(durationMs) -> null
        else -> positionMs
    }

    /** Where to start a track whose stored position is [savedMs], or null to start from the beginning. */
    fun resumeTarget(savedMs: Long, durationMs: Long, rewindSeconds: Int): Long? {
        if (positionToSave(savedMs, durationMs) == null) return null
        return (savedMs - rewindSeconds.coerceAtLeast(0) * 1000L).coerceAtLeast(0L)
    }
}
