package com.madmax.player.core.audioinfo

import kotlin.math.log10

/**
 * The latest output peaks, left and right, published by the DSP after each audio block and
 * read by the live meter in Audio Info. Linear values, 1.0 = 0 dBFS. When nothing has been
 * published for [STALE_NANOS] (paused, stopped, DSP bypassed), the level reads as silence.
 */
object LiveLevels {

    const val STALE_NANOS = 300_000_000L

    @Volatile private var peakL = 0f
    @Volatile private var peakR = 0f
    @Volatile private var updatedAt = Long.MIN_VALUE

    fun publish(left: Float, right: Float, nowNanos: Long = System.nanoTime()) {
        peakL = left
        peakR = right
        updatedAt = nowNanos
    }

    private fun fresh(nowNanos: Long) =
        updatedAt != Long.MIN_VALUE && nowNanos - updatedAt <= STALE_NANOS

    fun left(nowNanos: Long = System.nanoTime()): Float = if (fresh(nowNanos)) peakL else 0f

    fun right(nowNanos: Long = System.nanoTime()): Float = if (fresh(nowNanos)) peakR else 0f

    fun toDb(linear: Float): Float = if (linear <= 0f) Float.NEGATIVE_INFINITY else 20f * log10(linear)
}

/**
 * Peak meter movement: jumps up at once, falls [FALL_DB_PER_SEC], never below [FLOOR_DB].
 */
class MeterBallistics {

    private var levelDb = FLOOR_DB

    /** Moves toward [inputDb] after [dtMs] milliseconds and returns the shown level in dB. */
    fun update(inputDb: Float, dtMs: Float): Float {
        val input = if (inputDb.isNaN()) FLOOR_DB else inputDb.coerceAtLeast(FLOOR_DB)
        levelDb = if (input >= levelDb) input
        else maxOf(input, levelDb - FALL_DB_PER_SEC * dtMs / 1000f)
        return levelDb
    }

    companion object {
        const val FLOOR_DB = -60f
        const val FALL_DB_PER_SEC = 20f

        /** How full the bar is, 0..1, linear in dB from [FLOOR_DB] to 0 dBFS. */
        fun fill(db: Float): Float = ((db - FLOOR_DB) / -FLOOR_DB).coerceIn(0f, 1f)
    }
}
