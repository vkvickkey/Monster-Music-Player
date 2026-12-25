package com.madmax.player.engine.processors

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.madmax.player.preferences.AudioPreferences
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.pow

/**
 * Skip silence for music: removes the silence at the start and at the end of each track and
 * shortens long silent gaps inside a track (hidden-track gaps) to [KEPT_GAP_SECONDS]. Rests and
 * quiet passages shorter than that are never touched, so the music plays as written.
 *
 * - Start: silent blocks are dropped until the first sample above the threshold; the block that
 *   holds it starts exactly at that frame.
 * - Inside the track: silent blocks are held. When the music comes back the held silence plays
 *   first, unchanged. Silence beyond [KEPT_GAP_SECONDS] is dropped.
 * - End: whatever silence is still held when the track ends is dropped.
 *
 * The threshold comes from [AudioPreferences.getSkipSilenceThresholdDb] (default −60 dBFS) and
 * is read when the processor is configured, which is once per track. The hold buffer is made in
 * [onConfigure], never per block.
 */
@OptIn(UnstableApi::class)
class SilenceTrimmingProcessor(
        private val enabled: () -> Boolean = { AudioPreferences.isSkipSilenceEnabled() },
        private val thresholdDb: () -> Float = { AudioPreferences.getSkipSilenceThresholdDb() },
) : BaseAudioProcessor() {

    companion object {
        /** Longest silence kept inside a track; longer gaps are shortened to this. */
        const val KEPT_GAP_SECONDS = 2

        fun dbToLinear(db: Float): Float = 10f.pow(db / 20f)
    }

    @Volatile
    private var silenceThreshold: Float = dbToLinear(AudioPreferences.DEFAULT_SKIP_SILENCE_THRESHOLD_DB)

    /** Overrides the threshold until the next [onConfigure] (linear, full scale = 1). */
    fun setThreshold(threshold: Float) {
        this.silenceThreshold = threshold
    }

    fun getThreshold(): Float = silenceThreshold

    private var bytesPerFrame = 0
    private var held = ByteArray(0)
    private var heldBytes = 0

    /** False until the first sound of the track has passed. */
    private var started = false

    /** Set by [onConfigure] so the [onFlush] that follows starts a new track, not a seek. */
    private var newTrack = true

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val bytesPerSample = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_FLOAT -> 4
            else -> return AudioProcessor.AudioFormat.NOT_SET
        }
        // Off: inactive for this track, the audio passes untouched.
        if (!enabled()) return AudioProcessor.AudioFormat.NOT_SET
        silenceThreshold = dbToLinear(thresholdDb())
        bytesPerFrame = bytesPerSample * inputAudioFormat.channelCount
        val cap = inputAudioFormat.sampleRate * KEPT_GAP_SECONDS * bytesPerFrame
        if (held.size != cap) held = ByteArray(cap)
        heldBytes = 0
        newTrack = true
        return inputAudioFormat
    }

    /** Index (in bytes from [from]) of the first frame with a sample above the threshold, or −1. */
    private fun firstLoudFrame(buf: ByteBuffer, from: Int, to: Int): Int {
        val float = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val threshold = silenceThreshold
        var i = from
        while (i < to) {
            val sample = if (float) buf.getFloat(i) else buf.getShort(i) / 32768f
            if (abs(sample) > threshold) return (i - from) / bytesPerFrame * bytesPerFrame
            i += if (float) 4 else 2
        }
        return -1
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val from = inputBuffer.position()
        val to = inputBuffer.limit()
        val remaining = to - from
        if (remaining == 0) return

        val loud = firstLoudFrame(inputBuffer, from, to)

        if (loud < 0) {
            // A silent block: dropped before the first sound, held (up to the cap) after it.
            if (started) {
                val n = minOf(remaining, held.size - heldBytes)
                if (n > 0) {
                    inputBuffer.get(held, heldBytes, n)
                    heldBytes += n
                }
            }
            inputBuffer.position(to)
            return
        }

        if (!started) {
            // The first sound: start exactly at its frame, nothing held yet.
            started = true
            inputBuffer.position(from + loud)
            val buffer = replaceOutputBuffer(remaining - loud)
            buffer.put(inputBuffer)
            buffer.flip()
            return
        }

        // Sound after a held silence: play the silence first, unchanged, then this block.
        val buffer = replaceOutputBuffer(heldBytes + remaining)
        if (heldBytes > 0) buffer.put(held, 0, heldBytes)
        heldBytes = 0
        buffer.put(inputBuffer)
        buffer.flip()
    }

    override fun onQueueEndOfStream() {
        // Silence still held at the end of the track is trailing silence: drop it.
        heldBytes = 0
    }

    override fun onFlush() {
        heldBytes = 0
        // A new track trims its leading silence; a seek inside a track does not skip a rest.
        if (newTrack) started = false
        newTrack = false
    }

    override fun onReset() {
        held = ByteArray(0)
        heldBytes = 0
        bytesPerFrame = 0
        started = false
        newTrack = true
    }
}
