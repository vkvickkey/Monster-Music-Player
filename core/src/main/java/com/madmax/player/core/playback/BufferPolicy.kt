package com.madmax.player.core.playback

/**
 * How much audio the player decodes ahead (Media3 `DefaultLoadControl` durations).
 * Automatic keeps the values MadMax always used; a fixed size suits slow storage (SD cards,
 * network shares) or saves memory.
 */
object BufferPolicy {

    /** Decode-ahead sizes offered in settings, in seconds; 0 = automatic. */
    val CHOICES = intArrayOf(0, 5, 10, 20, 30, 60)

    /** `[minBufferMs, maxBufferMs, bufferForPlaybackMs, bufferForPlaybackAfterRebufferMs]`. */
    fun durations(settingSeconds: Int, hires: Boolean): IntArray {
        if (settingSeconds <= 0) {
            return if (hires) intArrayOf(5_000, 15_000, 2_000, 3_000) else intArrayOf(2_500, 10_000, 1_000, 2_000)
        }
        val max = settingSeconds.coerceIn(2, 120) * 1000
        val min = maxOf(1_000, max / 2)
        val start = minOf(if (hires) 2_000 else 1_000, min)
        val rebuffer = minOf(if (hires) 3_000 else 2_000, min)
        return intArrayOf(min, max, start, rebuffer)
    }
}
