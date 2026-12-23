package com.madmax.player.core.audioinfo

/**
 * What the output that is actually playing reports about its buffers, for Audio Info.
 * [framesPerBuffer] is one buffer (one AAudio/Oboe burst, or the whole AudioTrack buffer);
 * [bufferCount] is how many of them are queued. [outputLatencyMs] is measured from the
 * output's timestamps when it has them, or -1 when unknown.
 */
data class SinkStats(
        val bufferCount: Int,
        val framesPerBuffer: Int,
        val sampleRate: Int,
        val outputLatencyMs: Int
) {
    private val count get() = bufferCount.coerceAtLeast(1)

    /** Milliseconds held in one buffer, or 0 when unknown. */
    val bufferMs: Int
        get() = if (sampleRate > 0 && framesPerBuffer > 0) (framesPerBuffer * 1000L / sampleRate).toInt() else 0

    /** Milliseconds held in all queued buffers. */
    val totalBufferMs: Int get() = bufferMs * count

    /** `2x (80 ms, 3840 frames)`, or a dash when the output reported nothing usable. */
    fun buffersLabel(): String =
        if (bufferMs <= 0) "—" else "${count}x ($bufferMs ms, $framesPerBuffer frames)"
}
