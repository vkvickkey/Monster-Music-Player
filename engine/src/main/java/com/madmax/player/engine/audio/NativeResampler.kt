package com.madmax.player.engine.audio

import com.madmax.player.core.audioinfo.AudioInfoLabels

/**
 * Windowed-sinc resampler backed by native code.
 *
 * @param quality One of the AudioPreferences.RESAMPLER_QUALITY_* values (stopband 80/100/120/150 dB).
 * @param cutoff  Passband edge as a fraction of the lower Nyquist frequency (0.80..0.995).
 */
class NativeResampler(
        srcRate: Int, dstRate: Int, channels: Int, quality: Int, cutoff: Float = 0.95f,
        type: Int = AudioInfoLabels.RESAMPLER_BUILT_IN
) {
    private var handle: Long = 0

    init {
        handle = nativeCreate(srcRate, dstRate, channels, quality, cutoff, type)
    }

    fun process(input: FloatArray, inFrames: Int, output: FloatArray, outOffsetFloats: Int, maxOutFrames: Int, gain: Float): Int {
        if (handle == 0L) return 0
        return nativeProcess(handle, input, inFrames, output, outOffsetFloats, maxOutFrames, gain)
    }

    fun reset() {
        if (handle != 0L) nativeReset(handle)
    }

    /** Upper bound on the frames [process] can produce for [inFrames] of input. */
    fun maxOutputFrames(inFrames: Int): Int {
        if (handle == 0L) return 0
        return nativeMaxOutputFrames(handle, inFrames)
    }

    fun release() {
        if (handle != 0L) {
            nativeDestroy(handle)
            handle = 0L
        }
    }

    private external fun nativeCreate(srcRate: Int, dstRate: Int, channels: Int, quality: Int, cutoff: Float, type: Int): Long
    private external fun nativeProcess(handle: Long, input: FloatArray, inFrames: Int, output: FloatArray, outOffsetFloats: Int, maxOutFrames: Int, gain: Float): Int
    private external fun nativeReset(handle: Long)
    private external fun nativeMaxOutputFrames(handle: Long, inFrames: Int): Int
    private external fun nativeDestroy(handle: Long)

    companion object {
        init {
            // The settings screen can ask before playback has loaded the engine.
            try {
                System.loadLibrary("madmax_audio_engine")
            } catch (_: UnsatisfiedLinkError) {
                // JVM unit tests: isTypeAvailable then reports only the built-in type.
            }
        }

        /** Whether resampler [type] was compiled into this build (SWR needs FFmpeg's libswresample). */
        fun isTypeAvailable(type: Int): Boolean = try {
            nativeTypeAvailable(type)
        } catch (_: UnsatisfiedLinkError) {
            type == AudioInfoLabels.RESAMPLER_BUILT_IN
        }

        /** The type that really runs for the user's setting. */
        fun effectiveType(chosen: Int): Int = AudioInfoLabels.effectiveResampler(chosen, ::isTypeAvailable)

        private external fun nativeTypeAvailable(type: Int): Boolean
    }
}