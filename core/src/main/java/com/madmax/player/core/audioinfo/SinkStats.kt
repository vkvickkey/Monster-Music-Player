package com.madmax.player.core.audioinfo

import java.util.Locale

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
        val outputLatencyMs: Int,
        /** Underruns since the output opened; -1 when the output can't count them. */
        val underruns: Int = -1,
        /** Sample format the stream opened with: 0 float, 16/24/32 integer, -1 unknown. */
        val streamBits: Int = -1,
        /** Android's id of the device the stream plays on; 0 when the output can't say. */
        val deviceId: Int = 0
) {
    private val count get() = bufferCount.coerceAtLeast(1)

    private val known get() = sampleRate > 0 && framesPerBuffer > 0

    /** Milliseconds held in one buffer (not rounded), or 0 when unknown. */
    val bufferMs: Double
        get() = if (known) framesPerBuffer * 1000.0 / sampleRate else 0.0

    /** Milliseconds held in all queued buffers, worked out from all frames at once. */
    val totalBufferMs: Int
        get() = if (known) (framesPerBuffer.toLong() * count * 1000L / sampleRate).toInt() else 0

    /**
     * `2x (80 ms, 3840 frames)`, with one decimal for short bursts (`2x (0.7 ms, 32 frames)`),
     * or a dash when the output reported nothing usable.
     */
    fun buffersLabel(): String {
        if (!known) return "—"
        val ms = String.format(Locale.US, "%.1f", bufferMs).removeSuffix(".0")
        return "${count}x ($ms ms, $framesPerBuffer frames)"
    }

    companion object {
        /**
         * [previous] when it already holds exactly these values, else a new [SinkStats]. The sink
         * refreshes its stats every 500 ms on the mixer thread; reusing the unchanged object
         * keeps that refresh from allocating while nothing changes (the object stays immutable,
         * so Audio Info can read it from another thread).
         */
        fun reuseOrNew(previous: SinkStats?, bufferCount: Int, framesPerBuffer: Int, sampleRate: Int,
                       outputLatencyMs: Int, underruns: Int = -1, streamBits: Int = -1,
                       deviceId: Int = 0): SinkStats =
            if (previous != null && previous.bufferCount == bufferCount &&
                    previous.framesPerBuffer == framesPerBuffer && previous.sampleRate == sampleRate &&
                    previous.outputLatencyMs == outputLatencyMs && previous.underruns == underruns &&
                    previous.streamBits == streamBits && previous.deviceId == deviceId) previous
            else SinkStats(bufferCount, framesPerBuffer, sampleRate, outputLatencyMs, underruns, streamBits, deviceId)
    }
}
