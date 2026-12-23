package com.madmax.player.core.playback

/**
 * When a track counts as played (Poweramp's "Count as played"): after the given share of the
 * track has been reached. 0 % counts it as soon as it starts, which was MadMax's only behaviour.
 */
object PlayCountPolicy {

    /** Choices offered in Settings, in percent. */
    val PERCENT_CHOICES = intArrayOf(0, 10, 25, 50, 75, 90)

    /** Upper limit: the last moments of a track are often never reported before it ends. */
    const val MAX_PERCENT = 95

    /** Used instead of a percentage when the track's duration is not known. */
    const val UNKNOWN_DURATION_THRESHOLD_MS = 30_000L

    fun thresholdMs(durationMs: Long, percent: Int): Long {
        val p = percent.coerceIn(0, MAX_PERCENT)
        return when {
            p == 0 -> 0L
            durationMs <= 0L -> UNKNOWN_DURATION_THRESHOLD_MS
            else -> durationMs * p / 100L
        }
    }

    fun isCounted(positionMs: Long, durationMs: Long, percent: Int): Boolean =
        positionMs >= thresholdMs(durationMs, percent)
}
