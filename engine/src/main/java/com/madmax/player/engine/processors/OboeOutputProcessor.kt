package com.madmax.player.engine.processors

import android.util.Log

/**
 * JNI handle for a native Oboe output stream.
 *
 * Oboe is Google's C++ audio library that sits on top of both AAudio and OpenSL ES.
 * On devices running Android 8.0 (API 26) or higher it routes through AAudio for
 * low latency; on older devices it falls back to OpenSL ES automatically, giving you
 * the best available path without any extra code on the Kotlin side.
 *
 * This class is **not** an [androidx.media3.common.audio.AudioProcessor]. It is a thin
 * Kotlin wrapper around the native OboeContext defined in oboe-player.cpp and is
 * intended to be owned and driven exclusively by [MadMaxAudioSink].
 *
 * Lifecycle:
 * ```
 * OboeOutputProcessor(sampleRate, channelCount, useSafeBuffers)
 *     .start()
 *     .write(floatPcm, length)   // audio thread
 *     .stop()
 *     .release()
 * ```
 *
 * @param sampleRate     Target sample rate in Hz.
 * @param channelCount   Number of interleaved output channels (1 = mono, 2 = stereo).
 * @param useSafeBuffers Pass `true` when a Bluetooth output device is active to use
 *                       a larger buffer size that prevents the A2DP stack from starving.
 *
 * @author Hamza417
 */
