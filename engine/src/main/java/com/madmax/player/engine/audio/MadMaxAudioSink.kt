package com.madmax.player.engine.audio

import com.madmax.player.core.audioinfo.SinkStats
import android.annotation.SuppressLint
import com.madmax.player.core.output.OutputBuffer
import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.google.common.primitives.ImmutableIntArray
import com.madmax.player.engine.dsd.DopDetector
import com.madmax.player.engine.managers.PlaybackVolumeManager
import com.madmax.player.engine.dsd.DopRoute
import com.madmax.player.engine.dsd.DopRoutePolicy
import com.madmax.player.engine.dsd.DsdRemaster
import com.madmax.player.engine.output.OutputBackendSupport
import com.madmax.player.engine.output.OutputDitherSetting
import com.madmax.player.engine.processors.AAudioOutputProcessor
import com.madmax.player.engine.processors.DspProcessor
import com.madmax.player.engine.processors.NativeDspAudioProcessor
import com.madmax.player.engine.processors.KaraokeProcessor
import com.madmax.player.engine.processors.NightModeProcessor
import com.madmax.player.engine.processors.OboeOutputProcessor
import com.madmax.player.engine.processors.VisualizerProcessor
import com.madmax.player.engine.usb.UsbDacDriver
import com.madmax.player.engine.usb.UsbDacManager
import com.madmax.player.engine.utils.PcmUtils
import com.madmax.player.preferences.AudioPreferences
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.atomic.AtomicBoolean

/**
 * An [AudioSink] that acts as an exclusive audio router, directing all PCM output
 * to exactly one output path at a time: USB DAC, AAudio, Oboe, or the standard
 * [DefaultAudioSink] / AudioTrack fallback.
 *
 * Unlike the previous splitter-based design, this sink never runs two output paths
 * simultaneously. Whichever path [configure] selects becomes the sole active route
 * until the next [configure] call changes it. The [DefaultAudioSink] is only
 * touched when it is the selected route — it is otherwise idle, so there is no
 * muting bookkeeping and no risk of the AudioTrack silently consuming audio behind
 * the native stream.
 *
 * **Routing priority (exclusive):**
 *   1. USB DAC direct (when [UsbDacManager.isActive] — bypasses Android mixer)
 *   2. AAudio direct-to-HAL (when [AudioPreferences.SINK_AAUDIO])
 *   3. Oboe (when [AudioPreferences.SINK_OBOE], or [AudioPreferences.SINK_OPENSL] forced onto OpenSL ES)
 *   4. [DefaultAudioSink] / AudioTrack (fallback)
 *
 * **DSP model:** For native routes (AAudio, Oboe, USB) the DSP is applied directly
 * inside [handleBuffer] before writing to the hardware stream, giving the same
 * full-quality signal regardless of which path is active. For the [DefaultAudioSink]
 * path the DSP runs through its AudioProcessor chain as normal.
 *
 * **Position source of truth:** Each route reports its own [getCurrentPositionUs]
 * using the hardware clock directly (AAudio/Oboe timestamps, USB ring-buffer depth)
 * rather than delegating to [DefaultAudioSink]. This is the key correctness fix that
 * allows dropping [DefaultAudioSink] as a clock when native outputs are active.
 *
 * @param defaultSinkProvider Factory that creates the [DefaultAudioSink] on demand.
 *                             It is called lazily the first time [DefaultSinkWrapper]
 *                             needs the sink — so if a native route is always used,
 *                             the [DefaultAudioSink] and its AudioTrack are never
 *                             created at all.
 * @param context             Application context used to query [AudioManager].
 * @param nativeDsp           Shared [NativeDspAudioProcessor] for direct-path processing.
 * @param compressor          Shared compressor ([NightModeProcessor]) for direct-path processing.
 * @param visualizer          Shared [VisualizerProcessor] for the spectrum display.
 *
 * @author Hamza417
 */
