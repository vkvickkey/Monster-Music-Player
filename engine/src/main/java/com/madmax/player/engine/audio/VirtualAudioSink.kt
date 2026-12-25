package com.madmax.player.engine.audio

import android.media.AudioDeviceInfo
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.audio.AudioSink
import com.madmax.player.engine.dsd.DopDetector
import com.madmax.player.preferences.AudioPreferences
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The [AudioSink] seen by a single ExoPlayer instance.
 *
 * It never touches hardware. Every decoded PCM buffer is converted to interleaved float and parked
 * in a queue together with its own sample rate and channel count, so a track with a different
 * format (mp3 -> flac, 44.1 kHz -> 96 kHz, MediaCodec 16-bit -> FFmpeg float...) can follow another
 * one without any reconfiguration. The [SharedAudioMixer] drains that queue on its own thread,
 * converts it to the hardware format and is the only owner of the real sink.
 *
 * Everything that is shared between the ExoPlayer playback thread and the mixer thread is guarded
 * by [lock].
 */
@UnstableApi
class VirtualAudioSink(
        private val mixer: SharedAudioMixer
) : AudioSink {

    /** One decoded buffer, already converted to interleaved float. */
    private class Chunk(
            val data: FloatArray,
            val frames: Int,
            val sampleRate: Int,
            val channels: Int,
            /** True when the samples are DoP (see [DopDetector]): they must reach the DAC unchanged. */
            val dop: Boolean = false,
            /** Silence inserted between tracks ([AudioPreferences.getTrackGapMs]); the track position does not move through it. */
            val gap: Boolean = false,
            /** Bits per sample the decoder delivered: 16, 24 or 32 (also float); 0 for gaps. */
            val bits: Int = 0
    ) {
        var offsetFrames = 0

        /** ReplayGain of the track these samples belong to, fixed when they arrived. */
        var gain = TrackGain.UNITY

        /** [TrackGainCursor.track] when these samples arrived. */
        var track = 0
    }

    /** Reusable holder the mixer reads into so no allocation happens per read. */
    class SourceBlock {
        var data = FloatArray(0)
        var frames = 0
        var sampleRate = 0
        var channels = 0
        var generation = 0

        /** True when the block is DoP and must reach the DAC bit for bit. */
        var dop = false

        /** Bits per sample the decoder delivered (16, 24, 32; 0 = unknown, e.g. a gap). */
        var bits = 0

        /** ReplayGain of the track this block belongs to. */
        var gain = TrackGain.UNITY

        /** Changes when the block starts a new track or follows a flush. */
        var track = 0
    }

    private val lock = Any()
    private val queue = ArrayDeque<Chunk>()
    private var queuedUs = 0.0

    private var listener: AudioSink.Listener? = null

    // Format of the buffers coming from the renderer right now.
    private var cfgSampleRate = 0
    private var cfgChannels = 0
    private var cfgEncoding = C.ENCODING_INVALID

    // Bytes per sample when the renderer delivers big-endian PCM that must be swapped, otherwise 0.
    private var swapBytesBytesPerSample = 0

    // Position bookkeeping, identical in spirit to DefaultAudioSink.
    private var started = false
    private var startMediaTimeUs = 0L
    private var startNeedsSync = false
    private var submittedUs = 0.0
    private var consumedUs = 0.0

    @Volatile
    var isPlaying = false
        private set

    @Volatile
    var endOfStream = false
        private set

    /** Set by the mixer once this sink was faded out. Audio is dropped until the next [flush]. */
    @Volatile
    var isMuted = false
        private set

    private var processors = emptyArray<AudioProcessor>()
    private var activeProcessors = emptyArray<AudioProcessor>()

    fun setAudioProcessors(processors: Array<AudioProcessor>) {
        this.processors = processors
    }

    /** Incremented on every flush so the mixer can discard anything it converted before it. */
    @Volatile
    var flushGeneration = 0
        private set

    @Volatile
    var softwareVolume = 1.0f
        private set

    /**
     * Which track's ReplayGain each decoded buffer carries. The gain travels with the samples to
     * the mixer, so a gapless track gets its own gain from its first sample, and the outgoing
     * track of a crossfade keeps its own. Kept apart from [softwareVolume] so audio-focus ducking
     * via [setVolume] never overwrites it.
     */
    private val gainCursor = TrackGainCursor()

    /**
     * Sets the gains of the track that is playing and of the next one (null while one is still
     * being looked up: its first buffer then waits up to [MAX_GAIN_WAIT_MS]). Main thread.
     */
    fun setTrackGains(current: TrackGain?, next: TrackGain?) {
        gainCursor.gains = TrackGains(current, next)
    }

    /** The player moved on to the next track by itself (gapless or repeat). Main thread. */
    fun onPlayingTrackAdvanced() {
        synchronized(lock) { gainCursor.onPlayingAdvanced() }
    }

    val isActive: Boolean
        get() = isPlaying && !isMuted

    // ---------------------------------------------------------------------------------------------
    // Mixer side
    // ---------------------------------------------------------------------------------------------

    fun hasQueuedData(): Boolean = synchronized(lock) { queue.isNotEmpty() }

    /** True once the renderer signalled the end of the stream and everything was consumed. */
    fun isDrained(): Boolean = synchronized(lock) { endOfStream && queue.isEmpty() }

    /** Returns `(sampleRate shl 8) or channels` of the next chunk or -1 when nothing is queued. */
    fun peekFormat(): Long = synchronized(lock) {
        val chunk = queue.firstOrNull() ?: return -1L
        (chunk.sampleRate.toLong() shl 8) or chunk.channels.toLong()
    }

    /** Bits per sample of the next chunk (see [SourceBlock.bits]), or 0 when nothing is queued. */
    fun peekBits(): Int = synchronized(lock) { queue.firstOrNull()?.bits ?: 0 }

    /**
     * Copies up to [maxFrames] frames from the head chunk into [block]. A read never crosses a
     * chunk boundary, so [SourceBlock.sampleRate] and [SourceBlock.channels] always describe the
     * whole block.
     */
    fun read(block: SourceBlock, maxFrames: Int): Int = synchronized(lock) {
        block.generation = flushGeneration
        block.frames = 0
        block.dop = false
        if (!isActive) return 0
        val chunk = queue.firstOrNull() ?: return 0

        val frames = minOf(maxFrames, chunk.frames - chunk.offsetFrames)
        val samples = frames * chunk.channels
        if (block.data.size < samples) {
            block.data = FloatArray(samples)
        }
        System.arraycopy(chunk.data, chunk.offsetFrames * chunk.channels, block.data, 0, samples)
        block.frames = frames
        block.sampleRate = chunk.sampleRate
        block.channels = chunk.channels
        block.dop = chunk.dop
        block.bits = chunk.bits
        block.gain = chunk.gain
        block.track = chunk.track

        chunk.offsetFrames += frames
        if (chunk.offsetFrames >= chunk.frames) {
            queue.removeFirst()
        }

        val durationUs = frames * 1_000_000.0 / chunk.sampleRate
        if (!chunk.gap) consumedUs += durationUs
        queuedUs = (queuedUs - durationUs).coerceAtLeast(0.0)
        frames
    }

    /** Drops everything and ignores further audio until the next [flush]. */
    fun mute() {
        synchronized(lock) {
            isMuted = true
            queue.clear()
            queuedUs = 0.0
        }
    }

    // ---------------------------------------------------------------------------------------------
    // ExoPlayer side
    // ---------------------------------------------------------------------------------------------

    override fun setListener(listener: AudioSink.Listener) {
        this.listener = listener
    }

    override fun setPlayerId(playerId: PlayerId?) {}

    override fun setClock(clock: Clock) {}

    override fun supportsFormat(format: Format): Boolean {
        return getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED
    }

    /**
     * Only linear PCM is accepted (big-endian input, e.g. AIFF, is byte-swapped in
     * [handleBuffer]). Compressed formats must be refused, otherwise
     * ExoPlayer picks the passthrough decoder and feeds encoded bytes to this sink as if they
     * were PCM.
     */
    override fun getFormatSupport(format: Format): Int {
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW) return AudioSink.SINK_FORMAT_UNSUPPORTED
        if (format.channelCount !in 1..MAX_CHANNELS) return AudioSink.SINK_FORMAT_UNSUPPORTED
        return when (format.pcmEncoding) {
            C.ENCODING_PCM_16BIT -> AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
            // Decoders only produce float when we say so, which keeps 16-bit mode on 16-bit.
            // Float whenever the mixer writes float, so FFmpeg keeps 24-bit files at 24 bits.
            C.ENCODING_PCM_FLOAT ->
                if (mixer.wantsFloat) AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
                else AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
            C.ENCODING_PCM_8BIT,
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT,
            C.ENCODING_PCM_16BIT_BIG_ENDIAN,
            C.ENCODING_PCM_24BIT_BIG_ENDIAN,
            C.ENCODING_PCM_32BIT_BIG_ENDIAN -> AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
            else -> AudioSink.SINK_FORMAT_UNSUPPORTED
        }
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long = synchronized(lock) {
        if (!started) return AudioSink.CURRENT_POSITION_NOT_SET
        startMediaTimeUs + consumedUs.toLong()
    }

    override fun getAudioTrackBufferSizeUs(): Long = MAX_QUEUED_US

    @Suppress("OVERRIDE_DEPRECATION")
    override fun configure(
            inputFormat: Format,
            specifiedBufferSize: Int,
            outputChannels: IntArray?
    ) {
        if (getFormatSupport(inputFormat) == AudioSink.SINK_FORMAT_UNSUPPORTED
                || inputFormat.sampleRate <= 0) {
            throw AudioSink.ConfigurationException("Unsupported sink format", inputFormat)
        }
        // On the player's thread, before any of this track's audio reaches the mixer: build the
        // resampler's filter table now so the mixer thread doesn't stall on it. Outside the lock,
        // which the mixer also takes.
        mixer.prewarmResampler(inputFormat.sampleRate, inputFormat.channelCount)
        synchronized(lock) {
            val littleEndianEncoding = toLittleEndian(inputFormat.pcmEncoding)
            swapBytesBytesPerSample = if (littleEndianEncoding != inputFormat.pcmEncoding) {
                when (littleEndianEncoding) {
                    C.ENCODING_PCM_24BIT -> 3
                    C.ENCODING_PCM_32BIT -> 4
                    else -> 2
                }
            } else {
                0
            }

            var format = AudioProcessor.AudioFormat(
                    inputFormat.sampleRate,
                    inputFormat.channelCount,
                    littleEndianEncoding
            )

            val activeList = ArrayList<AudioProcessor>()

            for (p in processors) {
                try {
                    val nextFormat = p.configure(format)
                    if (p.isActive) {
                        activeList.add(p)
                        format = nextFormat
                    }
                } catch (e: AudioProcessor.UnhandledAudioFormatException) {
                    throw AudioSink.ConfigurationException(e, inputFormat)
                }
            }

            activeProcessors = activeList.toTypedArray()

            cfgSampleRate = format.sampleRate
            cfgChannels = format.channelCount
            cfgEncoding = format.encoding

            for (p in activeProcessors) p.flush()
        }
    }

    override fun play() {
        isPlaying = true
        mixer.onSinkPlay()
    }

    override fun pause() {
        isPlaying = false
        mixer.onSinkPause()
    }

    /** Set when the next buffer starts a new queue item and the user wants silence before it. */
    private var gapPending = false

    /**
     * Only remembers that the next buffer may not follow the previous one. Nothing is dropped.
     * Media3 calls this when the renderer moves on to the next queue item; a seek flushes first,
     * which clears [started], so a gap is only ever put between two tracks.
     */
    override fun handleDiscontinuity() {
        synchronized(lock) {
            startNeedsSync = true
            gapPending = started && submittedUs > 0 && AudioPreferences.getTrackGapMs() > 0 &&
                    !AudioPreferences.isCrossfadeEnabled()
        }
    }

    /** Must be called with [lock] held. Queues [AudioPreferences.getTrackGapMs] of silence. */
    private fun queueGap(gain: TrackGain, track: Int) {
        gapPending = false
        val rate = cfgSampleRate
        val channels = cfgChannels
        if (rate <= 0 || channels <= 0) return
        val frames = (rate.toLong() * AudioPreferences.getTrackGapMs() / 1000).toInt()
        if (frames <= 0) return
        queue.addLast(Chunk(FloatArray(frames * channels), frames, rate, channels, gap = true).also {
            // Silence before the next track: give it that track's gain so no ramp starts in it.
            it.gain = gain
            it.track = track
        })
        queuedUs += frames * 1_000_000.0 / rate
    }

    override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int
    ): Boolean {
        if (!buffer.hasRemaining()) return true

        if (isMuted) {
            buffer.position(buffer.limit())
            return true
        }

        var discontinuityReported = false
        synchronized(lock) {
            if (cfgEncoding == C.ENCODING_INVALID) {
                throw IllegalStateException("handleBuffer called before configure")
            }
            // Back pressure on duration, not on chunk count, so it is independent of the
            // buffer size the decoder happens to use.
            if (queuedUs >= MAX_QUEUED_US) return false

            // A track's first sample waits (briefly) until its ReplayGain is known, so it never
            // starts at the wrong level and then jumps.
            val gain = gainCursor.gainForNewBuffer(SystemClock.uptimeMillis(), MAX_GAIN_WAIT_MS)
                ?: return false

            var currentBuffer = if (swapBytesBytesPerSample > 0) swapToLittleEndian(buffer) else buffer
            for (p in activeProcessors) {
                p.queueInput(currentBuffer)
                currentBuffer = p.output
            }

            val chunk = convert(currentBuffer)
            if (!started) {
                started = true
                startMediaTimeUs = presentationTimeUs
                startNeedsSync = false
            } else {
                val expectedUs = startMediaTimeUs + submittedUs.toLong()
                if (!startNeedsSync && Math.abs(expectedUs - presentationTimeUs) > MAX_DRIFT_US) {
                    startNeedsSync = true
                }
                if (startNeedsSync) {
                    startMediaTimeUs += presentationTimeUs - expectedUs
                    startNeedsSync = false
                    discontinuityReported = true
                }
            }

            if (chunk != null) {
                chunk.gain = gain
                chunk.track = gainCursor.track
                gainCursor.onQueued()
                if (gapPending) queueGap(gain, chunk.track)
                val durationUs = chunk.frames * 1_000_000.0 / chunk.sampleRate
                submittedUs += durationUs
                queuedUs += durationUs
                queue.addLast(chunk)
            }
        }
        if (discontinuityReported) {
            listener?.onPositionDiscontinuity()
        }
        return true
    }

    private fun toLittleEndian(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT_BIG_ENDIAN -> C.ENCODING_PCM_16BIT
        C.ENCODING_PCM_24BIT_BIG_ENDIAN -> C.ENCODING_PCM_24BIT
        C.ENCODING_PCM_32BIT_BIG_ENDIAN -> C.ENCODING_PCM_32BIT
        else -> encoding
    }

    /** Must be called with [lock] held. Consumes the whole of [buffer] and returns a copy with reversed sample bytes. */
    private fun swapToLittleEndian(buffer: ByteBuffer): ByteBuffer {
        val size = swapBytesBytesPerSample
        val samples = buffer.remaining() / size
        val out = ByteBuffer.allocate(samples * size).order(ByteOrder.LITTLE_ENDIAN)
        var p = buffer.position()
        for (i in 0 until samples) {
            for (b in size - 1 downTo 0) {
                out.put(buffer.get(p + b))
            }
            p += size
        }
        buffer.position(buffer.limit())
        out.flip()
        return out
    }

    /** Must be called with [lock] held. Consumes the whole of [buffer]. */
    private fun convert(buffer: ByteBuffer): Chunk? {
        val encoding = cfgEncoding
        val channels = cfgChannels
        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_8BIT -> 1
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }
        val frames = buffer.remaining() / (bytesPerSample * channels)
        if (frames <= 0) {
            buffer.position(buffer.limit())
            return null
        }

        val src = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val start = src.position()
        val samples = frames * channels
        val out = FloatArray(samples)

        when (encoding) {
            C.ENCODING_PCM_16BIT -> for (i in 0 until samples) {
                out[i] = src.getShort(start + i * 2) * (1f / 32768f)
            }
            C.ENCODING_PCM_FLOAT -> for (i in 0 until samples) {
                out[i] = src.getFloat(start + i * 4)
            }
            C.ENCODING_PCM_24BIT -> for (i in 0 until samples) {
                val p = start + i * 3
                val v = (src.get(p + 2).toInt() shl 16) or
                        ((src.get(p + 1).toInt() and 0xFF) shl 8) or
                        (src.get(p).toInt() and 0xFF)
                out[i] = v * (1f / 8388608f)
            }
            C.ENCODING_PCM_32BIT -> for (i in 0 until samples) {
                out[i] = src.getInt(start + i * 4) * (1f / 2147483648f)
            }
            C.ENCODING_PCM_8BIT -> for (i in 0 until samples) {
                out[i] = ((src.get(start + i).toInt() and 0xFF) - 128) * (1f / 128f)
            }
        }

        buffer.position(buffer.limit())
        // Only 24-bit streams can carry DoP; a DSD file sent as DoP arrives as 24-bit PCM.
        val dop = encoding == C.ENCODING_PCM_24BIT && DopDetector.isDop(out, 0, frames, channels)
        val bits = when (encoding) {
            C.ENCODING_PCM_8BIT, C.ENCODING_PCM_16BIT -> 16
            C.ENCODING_PCM_24BIT -> 24
            else -> 32
        }
        return Chunk(out, frames, cfgSampleRate, channels, dop, bits = bits)
    }

    override fun playToEndOfStream() {
        endOfStream = true
        synchronized(lock) {
            for (p in activeProcessors) {
                p.queueEndOfStream()
            }
            while (true) {
                var hasOutput = false
                for (p in activeProcessors) {
                    val out = p.output
                    if (out.hasRemaining()) {
                        hasOutput = true
                        val chunk = convert(out)
                        if (chunk != null) {
                            val durationUs = chunk.frames * 1_000_000.0 / chunk.sampleRate
                            submittedUs += durationUs
                            queuedUs += durationUs
                            queue.addLast(chunk)
                        }
                    }
                }
                if (!hasOutput) break
            }
        }
    }

    override fun isEnded(): Boolean = isDrained() && activeProcessors.all { it.isEnded }

    override fun hasPendingData(): Boolean = hasQueuedData()

    private var playbackParams = PlaybackParameters.DEFAULT

    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        playbackParams = playbackParameters
        mixer.onPlaybackParameters(playbackParameters)
    }

    override fun getPlaybackParameters(): PlaybackParameters = playbackParams

    private var skipSilence = false

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        skipSilence = skipSilenceEnabled
        mixer.onSkipSilence(skipSilenceEnabled)
    }

    override fun getSkipSilenceEnabled(): Boolean = skipSilence

    private var attributes = AudioAttributes.DEFAULT

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        attributes = audioAttributes
        mixer.onAudioAttributes(audioAttributes)
    }

    override fun getAudioAttributes(): AudioAttributes = attributes

    // The hardware sink owns its own session, ExoPlayer's per-player ids do not apply to it.
    override fun setAudioSessionId(audioSessionId: Int) {}

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {}

    override fun enableTunnelingV21() {}

    override fun disableTunneling() {}

    override fun setVolume(volume: Float) {
        softwareVolume = volume
    }

    /**
     * Drops all queued audio of this player. The hardware is deliberately not touched from here;
     * the mixer notices the new [flushGeneration] and decides on its own thread whether the
     * hardware may be flushed (it must not while the other player is still audible).
     */
    override fun flush() {
        synchronized(lock) {
            queue.clear()
            queuedUs = 0.0
            started = false
            startNeedsSync = false
            submittedUs = 0.0
            consumedUs = 0.0
            gapPending = false
            endOfStream = false
            isMuted = false
            gainCursor.onFlush()
            flushGeneration++
            for (p in activeProcessors) p.flush()
        }
        mixer.wake()
    }

    override fun reset() {
        flush()
        synchronized(lock) {
            cfgSampleRate = 0
            cfgChannels = 0
            cfgEncoding = C.ENCODING_INVALID
            for (p in processors) p.reset()
            activeProcessors = emptyArray()
        }
    }

    override fun release() {
        flush()
    }

    override fun setPreferredDevice(audioDeviceInfo: AudioDeviceInfo?) {}

    /**
     * Both Media3 audio renderers call this when they move on to the next stream (and once for
     * the first one, before any audio), right before that stream's first buffer.
     */
    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        synchronized(lock) { gainCursor.onStreamChange() }
    }

    companion object {
        /** Maximum amount of decoded audio parked in the queue. */
        private const val MAX_QUEUED_US = 1_000_000L

        /** Longest a track's first buffer waits for its ReplayGain lookup before playing at unity. */
        const val MAX_GAIN_WAIT_MS = 300L
        private const val MAX_DRIFT_US = 200_000L
        private const val MAX_CHANNELS = 8
    }
}