class OboeOutputProcessor(
        sampleRate: Int,
        channelCount: Int,
        useSafeBuffers: Boolean = false,
        targetMs: Int = 200,
        forceOpenSl: Boolean = false,
        /** 0 = float, 16/24/32 = integer (core OutputPcmFormat); refused formats open as float. */
        pcmBits: Int = 0
) {

    private var nativeHandle: Long = 0L

    /**
     * Tracks whether the native stream is currently started and running.
     *
     * This delegates straight to the native `OboeContext::running` flag on every
     * read instead of caching a Kotlin-side boolean. That matters for disconnect
     * recovery: if the audio HAL forcibly disconnects the stream (most commonly
     * because a phone call took over the DSP), Oboe's own error callback flips
     * the native flag to `false` and reopens a fresh stream in the background.
     * Reading it live here is what lets [MadMaxAudioSink]'s existing
     * `if (!isPaused && !stream.isRunning) stream.start()` auto-restart check in
     * `handleBuffer` notice the disconnect and resume playback automatically once
     * recovery finishes — with no extra plumbing on the Kotlin side.
     */
    val isRunning: Boolean
        get() = nativeHandle != 0L && nativeOboeIsRunning(nativeHandle)

    init {
        nativeHandle = nativeOboeCreate(sampleRate, channelCount, useSafeBuffers, targetMs, forceOpenSl, pcmBits)
        if (nativeHandle == 0L) {
            Log.e(TAG, "nativeOboeCreate returned 0 — check logcat for native errors")
        }
    }

    /** True when the native stream was opened successfully and is ready to accept audio. */
    val isReady: Boolean
        get() = nativeHandle != 0L

    /**
     * Starts the stream so it is ready to receive audio data.
     *
     * @return True on success, false if the native stream was never opened.
     */
    fun start(): Boolean {
        if (nativeHandle == 0L) return false
        return nativeOboeStart(nativeHandle)
    }

    /**
     * Sends the first [length] samples from [pcmBuffer] to the hardware.
     * The native layer handles any format conversion the HAL requires.
     *
     * The write is non-blocking: the hardware buffer may be momentarily full,
     * in which case fewer than [length] samples are accepted. Callers must
     * check the returned count and retry with the remainder rather than
     * assuming the whole buffer was consumed — that assumption is what used
     * to make pause() wait for a whole backlog of already-decoded audio to
     * drain before it could take effect.
     *
     * @param pcmBuffer Interleaved float32 PCM scratch buffer.
     * @param length    Number of valid samples to write from the start of the array.
     * @return Number of samples actually accepted by the hardware, or -1 on error.
     */
    fun write(pcmBuffer: FloatArray, length: Int): Int {
        if (nativeHandle == 0L) return 0
        return nativeOboeWrite(nativeHandle, pcmBuffer, length.coerceIn(0, pcmBuffer.size))
    }

    private var appliedDither = Int.MIN_VALUE

    /**
     * Dither for this stream's integer conversion: a core `Dither.TYPE_*`, or
     * `OutputDither.OFF`. Applies to a 16- or 24-bit stream at its real depth; a float or
     * 32-bit stream is never dithered. Cheap to call every block (only a change goes to native).
     */
    fun setDither(type: Int) {
        if (nativeHandle == 0L || type == appliedDither) return
        nativeOboeSetDither(nativeHandle, type)
        appliedDither = type
    }

    /**
     * Returns the estimated output latency in milliseconds,
     * or -1 if the stream is not open or the value is unavailable.
     */
    /**
     * Writes {bufferSizeFrames, framesPerBurst, capacityFrames, sampleRate, xruns, formatBits}
     * from the open stream into [into] (6 ints, reused by the caller, so nothing is allocated on
     * the mixer thread). False, with [into] untouched, when no stream is open. For Audio Info.
     */
    fun readBufferInfo(into: IntArray): Boolean {
        if (nativeHandle == 0L || into.size < 6) return false
        return nativeOboeReadBufferInfo(nativeHandle, into)
    }

    fun getLatencyMs(): Int {
        if (nativeHandle == 0L) return -1
        return nativeOboeGetLatencyMs(nativeHandle)
    }

    /** The output device the stream plays on (AudioDeviceInfo id), or 0 when unknown. */
    fun getDeviceId(): Int {
        if (nativeHandle == 0L) return 0
        return nativeOboeGetDeviceId(nativeHandle)
    }

    /**
     * Returns the estimated playback position in microseconds using Oboe's
     * hardware timestamp API. Returns -1 when the stream is not running
     * or the timestamp is not yet available.
     *
     * @param sourceEnded True when the audio source has finished delivering data.
     */
    fun getPlaybackPositionUs(sourceEnded: Boolean): Long {
        if (nativeHandle == 0L) return -1L
        return nativeOboeGetPlaybackPositionUs(nativeHandle, sourceEnded)
    }

    /**
     * Returns a human-readable label describing the audio API Oboe chose at runtime
     * (either "AAudio" or "OpenSL ES"), suitable for the pipeline snapshot display.
     */
    fun getActualApiName(): String {
        if (nativeHandle == 0L) return "Unknown"
        return nativeOboeGetApiName(nativeHandle)
    }

    /** Pauses output without closing the stream. Safe to restart via [start]. */
    fun pause() {
        if (nativeHandle == 0L) return
        nativeOboePause(nativeHandle)
    }

    /** Pauses output without closing the stream. Safe to restart via [start]. */
    fun stop() {
        if (nativeHandle == 0L) return
        nativeOboeStop(nativeHandle)
    }

    /** Stops, closes, and frees all native resources. Must not be used after this call. */
    fun release() {
        if (nativeHandle == 0L) return
        nativeOboeDestroy(nativeHandle)
        nativeHandle = 0L
        Log.i(TAG, "OboeOutputProcessor released")
    }

    private external fun nativeOboeCreate(sampleRate: Int, channelCount: Int, useSafeBuffers: Boolean,
                                          targetMs: Int, forceOpenSl: Boolean, pcmBits: Int): Long
    private external fun nativeOboeStart(handle: Long): Boolean

    /**
     * @return Number of samples actually written to the hardware buffer (may be
     *         less than [pcmBuffer]'s size when the buffer is momentarily full),
     *         or -1 on error.
     */
    private external fun nativeOboeWrite(handle: Long, pcmBuffer: FloatArray, length: Int): Int
    private external fun nativeOboeSetDither(handle: Long, type: Int)
    private external fun nativeOboeGetLatencyMs(handle: Long): Int
    private external fun nativeOboeGetDeviceId(handle: Long): Int
    private external fun nativeOboeReadBufferInfo(handle: Long, out: IntArray): Boolean
    private external fun nativeOboeGetPlaybackPositionUs(handle: Long, sourceEnded: Boolean): Long
    private external fun nativeOboeGetApiName(handle: Long): String

    /** Live native running state — see [isRunning]. */
    private external fun nativeOboeIsRunning(handle: Long): Boolean
    private external fun nativeOboePause(handle: Long)
    private external fun nativeOboeStop(handle: Long)
    private external fun nativeOboeDestroy(handle: Long)

    companion object {
        private const val TAG = "OboeOutputProcessor"
    }
}