@OptIn(UnstableApi::class)
class MadMaxAudioSink(
        private val defaultSinkProvider: () -> DefaultAudioSink,
        private val context: Context,
        private val nativeDsp: NativeDspAudioProcessor,
        private val visualizer: VisualizerProcessor,
        /** The Night Mode compressor, run in this sink's chain on every route. */
        private val compressor: NightModeProcessor? = null,
        /** Vocal remover, run in this sink's chain on every route. */
        private val karaoke: KaraokeProcessor? = null
) : AudioSink {

    // -----------------------------------------------------------------------------------------
    // Internal route interface
    // -----------------------------------------------------------------------------------------

    /**
     * The minimal contract that every output route must fulfill so [MadMaxAudioSink]
     * can delegate to it without knowing which hardware is behind it.
     *
     * All implementations are private inner classes so they can freely access the
     * outer class's scratch buffers, format state, and audio processors.
     */
    private interface InternalSink {
        /** True when the underlying hardware stream was opened successfully. */
        val isReady: Boolean

        /** Sets up the route for the given format. May be a no-op for native routes. */
        fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?)

        /**
         * Processes and writes one buffer of audio. Returns true when the buffer
         * was fully consumed; false when the caller should retry with the same buffer.
         */
        fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean

        /** Returns the estimated playback position in microseconds. */
        fun getCurrentPositionUs(sourceEnded: Boolean): Long

        // Tells ExoPlayer if the hardware buffer contains audio that hasn't played out yet.
        fun hasPendingData(): Boolean

        /** Starts or resumes the output stream. */
        fun play()

        /** Pauses the output stream without closing it. */
        fun pause()

        /**
         * Discards queued audio and leaves the stream ready for [play] to restart
         * it from a fresh position.
         */
        fun flush()

        /** Stops the stream and frees all hardware resources. */
        fun release()

        /** Applies the given volume level (0.0–1.0) to the output. */
        fun setVolume(volume: Float)

        /**
         * Silences the hardware stream immediately, bypassing whatever backlog of already
         * decoded buffers ExoPlayer's internal thread may still be working through.
         *
         * Why this exists: [pause] normally runs on ExoPlayer's internal playback thread as
         * part of the same serialized queue as [InternalSink.handleBuffer]. If the decoder
         * has queued up several seconds of audio ahead of real time, that queue has to drain
         * before the real [pause] call gets its turn — which is what used to make pause()
         * take seconds to take effect. [MadMaxAudioSink] calls this method the instant the
         * app is told to pause (see [MadMaxAudioSink.requestImmediatePause]), straight from
         * the app's main thread, so the hardware goes silent right away. The proper [pause]
         * call still runs afterward on the playback thread and does the rest of the
         * bookkeeping (clock, running flags) — this method only needs to stop the sound.
         *
         * Must be safe to call concurrently with an in-flight [handleBuffer] write, since it
         * is invoked from a different thread on purpose. AAudio and Oboe both document their
         * pause/stop requests as safe to call from any thread while a write is in progress.
         */
        fun muteImmediately()
    }

    // -----------------------------------------------------------------------------------------
    // Route implementations
    // -----------------------------------------------------------------------------------------

    /**
     * The AudioTrack route. It used to leave the DSP to Media3's processor chain, but Media3 skips
     * that chain whenever it outputs float, so with Hi-Res on the EQ, effects, DVC and speed did
     * nothing, and with Hi-Res off everything was cut to 16-bit first. Now the AudioTrack gets
     * float, and this sink runs the same chain as every other route ([runChain]) before it.
     *
     * The one exception is a bit-perfect integer stream, which is passed on untouched.
     */
    private inner class DefaultSinkWrapper : InternalSink {
        override val isReady = true

        private val block = ProcessedBlock()
        private var out: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())

        /** Float view of [out], made once per (re)allocation instead of once per block. */
        private var outFloats: FloatBuffer = out.asFloatBuffer()
        private var outPtsUs = 0L
        private var passthrough = false
        private var channels = 2
        private var rate = 48_000

        /**
         * Output-time stamps. At a speed other than 1 the mixer's media-time stamps advance
         * faster or slower than the samples written, which AudioTrack's sink would take for gaps.
         */
        private var basePtsUs = Long.MIN_VALUE
        private var outFrames = 0L

        override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {
            passthrough = inputFormat.pcmEncoding != C.ENCODING_PCM_FLOAT && nativeDsp.isBypassedForBitPerfect
            channels = inputFormat.channelCount.coerceAtLeast(1)
            rate = inputFormat.sampleRate.coerceAtLeast(1)
            resetStream()
            // Allocate the output buffer here, not on the first blocks of playback: room for a
            // block of CHAIN_INITIAL_SAMPLES slowed to the lowest speed. Bigger blocks still grow it.
            if (!passthrough) ensureOut(CHAIN_INITIAL_SAMPLES * SLOWEST_SPEED_FACTOR * 4)
            val format = if (passthrough) inputFormat
                    else inputFormat.buildUpon().setPcmEncoding(C.ENCODING_PCM_FLOAT).build()
            val configBuilder = AudioSink.AudioSinkConfig.Builder(format)
                .setPreferredBufferSizeOverride(specifiedBufferSize)
            if (outputChannels != null) {
                configBuilder.setOutputChannelMapping(ImmutableIntArray.copyOf(outputChannels))
            }
            defaultSink.configure(configBuilder.build())
        }

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            if (passthrough) {
                // Untouched integer stream: no gain stage runs, but fades must still finish.
                PlaybackVolumeManager.processor.passThrough(rate)
                return defaultSink.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            }

            if (!block.isFor(presentationTimeUs)) {
                val n = toChainInput(buffer)
                if (n > 0) runChain(n, channels, rate, block, presentationTimeUs, isDop = false)
                if (block.isEmpty) {
                    // Nothing to play yet (speed still filling up).
                    buffer.position(buffer.limit())
                    return true
                }
                val bytes = block.remaining * 4
                ensureOut(bytes)
                out.clear()
                outFloats.clear()
                outFloats.put(block.data, block.start, block.remaining)
                out.limit(bytes)
                if (basePtsUs == Long.MIN_VALUE) basePtsUs = presentationTimeUs
                outPtsUs = basePtsUs + outFrames * 1_000_000L / rate
                outFrames += block.remaining / channels
            }
            // AudioTrack's sink keeps a partly written buffer and wants the same one again.
            val done = defaultSink.handleBuffer(out, outPtsUs, encodedAccessUnitCount)
            if (done) {
                block.clear()
                buffer.position(buffer.limit())
            }
            return done
        }

        private fun resetStream() {
            block.clear()
            basePtsUs = Long.MIN_VALUE
            outFrames = 0L
        }

        private fun ensureOut(bytes: Int) {
            if (out.capacity() >= bytes) return
            out = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder())
            outFloats = out.asFloatBuffer()
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long = defaultSink.getCurrentPositionUs(sourceEnded)
        override fun hasPendingData(): Boolean = defaultSink.hasPendingData()
        override fun play() = defaultSink.play()
        override fun pause() = defaultSink.pause()
        override fun flush() {
            resetStream()
            defaultSink.flush()
        }
        override fun release() = defaultSink.release()
        override fun setVolume(volume: Float) = defaultSink.setVolume(volume)
        override fun muteImmediately() {
            // DefaultAudioSink already pauses its own AudioTrack synchronously from
            // ExoPlayer's normal pause() call, so there is no separate backlog to bypass here.
        }
    }

    /**
     * Routes audio to the native AAudio stream. The DSP and visualizer are applied
     * inline inside [handleBuffer] so the hardware always receives the fully-processed
     * signal, even though [DefaultAudioSink]'s processor chain is not involved.
     */
    private inner class AaudioNativeSink(
            val stream: AAudioOutputProcessor,
            private val channelCount: Int
    ) : InternalSink {
        override val isReady get() = stream.isReady

        private var isFirstBuffer = true
        private var basePresentationTimeUs = 0L
        private var startSystemTimeUs = 0L
        private var accumulatedPlayedUs = 0L
        private var isClockRunning = false

        /**
         * Set by [muteImmediately] the instant pause is requested from the app's main
         * thread, before the real [pause] call (queued behind any backlog of already
         * decoded buffers) has had a chance to run on the playback thread.
         *
         * Without this flag, [handleBuffer] would see `stream.isRunning == false` (because
         * [muteImmediately] already paused the native stream) while [isPaused] is still
         * `false` (because the real [pause] hasn't run yet), and its auto-start check below
         * would immediately call [stream].start() again for every buffer still in the
         * backlog — undoing the mute and letting audio keep playing until the backlog
         * finally drains. Checking this flag alongside [isPaused] keeps the stream paused
         * and stops accepting further buffers until [play] explicitly resumes it.
         */
        @Volatile
        private var immediateMuteRequested = false

        /** This route's processed block, kept until the stream has taken all of it. */
        private val block = ProcessedBlock()

        override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {}

        override fun hasPendingData(): Boolean {
            // If we have started writing data, there is audio pending in the hardware queue
            return !isFirstBuffer
        }

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            // Only auto-start the stream if ExoPlayer is actively playing and no
            // immediate mute is pending. See [immediateMuteRequested] for why the
            // pending-mute check is necessary.
            if (!isPaused && !immediateMuteRequested && !stream.isRunning) {
                stream.start()
                startClock()
            }

            // If paused (or an immediate mute is pending the real pause() call), only
            // accept the very first buffer to establish the base presentation time.
            // Reject everything else so ExoPlayer stops decoding and feeding the void.
            if ((isPaused || immediateMuteRequested) && !isFirstBuffer) {
                return false
            }

            if (isFirstBuffer) {
                basePresentationTimeUs = presentationTimeUs
                isFirstBuffer = false

                // Only start the clock if we are actually playing.
                // If paused, play() will call startClock() later.
                if (!isPaused) {
                    startClock()
                }

                // For UsbNativeSink, adjust the latency calculation line accordingly as per your original code
                val latencyMs = stream.getLatencyMs().coerceAtLeast(10)
                audioSinkListener?.onPositionAdvancing(System.currentTimeMillis() + latencyMs)
            }

            // The chain runs once per block. When the output takes only part of it (its buffer
            // is full), the rest is kept and written on the mixer's retry, never processed again.
            if (!block.isFor(presentationTimeUs)) {
                val n = toChainInput(buffer)
                if (n > 0) runChain(n, channelCount, currentSampleRate, block, presentationTimeUs, isDop = false)
            }
            // The native write blocks for a short window (tens of milliseconds) waiting for
            // hardware buffer room, which keeps playback gap-free without a writer thread. It
            // returns fewer samples than asked only when that window expires with the hardware
            // still full; the mixer then offers the same block again.
            //
            // pause() itself does not wait on this: see [muteImmediately], called straight from
            // the app thread the instant pause is requested.
            if (!block.isEmpty) {
                block.compact()
                // MadMax dithers once, here, if the stream turned out to be 16- or 24-bit integer.
                stream.setDither(OutputDitherSetting.typeFor(dop = false, bitPerfect = nativeDsp.isBypassedForBitPerfect))
                block.consume(stream.write(block.data, block.remaining))
                if (!block.isEmpty) return false
            }
            buffer.position(buffer.limit())
            return true
        }

        private fun startClock() {
            if (!isClockRunning) {
                startSystemTimeUs = System.nanoTime() / 1000L
                isClockRunning = true
            }
        }

        private fun pauseClock() {
            if (isClockRunning) {
                val nowUs = System.nanoTime() / 1000L
                accumulatedPlayedUs += (nowUs - startSystemTimeUs)
                isClockRunning = false
            }
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            if (isFirstBuffer) return Long.MIN_VALUE

            val currentElapsedUs = if (isClockRunning) {
                (System.nanoTime() / 1000L) - startSystemTimeUs
            } else 0L

            val totalPlayedUs = accumulatedPlayedUs + currentElapsedUs
            val latencyUs = stream.getLatencyMs().coerceAtLeast(0) * 1000L
            val actualElapsedUs = (totalPlayedUs - latencyUs).coerceAtLeast(0L)

            return basePresentationTimeUs + actualElapsedUs
        }

        override fun play() {
            immediateMuteRequested = false
            if (!stream.isRunning) stream.start()
            startClock()
        }

        override fun pause() {
            stream.pause()
            pauseClock()
        }

        override fun flush() {
            stream.stop()
            block.clear()
            isFirstBuffer = true
            accumulatedPlayedUs = 0L
            isClockRunning = false
            immediateMuteRequested = false
            if (!isPaused) {
                stream.start()
                startClock()
            }
        }

        override fun release() {
            stream.release()
            isAAudioStreamActive = false
            Log.i(TAG, "AAudio native sink released")
        }

        override fun setVolume(volume: Float) {
            // Native streams run at unity gain; volume is applied upstream by the DSP chain.
        }

        override fun muteImmediately() {
            // Thread-safe per AAudio's own docs — safe to call while a write on another
            // thread is in flight. Only silences the hardware; the proper pause() call
            // (running later, possibly delayed, on the playback thread) does the rest of
            // the state bookkeeping. The flag stops handleBuffer's auto-restart check
            // (and further backlog buffers) from undoing this before that happens.
            immediateMuteRequested = true
            stream.pause()
        }
    }

    /**
     * Routes audio to the native Oboe stream. Structurally identical to [AaudioNativeSink] —
     * Oboe just provides a different backend that picks AAudio or OpenSL ES at runtime.
     */
    private inner class OboeNativeSink(
            val stream: OboeOutputProcessor,
            private val channelCount: Int
    ) : InternalSink {
        override val isReady get() = stream.isReady

        private var isFirstBuffer = true
        private var basePresentationTimeUs = 0L
        private var startSystemTimeUs = 0L
        private var accumulatedPlayedUs = 0L
        private var isClockRunning = false

        /** See [AaudioNativeSink.immediateMuteRequested] — identical reasoning applies here. */
        @Volatile
        private var immediateMuteRequested = false

        /** This route's processed block, kept until the stream has taken all of it. */
        private val block = ProcessedBlock()

        override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {}

        override fun hasPendingData(): Boolean = !isFirstBuffer

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            // Respect the paused state to prevent micro-stutters. Also respect a pending
            // immediate mute — see [immediateMuteRequested] for why this check is necessary.
            if (!isPaused && !immediateMuteRequested && !stream.isRunning) {
                stream.start()
                startClock()
            }

            // If paused (or an immediate mute is pending the real pause() call), only
            // accept the very first buffer to establish the base presentation time.
            // Reject everything else so ExoPlayer stops decoding and feeding the void.
            if ((isPaused || immediateMuteRequested) && !isFirstBuffer) {
                return false
            }

            if (isFirstBuffer) {
                basePresentationTimeUs = presentationTimeUs
                isFirstBuffer = false

                // Only start the clock if we are actually playing.
                // If paused, play() will call startClock() later.
                if (!isPaused) {
                    startClock()
                }

                // For UsbNativeSink, adjust the latency calculation line accordingly as per your original code
                val latencyMs = stream.getLatencyMs().coerceAtLeast(10)
                audioSinkListener?.onPositionAdvancing(System.currentTimeMillis() + latencyMs)
            }

            // The chain runs once per block. When the output takes only part of it (its buffer
            // is full), the rest is kept and written on the mixer's retry, never processed again.
            if (!block.isFor(presentationTimeUs)) {
                val n = toChainInput(buffer)
                if (n > 0) runChain(n, channelCount, currentSampleRate, block, presentationTimeUs, isDop = false)
            }
            // The native write blocks for a short window (tens of milliseconds) waiting for
            // hardware buffer room, which keeps playback gap-free without a writer thread. It
            // returns fewer samples than asked only when that window expires with the hardware
            // still full; the mixer then offers the same block again.
            //
            // pause() itself does not wait on this: see [muteImmediately], called straight from
            // the app thread the instant pause is requested.
            if (!block.isEmpty) {
                block.compact()
                // MadMax dithers once, here, if the stream turned out to be 16- or 24-bit integer.
                stream.setDither(OutputDitherSetting.typeFor(dop = false, bitPerfect = nativeDsp.isBypassedForBitPerfect))
                block.consume(stream.write(block.data, block.remaining))
                if (!block.isEmpty) return false
            }
            buffer.position(buffer.limit())
            return true
        }

        private fun startClock() {
            if (!isClockRunning) {
                startSystemTimeUs = System.nanoTime() / 1000L
                isClockRunning = true
            }
        }

        private fun pauseClock() {
            if (isClockRunning) {
                val nowUs = System.nanoTime() / 1000L
                accumulatedPlayedUs += (nowUs - startSystemTimeUs)
                isClockRunning = false
            }
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            if (isFirstBuffer) return Long.MIN_VALUE

            val currentElapsedUs = if (isClockRunning) {
                (System.nanoTime() / 1000L) - startSystemTimeUs
            } else 0L

            val totalPlayedUs = accumulatedPlayedUs + currentElapsedUs
            val latencyUs = stream.getLatencyMs().coerceAtLeast(0) * 1000L
            val actualElapsedUs = (totalPlayedUs - latencyUs).coerceAtLeast(0L)

            return basePresentationTimeUs + actualElapsedUs
        }

        override fun play() {
            immediateMuteRequested = false
            if (!stream.isRunning) stream.start()
            startClock()
        }

        override fun pause() {
            stream.pause()
            pauseClock()
        }

        override fun flush() {
            stream.stop()
            block.clear()
            isFirstBuffer = true
            accumulatedPlayedUs = 0L
            isClockRunning = false
            immediateMuteRequested = false
            if (!isPaused) {
                stream.start()
                startClock()
            }
        }

        override fun release() {
            stream.release()
            isOboeStreamActive = false
            Log.i(TAG, "Oboe native sink released")
        }

        override fun setVolume(volume: Float) {
            // Unity gain — volume is handled upstream by the DSP chain.
        }

        override fun muteImmediately() {
            // Thread-safe per Oboe's own docs — safe to call while a write on another
            // thread is in flight. Only silences the hardware; the proper pause() call
            // (running later, possibly delayed, on the playback thread) does the rest of
            // the state bookkeeping. The flag stops handleBuffer's auto-restart check
            // (and further backlog buffers) from undoing this before that happens.
            immediateMuteRequested = true
            stream.pause()
        }
    }

    /**
     * Routes audio to the USB DAC via the isochronous ring buffer. DSP is applied
     * inline before each push so the DAC always hears the fully-processed signal.
     */
    private inner class UsbNativeSink(
            val driver: UsbDacDriver,
            private val sampleRate: Int,
            private val channelCount: Int
    ) : InternalSink {
        override val isReady = true

        /** Puts the DAC to idle after a long pause (Settings > USB DAC > Release DAC when paused). */
        private val idleHandler = Handler(Looper.getMainLooper())
        private val idleRunnable = Runnable { driver.releaseToIdle() }

        private fun scheduleIdle() {
            idleHandler.removeCallbacks(idleRunnable)
            val seconds = AudioPreferences.getUsbIdleReleaseSeconds()
            if (seconds > 0) idleHandler.postDelayed(idleRunnable, seconds * 1000L)
        }

        private var isFirstBuffer = true
        private var basePresentationTimeUs = 0L
        private var startSystemTimeUs = 0L
        private var accumulatedPlayedUs = 0L
        private var isClockRunning = false

        /** PCM → DSD (DoP) when DSD remastering applies; created on first use. */
        private var remaster: DsdRemaster? = null
        private var remastering = false

        /** The block being pushed carries DoP (no dither may touch it). */
        private var blockIsDop = false

        /** The DAC runs its native (raw) DSD alt-setting; the driver repacks the DoP pushed. */
        private var nativeDsdOn = false

        /** Whether the DAC offers native DSD for this channel count; null until asked. */
        private var dacHasNativeDsd: Boolean? = null

        /** Whether the last block long enough to judge was DoP already (a DoP track). */
        private var lastBlockWasDop = false

        /** Send warm-up silence before the next audio (the stream was just started). */
        private var needsWarmup = true

        /** This route's processed block, kept until the ring buffer has taken all of it. */
        private val block = ProcessedBlock()

        /** When the ring buffer last refused everything; 0 while it is taking audio. */
        private var stallSinceMs = 0L

        override fun configure(inputFormat: Format, specifiedBufferSize: Int, outputChannels: IntArray?) {}

        override fun hasPendingData(): Boolean = !isFirstBuffer

        override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
            // If paused, only accept the very first buffer to establish the base presentation time.
            // Reject everything else so ExoPlayer stops decoding and feeding the void.
            if (isPaused && !isFirstBuffer) {
                return false
            }

            if (isFirstBuffer) {
                basePresentationTimeUs = presentationTimeUs
                isFirstBuffer = false

                // Only start the clock if we are actually playing.
                // If paused, play() will call startClock() later.
                if (!isPaused) {
                    startClock()
                }

                val latencyMs = (measuredUsbLatencyUs(driver, 50_000L) / 1000L)
                    .coerceIn(10L, 1000L).toInt()
                audioSinkListener?.onPositionAdvancing(System.currentTimeMillis() + latencyMs)
            }

            // The chain and the USB-only steps run once per block (DSD remastering keeps state, so
            // running it twice over a retried block would corrupt the DoP stream).
            if (!block.isFor(presentationTimeUs)) {
                val n = toChainInput(buffer)
                if (n > 0) {
                    // DVC, fades and effects never touch DoP: any change turns DSD into noise.
                    val frames = n / channelCount
                    val isDop = frames >= DopDetector.MIN_FRAMES && DopDetector.isDop(chainInput, 0, frames, channelCount)
                    blockIsDop = isDop
                    runChain(n, channelCount, sampleRate, block, presentationTimeUs, isDop)
                    val m = block.remaining
                    // USB volume in software mode (the DAC stays at 0 dB); never on DoP, never
                    // bit-perfect (the output policy refuses bit-perfect in software mode).
                    val usbGain = driver.softwareVolumeGain
                    if (!isDop && !nativeDsp.isBypassedForBitPerfect && usbGain < 1f) {
                        val d = block.data
                        for (i in 0 until m) d[i] *= usbGain
                    }
                    remasterIfWanted(block.data, m)
                    syncNativeDsd(blockIsDop || remastering)
                    if (needsWarmup) {
                        needsWarmup = false
                        driver.pushWarmupSilence(sampleRate, channelCount)
                    }
                }
            }
            // Backpressure: the ring buffer takes what fits. Whatever did not fit stays here and
            // the mixer offers it again a few milliseconds later, so nothing is dropped when the
            // DAC's buffer is full (it used to be thrown away, heard as a skip).
            if (!block.isEmpty) {
                // Dither at the DAC's real depth, never on DoP (or remastered DSD) or bit-perfect.
                driver.setDither(OutputDitherSetting.typeFor(
                        dop = blockIsDop || remastering, bitPerfect = nativeDsp.isBypassedForBitPerfect))
                val pushed = driver.nativePushPcm(block.data, block.start, block.remaining)
                block.consume(pushed)
                if (!block.isEmpty) {
                    val now = android.os.SystemClock.uptimeMillis()
                    if (pushed > 0 || stallSinceMs == 0L) stallSinceMs = now
                    // The stream is not running (DAC unplugged or restarting): drop instead of
                    // stalling playback for good.
                    if (now - stallSinceMs < USB_STALL_DROP_MS) return false
                    Log.w(TAG, "USB stream took nothing for ${USB_STALL_DROP_MS} ms, dropping ${block.remaining} samples")
                    block.clear()
                }
            }
            stallSinceMs = 0L
            buffer.position(buffer.limit())
            return true
        }

        /**
         * Native DSD (Settings > DSD output > Native): while DoP goes to a DAC that offers a raw
         * DSD alt-setting, the DAC is switched to it at the DoP rate / 2 (one 32-bit word per two
         * DoP frames) and the driver repacks the DoP; when the audio stops being DoP it goes back
         * to the PCM alt-setting. Only at those changes, so normally once per DSD track.
         */
        private fun syncNativeDsd(dop: Boolean) {
            if (!dop && !nativeDsdOn) return
            val native = DopRoute.wantsNative()
            if (!native && !nativeDsdOn) {
                DopRoute.recordNative("")
                return
            }
            val has = dacHasNativeDsd ?: driver.hasNativeDsd(channelCount).also { dacHasNativeDsd = it }
            val mode = if (native) DopRoutePolicy.MODE_NATIVE else DopRoutePolicy.MODE_DOP
            val wordRate = if (dop) DopRoutePolicy.nativeWordRate(mode, has, sampleRate, channelCount) else 0
            if (native && dop && !has) DopRoute.recordNative("Native DSD: the DAC offers no raw DSD mode, sent as DoP")
            val want = wordRate > 0
            if (want == nativeDsdOn) return

            driver.stopStream()
            val ok = want && driver.negotiateFormat(wordRate, 32, channelCount, nativeDsd = true)
            if (!ok) {
                // Back to (or stay on) the PCM alt-setting, which carries DoP as before.
                driver.negotiateFormat(sampleRate, usbRequestBitDepth(), channelCount)
                if (want) {
                    dacHasNativeDsd = false
                    DopRoute.recordNative("Native DSD: the DAC refused its raw DSD mode, sent as DoP")
                }
            } else {
                DopRoute.recordNative("Native DSD: on, DSD${wordRate * 32 / (if (wordRate % 11_025 == 0) 44_100 else 48_000)} " +
                        "as $wordRate Hz × 32-bit raw words (big-endian)")
            }
            nativeDsdOn = ok
            if (!isPaused) driver.startStream()
            Log.i(TAG, "Native DSD ${if (ok) "on at $wordRate words/s" else "off"} ($sampleRate Hz DoP, $channelCount ch)")
        }

        /**
         * DSD remastering: the processed PCM in [samples] becomes DoP in place, last of all so EQ
         * and effects still apply. Blocks that are DoP already (a DSD file sent as DoP) pass
         * through untouched.
         */
        private fun remasterIfWanted(samples: FloatArray, sampleCount: Int) {
            val frames = sampleCount / channelCount
            val wanted = DopRoute.shouldRemaster(context, sampleRate, channelCount)
            if (wanted != remastering) {
                remastering = wanted
                remaster?.reset()
                Log.i(TAG, "DSD remastering ${if (wanted) "on" else "off"} at $sampleRate Hz / $channelCount ch")
            }
            if (!wanted || frames <= 0) return
            if (frames >= DopDetector.MIN_FRAMES) {
                lastBlockWasDop = DopDetector.isDop(samples, 0, frames, channelCount)
            }
            if (lastBlockWasDop) return
            val r = remaster ?: DsdRemaster(channelCount).also { remaster = it }
            r.process(samples, frames, samples)
        }

        private fun startClock() {
            if (!isClockRunning) {
                startSystemTimeUs = System.nanoTime() / 1000L
                isClockRunning = true
            }
        }

        private fun pauseClock() {
            if (isClockRunning) {
                val nowUs = System.nanoTime() / 1000L
                accumulatedPlayedUs += (nowUs - startSystemTimeUs)
                isClockRunning = false
            }
        }

        override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
            if (isFirstBuffer) return Long.MIN_VALUE

            val currentElapsedUs = if (isClockRunning) {
                (System.nanoTime() / 1000L) - startSystemTimeUs
            } else 0L

            val totalPlayedUs = accumulatedPlayedUs + currentElapsedUs
            val latencyUs = measuredUsbLatencyUs(driver, 50_000L)
            val actualElapsedUs = (totalPlayedUs - latencyUs).coerceAtLeast(0L)

            return basePresentationTimeUs + actualElapsedUs
        }

        override fun play() {
            idleHandler.removeCallbacks(idleRunnable)
            // Reprograms the format first when the DAC was released to idle.
            driver.startStream()
            needsWarmup = true
            startClock()
        }

        override fun pause() {
            driver.stopStream()
            pauseClock()
            scheduleIdle()
        }

        override fun flush() {
            // Keep the isochronous pipeline running — just drain the ring buffer.
            // A full stop/start cycle takes 20–500 ms and creates an audible gap
            // on every seek; flushing plays silence seamlessly until fresh audio arrives.
            driver.flushRingBuffer()
            remaster?.reset()
            block.clear()
            stallSinceMs = 0L
            isFirstBuffer = true
            accumulatedPlayedUs = 0L
            isClockRunning = false
        }

        override fun release() {
            idleHandler.removeCallbacks(idleRunnable)
            driver.stopStream()
            Log.i(TAG, "USB DAC native sink released")
        }

        override fun setVolume(volume: Float) {
            // USB volume is set via UAC control transfers at negotiation time.
        }

        override fun muteImmediately() {
            // The USB isochronous pipeline does not use a blocking native write on the
            // playback thread the way AAudio/Oboe do, so it is not affected by the same
            // backlog-drain delay. Stopping here just gives it the same fast response.
            driver.stopStream()
        }
    }

    // -----------------------------------------------------------------------------------------
    // Shared Mixer Direct Access
    // -----------------------------------------------------------------------------------------

    /**
     * Allows the SharedAudioMixer to push directly to the active hardware sink without going
     * through ExoPlayer's standard rendering loop.
     *
     * @param buffer The mixed PCM audio buffer
     * @param presentationTimeUs The presentation time
     * @return true if fully consumed, false if the mixer should retry
     */
    fun pushMixedBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int = 1): Boolean {
        if (!isReleased) {
            // Goes through handleBuffer so a pending Bluetooth reroute is applied first.
            return handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }
        return false
    }

    // -----------------------------------------------------------------------------------------
    // Routing state
    // -----------------------------------------------------------------------------------------

    /** The four possible output destinations. */
    private enum class SinkType { DEFAULT, AAUDIO, OBOE, USB }

    /**
     * Lazily created [DefaultAudioSink]. It is only instantiated when the DEFAULT
     * route is selected or when ExoPlayer calls a method only [DefaultAudioSink]
     * can handle (like [supportsFormat]).
     */
    private val defaultSinkDelegate = lazy { defaultSinkProvider().also { it.setListener(defaultSinkListener) } }

    /** AudioTrack underruns since that AudioTrack was made, for Audio Info. Counted on the mixer thread. */
    @Volatile
    private var defaultUnderruns = 0

    /**
     * Always set on the [DefaultAudioSink]: counts underruns (Android reports them only to the
     * sink's listener) and passes every callback on to [audioSinkListener], if one was set.
     */
    private val defaultSinkListener = object : AudioSink.Listener {
        override fun onPositionDiscontinuity() {
            audioSinkListener?.onPositionDiscontinuity()
        }

        override fun onPositionAdvancing(playoutStartSystemTimeMs: Long) {
            audioSinkListener?.onPositionAdvancing(playoutStartSystemTimeMs)
        }

        override fun onUnderrun(bufferSize: Int, bufferSizeMs: Long, elapsedSinceLastFeedMs: Long) {
            defaultUnderruns++
            audioSinkListener?.onUnderrun(bufferSize, bufferSizeMs, elapsedSinceLastFeedMs)
        }

        override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) {
            audioSinkListener?.onSkipSilenceEnabledChanged(skipSilenceEnabled)
        }

        override fun onOffloadBufferEmptying() {
            audioSinkListener?.onOffloadBufferEmptying()
        }

        override fun onOffloadBufferFull() {
            audioSinkListener?.onOffloadBufferFull()
        }

        override fun onAudioSinkError(audioSinkError: Exception) {
            audioSinkListener?.onAudioSinkError(audioSinkError)
        }

        override fun onAudioCapabilitiesChanged() {
            audioSinkListener?.onAudioCapabilitiesChanged()
        }

        override fun onAudioTrackInitialized(audioTrackConfig: AudioSink.AudioTrackConfig) {
            defaultUnderruns = 0
            // What the AudioTrack was really created with, for Audio Info's requested vs actual.
            audioTrackBits = when (audioTrackConfig.encoding) {
                C.ENCODING_PCM_FLOAT -> 0
                C.ENCODING_PCM_16BIT -> 16
                C.ENCODING_PCM_24BIT -> 24
                C.ENCODING_PCM_32BIT -> 32
                else -> -1
            }
            audioTrackRate = audioTrackConfig.sampleRate
            audioSinkListener?.onAudioTrackInitialized(audioTrackConfig)
        }

        override fun onAudioTrackReleased(audioTrackConfig: AudioSink.AudioTrackConfig) {
            audioSinkListener?.onAudioTrackReleased(audioTrackConfig)
        }

        override fun onSilenceSkipped() {
            audioSinkListener?.onSilenceSkipped()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            audioSinkListener?.onAudioSessionIdChanged(audioSessionId)
        }
    }
    private val defaultSink: DefaultAudioSink by defaultSinkDelegate

    /** The route that is currently producing audio. Starts at DEFAULT. */
    private var activeSink: InternalSink = DefaultSinkWrapper()

    /** Which type of route [activeSink] represents. */
    private var activeSinkType = SinkType.DEFAULT

    /**
     * The listener that ExoPlayer's audio renderer registered via [setListener].
     * Stored here so native sinks can forward position and state callbacks directly
     * instead of routing them through the idle [DefaultAudioSink], which would never
     * fire those callbacks when a native route is active.
     */
    private var audioSinkListener: AudioSink.Listener? = null

    // -----------------------------------------------------------------------------------------
    // Format state
    // -----------------------------------------------------------------------------------------

    /** PCM encoding of the most recently configured format. */
    private var currentEncoding: Int = C.ENCODING_PCM_16BIT

    /** Sample rate of the most recently configured format, in Hz. */
    private var currentSampleRate: Int = 0

    /** Channel count of the most recently configured format. */
    private var currentChannelCount: Int = 0

    // -----------------------------------------------------------------------------------------
    // Playback state
    // -----------------------------------------------------------------------------------------

    /**
     * Whether the player is currently paused. Initialized to true so a [flush] during
     * ExoPlayer's initial preparation does not accidentally start the hardware stream
     * before the user has pressed play.
     */
    private var isPaused: Boolean = true

    /**
     * Whether the stream that is currently open was created with Bluetooth-safe settings.
     * Compared before rerouting so we only tear down and recreate when the mode actually
     * changes — not on every device-change event.
     */
    private var currentStreamSafeBufferMode: Boolean = false

    /**
     * The block being processed, as float. Sized exactly to the block (the native DSP works on an
     * exact-length array without copying); the mixer's blocks have a fixed size, so this is only
     * reallocated when the format changes.
     */
    /** Mixer-thread scratch for [toChainInput]; grow-only, sized up front for a typical block. */
    private var chainInput: FloatArray = FloatArray(CHAIN_INITIAL_SAMPLES)

    /** Playback speed and pitch, applied in [runChain] for every route. */
    private val speedStage = SpeedStage()
    private var playbackParams = PlaybackParameters.DEFAULT

    /**
     * Set to true by [audioDeviceCallback] when a Bluetooth device is added or removed.
     * Checked at the top of [handleBuffer] so the reroute happens on the audio thread
     * that already owns all stream references — no extra locking needed.
     */
    private val rerouteNeeded = AtomicBoolean(false)

    /** Deferred USB DAC attach/detach swaps executed on the audio thread to avoid racing [activeSink]. */
    private val usbAttachPending = AtomicBoolean(false)
    private val usbDetachPending = AtomicBoolean(false)

    /** Posts Bluetooth reroute requests to the main thread to avoid duplicate scheduling. */
    private val mainHandler = Handler(Looper.getMainLooper())

    /**
     * Flipped to true at the very start of [release] so that any USB DAC detach
     * notification that races in during teardown can see we are already shutting down
     * and skip trying to release the underlying sink a second time from the wrong thread.
     */
    @Volatile
    private var isReleased = false

    /**
     * Set to true when [playToEndOfStream] is called, which signals that no more
     * audio data will be written to this sink for the current track.
     */
    private var nativeSourceEnded = false

    /**
     * Wall-clock time in milliseconds at which [playToEndOfStream] was called plus the
     * estimated latency of the active stream. [isEnded] returns true only after this
     * timestamp, giving the hardware buffer time to play out all remaining audio.
     */
    private var nativeEndDeadlineMs = 0L

    // -----------------------------------------------------------------------------------------
    // Device change & USB DAC callbacks
    // -----------------------------------------------------------------------------------------

    /**
     * Fires when a Bluetooth device is added or removed. We set a flag here and let
     * [handleBuffer] pick it up on the audio thread, which is the safe place to
     * touch stream references.
     */
    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            if (addedDevices.any { it.isBluetoothType() }) {
                Log.i(TAG, "Bluetooth output device added — scheduling stream reroute")
                rerouteNeeded.set(true)
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            if (removedDevices.any { it.isBluetoothType() }) {
                Log.i(TAG, "Bluetooth output device removed — scheduling stream reroute")
                rerouteNeeded.set(true)
            }
        }
    }

    /**
     * Reacts to USB DAC connect/disconnect events so the active route can be
     * swapped immediately without waiting for a new ExoPlayer [configure] call.
     */
    private val usbDacListener = object : UsbDacManager.Listener {
        override fun onUsbDacAttached(sampleRate: Int, channelCount: Int) {
            if (isReleased) return
            Log.i(TAG, "USB DAC attached — queuing switch to USB route on audio thread")
            usbDetachPending.set(false)
            usbAttachPending.set(true)
        }

        override fun onUsbDacDetached() {
            // Defer sink teardown/swap to the audio thread so handleBuffer()/play() can never
            // race against a release() fired from the USB listener callback thread.
            if (isReleased) return
            Log.i(TAG, "USB DAC detached — queuing revert to configured output sink on audio thread")
            usbAttachPending.set(false)
            usbDetachPending.set(true)
        }
    }

    private fun applyPendingRouteChanges() {
        when {
            usbDetachPending.compareAndSet(true, false) -> {
                if (isReleased) return
                Log.i(TAG, "Applying USB DAC detach on audio thread — reverting to configured output sink")
                activeSink.release()
                if (currentSampleRate > 0 && currentChannelCount > 0) {
                    val targetType = targetSinkType()
                    activeSink = createSink(targetType, currentSampleRate, currentChannelCount)
                    activeSinkType = sinkTypeOf(activeSink)
                    if (!isPaused) activeSink.play()
                } else {
                    activeSink = DefaultSinkWrapper()
                    activeSinkType = SinkType.DEFAULT
                    activeApiName = "AudioTrack"
                    isAAudioStreamActive = false
                    isOboeStreamActive = false
                }
            }
            usbAttachPending.compareAndSet(true, false) -> {
                if (isReleased || !UsbDacManager.isActive) return
                if (currentSampleRate > 0 && currentChannelCount > 0) {
                    val bitDepth = usbRequestBitDepth()
                    Log.i(TAG, "Applying USB DAC attach on audio thread — switching to USB route " +
                            "($currentSampleRate Hz / ${bitDepth}-bit / $currentChannelCount ch)")
                    activeSink.release()
                    val driver = UsbDacDriver.getInstance(context)
                    driver.negotiateFormat(currentSampleRate, bitDepth, currentChannelCount)
                    activeSink = UsbNativeSink(driver, currentSampleRate, currentChannelCount)
                    activeSinkType = SinkType.USB
                    activeApiName = "USB DAC (Direct)"
                    isAAudioStreamActive = false
                    isOboeStreamActive = false
                    if (!isPaused) driver.startStream()
                }
            }
            rerouteNeeded.compareAndSet(true, false) -> {
                rerouteStreamForDeviceChange()
            }
        }
    }

    init {
        UsbDacManager.addListener(usbDacListener)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManager?.registerAudioDeviceCallback(audioDeviceCallback, mainHandler)

        // Record ourselves as the reachable instance so requestImmediatePause() can find
        // us from anywhere in the app without needing a reference threaded all the way
        // through the service and MediaSession machinery.
        activeInstance = this
    }

    // -----------------------------------------------------------------------------------------
    // AudioSink implementation — routing core
    // -----------------------------------------------------------------------------------------

    /**
     * Selects the right output route for [inputFormat] and configures it. If the route
     * type or audio format has changed since the last call, the previous route is released
     * first and a fresh one is opened in its place.
     *
     * The DSP is always re-synchronized here so its filter coefficients match the new
     * format before the first [handleBuffer] call arrives.
     */
    @Throws(AudioSink.ConfigurationException::class)
    override fun configure(config: AudioSink.AudioSinkConfig) {
        val inputFormat = config.format
        val specifiedBufferSize = config.preferredBufferSizeOverride
        val outputChannels = config.outputChannelMapping?.toArray()
        val enc = inputFormat.pcmEncoding.takeIf { it != Format.NO_VALUE } ?: currentEncoding
        currentEncoding = enc

        val sr = inputFormat.sampleRate.takeIf { it > 0 } ?: return
        val ch = inputFormat.channelCount.takeIf { it > 0 } ?: return

        val prevSr = currentSampleRate
        val prevCh = currentChannelCount
        currentSampleRate = sr
        currentChannelCount = ch

        // Re-configure the DSP before any audio reaches handleBuffer so the
        // filter coefficients are correct from the very first frame.
        val audioFormat = AudioProcessor.AudioFormat(sr, ch, currentEncoding)
        nativeDsp.configure(audioFormat)
        nativeDsp.flush()
        // The visualizer is fed by [runChain] on every route; give it the real rate for its bands.
        try {
            visualizer.configure(AudioProcessor.AudioFormat(sr, ch, C.ENCODING_PCM_FLOAT))
        } catch (e: AudioProcessor.UnhandledAudioFormatException) {
            Log.w(TAG, "Visualizer kept its previous format", e)
        }

        usbAttachPending.set(false)
        usbDetachPending.set(false)
        val targetType = targetSinkType()
        val formatChanged = sr != prevSr || ch != prevCh
        val typeChanged = targetType != activeSinkType
        val streamBroken = !activeSink.isReady

        if (typeChanged || formatChanged || streamBroken) {
            activeSink.release()
            activeSink = createSink(targetType, sr, ch)
            activeSinkType = sinkTypeOf(activeSink)
        }

        activeSink.configure(inputFormat, specifiedBufferSize, outputChannels)
    }

    @Throws(AudioSink.InitializationException::class, AudioSink.WriteException::class)
    override fun handleBuffer(
            buffer: ByteBuffer,
            presentationTimeUs: Long,
            encodedAccessUnitCount: Int
    ): Boolean {
        refreshStatsIfDue()
        // Pick up any pending USB DAC attach/detach or Bluetooth reroute on the audio thread
        // before writing audio, so activeSink is never touched from another thread.
        applyPendingRouteChanges()
        return activeSink.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        return activeSink.getCurrentPositionUs(sourceEnded)
    }

    override fun play() {
        isPaused = false
        applyPendingRouteChanges()
        visualizer.setPlaybackPaused(false)
        activeSink.play()
    }

    override fun pause() {
        isPaused = true
        visualizer.setPlaybackPaused(true)
        activeSink.pause()
    }

    override fun flush() {
        speedStage.flush()
        nativeSourceEnded = false
        nativeEndDeadlineMs = 0L
        visualizer.clearPendingFrames()
        activeSink.flush()
    }

    /**
     * Called when all audio data for the current track has been submitted.
     * For native sinks (AAudio, Oboe, USB) the writes are synchronous, so the
     * hardware buffer already holds the last frames. We record a deadline that
     * is roughly the stream's current latency from now — [isEnded] returns true
     * once that window has elapsed, giving the hardware time to play the tail out.
     */
    @Throws(AudioSink.WriteException::class)
    override fun playToEndOfStream() {
        if (activeSinkType == SinkType.DEFAULT) {
            defaultSink.playToEndOfStream()
        } else {
            nativeSourceEnded = true
            // Give the hardware enough time to drain its buffer before signaling done.
            val latencyMs = when (activeSinkType) {
                SinkType.AAUDIO -> (activeSink as? AaudioNativeSink)
                    ?.stream?.getLatencyMs()?.coerceAtLeast(40) ?: 100
                SinkType.OBOE -> (activeSink as? OboeNativeSink)
                    ?.stream?.getLatencyMs()?.coerceAtLeast(40) ?: 100
                SinkType.USB -> (activeSink as? UsbNativeSink)
                    ?.let { (measuredUsbLatencyUs(it.driver, 200_000L) / 1000L)
                        .coerceAtLeast(40L).toInt() }
                    ?: 200
                else -> 200
            }
            nativeEndDeadlineMs = System.currentTimeMillis() + latencyMs
        }
    }

    /**
     * Returns true when the active sink has finished playing all submitted audio.
     * For native sinks (synchronous writes) this becomes true shortly after
     * [playToEndOfStream] is called, once the hardware latency window elapses.
     */
    override fun isEnded(): Boolean {
        if (activeSinkType == SinkType.DEFAULT) return defaultSink.isEnded
        return nativeSourceEnded && System.currentTimeMillis() >= nativeEndDeadlineMs
    }

    override fun setVolume(volume: Float) {
        activeSink.setVolume(volume)
    }

    override fun reset() {
        nativeSourceEnded = false
        nativeEndDeadlineMs = 0L
        activeSink.release()
        activeSink = DefaultSinkWrapper()
        activeSinkType = SinkType.DEFAULT
        activeApiName = "AudioTrack"
        isAAudioStreamActive = false
        isOboeStreamActive = false
        latestStats = null
    }

    override fun release() {
        isReleased = true
        latestStats = null
        UsbDacManager.removeListener(usbDacListener)
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
        activeSink.release()
        if (defaultSinkDelegate.isInitialized()) defaultSink.release()

        if (activeInstance === this) activeInstance = null
    }

    // -----------------------------------------------------------------------------------------
    // AudioSink implementation — ExoPlayer state methods delegated to DefaultAudioSink
    //
    // These are calls ExoPlayer makes for stream management, format queries, and renderer
    // setup. They all go to the DefaultAudioSink because it is the only implementation that
    // has the full AudioTrack machinery needed to answer them correctly.
    // -----------------------------------------------------------------------------------------

    override fun setListener(listener: AudioSink.Listener) {
        // Store the listener locally so native sinks (AAudio, Oboe, USB) can forward
        // position and state callbacks directly. We still delegate to DefaultAudioSink
        // so that the DEFAULT route works exactly as before.
        audioSinkListener = listener
        // The DefaultAudioSink keeps [defaultSinkListener], which forwards to [listener].
        defaultSink.setListener(defaultSinkListener)
    }

    override fun supportsFormat(format: Format): Boolean {
        return defaultSink.supportsFormat(format)
    }

    override fun getFormatSupport(format: Format): Int {
        return defaultSink.getFormatSupport(format)
    }

    override fun hasPendingData(): Boolean {
        // Delegate to the active route so ExoPlayer knows the hardware buffer isn't empty
        return activeSink.hasPendingData()
    }

    /**
     * Speed and pitch are applied by this sink's own chain ([SpeedStage]) on every route, so the
     * AudioTrack sink is left at normal speed (it would otherwise stretch a second time, and in
     * float mode it ignores speed anyway).
     */
    override fun setPlaybackParameters(playbackParameters: PlaybackParameters) {
        playbackParams = playbackParameters
        speedStage.setParameters(playbackParameters.speed, playbackParameters.pitch)
    }

    override fun getPlaybackParameters(): PlaybackParameters {
        return playbackParams
    }

    override fun setSkipSilenceEnabled(skipSilenceEnabled: Boolean) {
        defaultSink.setSkipSilenceEnabled(skipSilenceEnabled)
    }

    override fun getSkipSilenceEnabled(): Boolean {
        return defaultSink.skipSilenceEnabled
    }

    override fun handleDiscontinuity() {
        if (activeSinkType == SinkType.DEFAULT) {
            defaultSink.handleDiscontinuity()
        } else {
            // Notify ExoPlayer that the audio position has jumped (e.g. after a seek).
            // Without this the renderer may continue to report the old position and
            // the seekbar will not update until new audio data arrives.
            audioSinkListener?.onPositionDiscontinuity()
        }
    }

    override fun setAudioAttributes(audioAttributes: AudioAttributes) {
        defaultSink.setAudioAttributes(audioAttributes)
    }

    override fun getAudioAttributes(): AudioAttributes {
        return defaultSink.audioAttributes
    }

    override fun setAudioSessionId(audioSessionId: Int) {
        defaultSink.setAudioSessionId(audioSessionId)
    }

    override fun setAuxEffectInfo(auxEffectInfo: AuxEffectInfo) {
        defaultSink.setAuxEffectInfo(auxEffectInfo)
    }

    /**
     * The last [sinkStats] read on the mixer thread (the only thread allowed to touch the
     * output), refreshed about twice a second while audio is written. Safe to read anywhere.
     */
    @Volatile
    var latestStats: SinkStats? = null
        private set

    /** Sample format of the AudioTrack as created: 0 float, 16/24/32 integer, -1 unknown. */
    @Volatile
    var audioTrackBits: Int = -1
        private set

    /** Sample rate of the AudioTrack as created, or 0 before one exists. */
    @Volatile
    var audioTrackRate: Int = 0
        private set

    private var lastStatsReadMs = 0L

    private fun refreshStatsIfDue() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastStatsReadMs < 500L) return
        lastStatsReadMs = now
        latestStats = try {
            sinkStats()
        } catch (e: RuntimeException) {
            null
        }
    }

    /**
     * Real buffer numbers from the output that is playing, for Audio Info, or null when the
     * output can't report them (the USB driver, or nothing open yet). Mixer thread only.
     */
    /**
     * Mixer thread only. Allocates nothing while the numbers stay the same: the native side fills
     * [statsInfo] (reused) and an unchanged [latestStats] is kept ([SinkStats.reuseOrNew]).
     */
    private fun sinkStats(): SinkStats? = when (activeSinkType) {
        SinkType.DEFAULT -> {
            val us = defaultSink.getAudioTrackBufferSizeUs()
            val rate = currentSampleRate
            if (us > 0 && rate > 0) {
                SinkStats.reuseOrNew(latestStats, 1, (us * rate / 1_000_000L).toInt(), rate, -1, defaultUnderruns)
            } else null
        }
        SinkType.AAUDIO -> (activeSink as? AaudioNativeSink)?.stream?.let { s ->
            if (s.readBufferInfo(statsInfo)) statsFrom(statsInfo, s.getLatencyMs(), s.getDeviceId()) else null
        }
        SinkType.OBOE -> (activeSink as? OboeNativeSink)?.stream?.let { s ->
            if (s.readBufferInfo(statsInfo)) statsFrom(statsInfo, s.getLatencyMs(), s.getDeviceId()) else null
        }
        SinkType.USB -> null
    }

    /** Filled by the native outputs' readBufferInfo; mixer thread only. */
    private val statsInfo = IntArray(6)

    /** {bufferSizeFrames, framesPerBurst, capacityFrames, sampleRate, xruns, formatBits} → stats, or null. */
    private fun statsFrom(info: IntArray, latencyMs: Int, deviceId: Int): SinkStats? {
        val size = info[0]
        val burst = info[1]
        val rate = info[3]
        val xruns = info[4]
        val bits = info[5]
        if (size <= 0 || rate <= 0) return null
        return if (burst > 0) SinkStats.reuseOrNew(latestStats, (size + burst - 1) / burst, burst, rate, latencyMs, xruns, bits, deviceId)
        else SinkStats.reuseOrNew(latestStats, 1, size, rate, latencyMs, xruns, bits, deviceId)
    }

    private fun measuredUsbLatencyUs(driver: UsbDacDriver, fallbackUs: Long): Long {
        return driver.getBufferedLatencyUs().takeIf { it > 0L } ?: fallbackUs
    }

    override fun getAudioTrackBufferSizeUs(): Long {
        return when (activeSinkType) {
            SinkType.DEFAULT -> defaultSink.getAudioTrackBufferSizeUs()
            SinkType.AAUDIO -> (activeSink as? AaudioNativeSink)
                ?.stream?.getLatencyMs()
                ?.coerceAtLeast(10)
                ?.let { it * 1000L }
                ?: 40_000L // ~40ms default for AAudio
            SinkType.OBOE -> (activeSink as? OboeNativeSink)
                ?.stream?.getLatencyMs()
                ?.coerceAtLeast(10)
                ?.let { it * 1000L }
                ?: 40_000L // ~40ms default for Oboe
            SinkType.USB -> (activeSink as? UsbNativeSink)
                ?.let { measuredUsbLatencyUs(it.driver, 200_000L) }
                ?: 200_000L
        }
    }

    override fun enableTunnelingV21() {
        defaultSink.enableTunnelingV21()
    }

    override fun disableTunneling() {
        defaultSink.disableTunneling()
    }

    // -----------------------------------------------------------------------------------------
    // Routing helpers
    // -----------------------------------------------------------------------------------------

    /**
     * Figures out which [SinkType] should be active right now, given the current
     * USB connection state and the user's output preference. USB always wins when
     * a DAC is physically connected.
     */
    private fun targetSinkType(): SinkType {
        if (UsbDacManager.isActive) return SinkType.USB
        return when (OutputBackendSupport.resolve(AudioPreferences.getOutputSink())) {
            AudioPreferences.SINK_AAUDIO -> SinkType.AAUDIO
            AudioPreferences.SINK_AUDIO_TRACK -> SinkType.DEFAULT
            else -> SinkType.OBOE
        }
    }

    private fun sinkTypeOf(sink: InternalSink): SinkType = when (sink) {
        is UsbNativeSink -> SinkType.USB
        is AaudioNativeSink -> SinkType.AAUDIO
        is OboeNativeSink -> SinkType.OBOE
        else -> SinkType.DEFAULT
    }

    /**
     * Opens and returns the appropriate [InternalSink] for [type]. If native stream
     * creation fails for any reason, it falls back transparently to [DefaultSinkWrapper]
     * so audio never stops playing due to a stream-open error.
     */
    private fun createSink(type: SinkType, sr: Int, ch: Int): InternalSink = when (type) {
        SinkType.DEFAULT -> {
            isAAudioStreamActive = false
            isOboeStreamActive = false
            activeApiName = "AudioTrack"
            DefaultSinkWrapper()
        }

        SinkType.AAUDIO -> {
            isOboeStreamActive = false
            val useSafeBuffers = isBluetoothOutputActive()
            if (useSafeBuffers) Log.i(TAG, "Bluetooth detected — opening AAudio stream in safe-buffer mode")
            val bufferMs = AudioPreferences.getOutputBufferMs()
            val stream = AAudioOutputProcessor(sr, ch,
                    OutputBuffer.useSharedModeFor(bufferMs, useSafeBuffers),
                    OutputBuffer.targetMsFor(bufferMs, useSafeBuffers),
                    AudioPreferences.getOutputPcmFormat())
            if (stream.isReady) {
                currentStreamSafeBufferMode = useSafeBuffers
                isAAudioStreamActive = true
                activeApiName = "AAudio (${stream.getActualFormatName()})"
                Log.i(TAG, "AAudio route created — $sr Hz / $ch ch / " +
                        "${stream.getActualFormatName()} / safeBuffers=$useSafeBuffers")
                AaudioNativeSink(stream, ch)
            } else {
                Log.e(TAG, "AAudio stream creation failed for $sr Hz / $ch ch — falling back to AudioTrack")
                isAAudioStreamActive = false
                activeApiName = "AudioTrack (fallback)"
                DefaultSinkWrapper()
            }
        }

        SinkType.OBOE -> {
            isAAudioStreamActive = false
            val useSafeBuffers = isBluetoothOutputActive()
            if (useSafeBuffers) Log.i(TAG, "Bluetooth detected — opening Oboe stream in safe-buffer mode")
            val bufferMs = AudioPreferences.getOutputBufferMs()
            val forceOpenSl = AudioPreferences.isOpenSlEnabled()
            val stream = OboeOutputProcessor(sr, ch,
                    OutputBuffer.useSharedModeFor(bufferMs, useSafeBuffers),
                    OutputBuffer.targetMsFor(bufferMs, useSafeBuffers),
                    forceOpenSl = forceOpenSl,
                    pcmBits = AudioPreferences.getOutputPcmFormat())
            if (stream.isReady) {
                currentStreamSafeBufferMode = useSafeBuffers
                isOboeStreamActive = true
                val api = stream.getActualApiName()
                activeApiName = if (forceOpenSl) "OpenSL ES Output ($api)" else "Oboe ($api)"
                Log.i(TAG, "${if (forceOpenSl) "OpenSL ES Output" else "Oboe"} route created — $sr Hz / $ch ch / " +
                        "api=$api / safeBuffers=$useSafeBuffers")
                OboeNativeSink(stream, ch)
            } else {
                Log.e(TAG, "${if (forceOpenSl) "OpenSL ES Output" else "Oboe"} stream creation failed " +
                        "for $sr Hz / $ch ch — falling back to AudioTrack")
                isOboeStreamActive = false
                activeApiName = "AudioTrack (fallback)"
                DefaultSinkWrapper()
            }
        }

        SinkType.USB -> {
            isAAudioStreamActive = false
            isOboeStreamActive = false
            val bitDepth = usbRequestBitDepth()
            val driver = UsbDacDriver.getInstance(context)
            driver.negotiateFormat(sr, bitDepth, ch)
            Log.i(TAG, "USB DAC route created — $sr Hz / ${bitDepth}-bit / $ch ch")
            activeApiName = "USB DAC (Direct)"
            UsbNativeSink(driver, sr, ch)
        }
    }

    /**
     * Tears down the current native stream and opens a fresh one with the updated
     * Bluetooth-safe buffer mode. Called from [handleBuffer] on the audio thread
     * when [rerouteNeeded] is raised by [audioDeviceCallback].
     *
     * Skips the teardown entirely when the safe-buffer mode has not actually changed,
     * so connecting a non-audio Bluetooth device (e.g. a keyboard) never interrupts
     * playback.
     */
    private fun rerouteStreamForDeviceChange() {
        if (currentSampleRate <= 0 || currentChannelCount <= 0) return
        if (UsbDacManager.isActive) return

        val sink = AudioPreferences.getOutputSink()
        if (sink != AudioPreferences.SINK_AAUDIO && sink != AudioPreferences.SINK_OBOE
                && sink != AudioPreferences.SINK_OPENSL) return

        val needSafeBuffers = isBluetoothOutputActive()
        // A stream that would come out identical (any buffer of 80 ms or more) isn't reopened
        // here: such a stream has no fixed device, so it follows the new route, or Android
        // disconnects it and the native error callback reopens it on the new route.
        val same = OutputBuffer.sameStream(AudioPreferences.getOutputBufferMs(),
                currentStreamSafeBufferMode, needSafeBuffers)
        if (same && activeSink.isReady) {
            Log.d(TAG, "Route change detected but the stream would be the same (safeBuffers=$needSafeBuffers) — skipping")
            currentStreamSafeBufferMode = needSafeBuffers
            return
        }

        Log.i(TAG, "Rerouting — safeBuffers: $currentStreamSafeBufferMode → $needSafeBuffers")
        activeSink.release()
        val targetType = targetSinkType()
        activeSink = createSink(targetType, currentSampleRate, currentChannelCount)
        activeSinkType = sinkTypeOf(activeSink)
        if (!isPaused) activeSink.play()
    }

    // -----------------------------------------------------------------------------------------
    // PCM conversion helpers
    // -----------------------------------------------------------------------------------------

    /**
     * Converts the PCM bytes of [buffer] (without moving its position) to interleaved float in
     * [chainInput].
     *
     * @return Number of samples now in [chainInput], or 0 if empty.
     */
    private fun toChainInput(buffer: ByteBuffer): Int {
        // Absolute reads from the buffer itself: no slice()/asFloatBuffer() view object per block.
        val encoding = currentEncoding
        val bps = PcmUtils.bytesPerSample(encoding)
        val start = buffer.position()
        val totalSamples = buffer.remaining() / bps
        if (totalSamples <= 0) return 0

        // Grow only: every stage gets the sample count, never chainInput.size, so a larger array
        // is fine and a smaller block (partial drain, rate switch) no longer reallocates.
        if (chainInput.size < totalSamples) {
            chainInput = FloatArray(totalSamples)
        }

        val a = chainInput
        if (encoding == C.ENCODING_PCM_FLOAT) {
            for (i in 0 until totalSamples) a[i] = buffer.getFloat(start + i * 4)
        } else {
            for (i in 0 until totalSamples) a[i] = PcmUtils.readFloatAt(buffer, start + i * bps, encoding)
        }
        return totalSamples
    }

    /**
     * MadMax's post-mix chain, the same on every output route, run once per mixer block on the
     * [n] float samples in [chainInput]; the result goes into [out]:
     *
     * DVC / fades / ducking → vocal remover → DSP (preamp, EQ, tone, effects, limiter) →
     * Night Mode compressor → peak guard → visualizer → speed and pitch (with trailing peak guard).
     *
     * A DoP block ([isDop]) and a bit-perfect stream get no gain, effects or speed: any change
     * would turn DSD into noise or break the bit-perfect promise.
     *
     * @return Samples now in [out] (0 while the speed stage is filling up).
     */
    private fun runChain(n: Int, channels: Int, rate: Int, out: ProcessedBlock, ptsUs: Long, isDop: Boolean): Int {
        val a = chainInput
        val bitPerfect = nativeDsp.isBypassedForBitPerfect
        // Bit-perfect and DoP audio leaves untouched: no DVC, fade, duck or headroom gain. Fades
        // still complete (at once) so pause and track changes do not wait for them. If DVC came
        // on during a bit-perfect stream (the output policy then reopens it without bit-perfect),
        // its gain still applies until then: the device volume is pinned at maximum.
        if (isDop || (bitPerfect && !PlaybackVolumeManager.isDvcActive)) {
            PlaybackVolumeManager.processor.passThrough(rate)
        } else {
            PlaybackVolumeManager.processor.processInPlace(a, n, channels, rate)
        }
        // The user's processing: karaoke, then the DSP up to the limiter, then Night Mode, then
        // the DSP's limiter, so Night Mode's makeup gain can never push past the ceiling. The
        // global DSP bypass skips all of it, blending over 20 ms when switched; DoP and
        // bit-perfect audio never enter it.
        if (!isDop && nativeDsp.startBlock(a, n, channels)) {
            karaoke?.processFloatInPlace(a, n, channels)
            // The Volume Leveler must measure the music, not the volume the user set.
            nativeDsp.setLevelerInputGain(PlaybackVolumeManager.processor.appliedGain())
            nativeDsp.processInPlace(a, n, channels, DspProcessor.STAGE_MAIN, rate)
            compressor?.processFloatInPlace(a, n, channels, rate)
            nativeDsp.processInPlace(a, n, channels, DspProcessor.STAGE_FINISH, rate)
        }
        if (!isDop && !bitPerfect) PeakGuard.process(a, n)
        visualizer.feedFloat(a, n, channels)
        val stretched = if (isDop || bitPerfect) SpeedStage.PASSTHROUGH else speedStage.process(a, n, channels, rate)
        if (stretched == SpeedStage.PASSTHROUGH) {
            out.load(a, n, ptsUs)
        } else {
            // Speed/pitch resampling can introduce small overshoots past the limiter/PeakGuard.
            PeakGuard.process(speedStage.output, stretched)
            out.load(speedStage.output, stretched, ptsUs)
        }
        return out.remaining
    }

    /**
     * Bit depth to ask the USB DAC for. It used to follow the mixer's encoding, so a 24-bit
     * track went out as 16-bit whenever Hi-Res Output was off. Now it is the user's choice
     * ([AudioPreferences.getUsbBitDepth]); Auto asks for 32-bit and the negotiator
     * (`uac_negotiator.cpp`) falls back to the deepest format the DAC offers. The mixer always
     * feeds this route float samples, and 16-bit audio padded into 24 or 32 bits stays exact.
     */
    private fun usbRequestBitDepth(): Int {
        val bits = AudioPreferences.getUsbBitDepth()
        return if (bits == AudioPreferences.USB_BIT_DEPTH_AUTO) 32 else bits
    }

    /**
     * Returns true when at least one Bluetooth A2DP or BLE audio output device is
     * currently connected, according to [AudioManager.getDevices].
     */
    private fun isBluetoothOutputActive(): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return false
        return audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.isBluetoothType() }
    }

    /**
     * Returns true if this [AudioDeviceInfo] is any flavor of Bluetooth audio output
     * (A2DP classic, SCO, or the BLE audio types added in Android 12).
     */
    private fun AudioDeviceInfo.isBluetoothType(): Boolean {
        return type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                type == AudioDeviceInfo.TYPE_BLE_SPEAKER))
    }

    companion object {
        private const val TAG = "MadMaxAudioSink"

        /** How long the USB ring buffer may refuse all audio before a block is dropped. */
        private const val USB_STALL_DROP_MS = 500L

        /**
         * Starting size of the chain's scratch arrays: 8192 stereo frames, above the mixer's
         * 1024-frame blocks and Media3's usual buffers, so steady playback never grows them.
         */
        private const val CHAIN_INITIAL_SAMPLES = 8192 * 2

        /** The slowest speed (0.5×, PlaybackRules) makes a block at most twice as long. */
        private const val SLOWEST_SPEED_FACTOR = 2

        /**
         * Whether the AAudio route is currently open and streaming.
         * The pipeline snapshot display reads this to show the real hardware state.
         */
        @Volatile
        var isAAudioStreamActive: Boolean = false

        /**
         * Whether the Oboe route is currently open and streaming.
         * The pipeline snapshot display reads this to show the real hardware state.
         */
        @Volatile
        var isOboeStreamActive: Boolean = false

        /** Human-readable label for the backend actually producing audio, for Audio Info. */
        @Volatile
        var activeApiName: String = "AudioTrack"

        /**
         * The most recently created [MadMaxAudioSink], if any is still alive. Kept so
         * [requestImmediatePause] can reach the active sink without needing a reference
         * threaded all the way through the service and MediaSession callback chain.
         *
         * Always cleared in [release], so this never outlives the sink it points at and
         * cannot leak the [Context] the sink was built with.
         */
        @SuppressLint("StaticFieldLeak")
        @Volatile
        private var activeInstance: MadMaxAudioSink? = null

        /**
         * Silences whichever native route is currently active right away, without waiting
         * for ExoPlayer's own [pause] call to make its way through the internal playback
         * thread's message queue.
         *
         * Call this the instant the app decides playback should pause — for example from a
         * [androidx.media3.common.Player.Listener.onPlayWhenReadyChanged] callback, which
         * fires on the app's own thread as soon as [androidx.media3.common.Player.pause] is
         * requested. That happens well before the internal playback thread necessarily gets
         * a chance to run its own queued [pause], since that thread may still be working
         * through a backlog of already-decoded buffers from [InternalSink.handleBuffer].
         *
         * This only stops the sound. The regular [pause] call still runs afterward and
         * handles the rest of the bookkeeping (position clock, running flags), so no state
         * gets skipped — it just no longer has to be fast for the pause to feel instant.
         */
        fun requestImmediatePause() {
            activeInstance?.activeSink?.muteImmediately()
        }
    }
}
