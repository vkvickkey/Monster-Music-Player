package com.madmax.player.engine.audio

import com.madmax.player.core.audioinfo.AudioInfoLabels

/**
 * Resampler backed by native code: MadMax's own sinc, SoX (libsoxr) or FFmpeg SWR.
 *
 * @param quality One of the AudioPreferences.RESAMPLER_QUALITY_* values.
 * @param cutoff  Passband edge as a fraction of the lower Nyquist frequency (0.80..0.995).
 * @param phase   One of the AudioPreferences.RESAMPLER_PHASE_* values (SoX only).
 */
class NativeResampler(
        srcRate: Int, dstRate: Int, channels: Int, quality: Int, cutoff: Float = 0.95f,
        type: Int = AudioInfoLabels.RESAMPLER_BUILT_IN,
        phase: Int = AudioInfoLabels.RESAMPLER_PHASE_LINEAR
) {
    private var handle: Long = 0

    /** The engine that really runs; the built-in one when the chosen one couldn't start. */
    val engine: Int

    init {
        handle = nativeCreate(srcRate, dstRate, channels, quality, cutoff, type, phase)
        engine = if (handle == 0L) -1 else nativeEngine(handle)
    }

    /** Upper bound on the frames [drain] can write. */
    fun maxDrainFrames(): Int = if (handle == 0L) 0 else nativeMaxDrainFrames(handle)

    /**
     * End of input: writes the filter's remaining output (the last milliseconds of audio still in
     * its delay line) and resets. Returns the frames written.
     */
    fun drain(output: FloatArray, outOffsetFloats: Int, maxOutFrames: Int, gain: Float): Int {
        if (handle == 0L) return 0
        return nativeDrain(handle, output, outOffsetFloats, maxOutFrames, gain)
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

    private external fun nativeCreate(srcRate: Int, dstRate: Int, channels: Int, quality: Int, cutoff: Float, type: Int, phase: Int): Long
    private external fun nativeEngine(handle: Long): Int
    private external fun nativeMaxDrainFrames(handle: Long): Int
    private external fun nativeDrain(handle: Long, output: FloatArray, outOffsetFloats: Int, maxOutFrames: Int, gain: Float): Int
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

        /**
         * Builds the built-in filter table for these settings ahead of time, off the audio thread,
         * so the mixer doesn't stall when the track starts. Does nothing when no conversion is needed.
         */
        fun prewarm(type: Int, srcRate: Int, dstRate: Int, quality: Int, cutoff: Float) {
            if (srcRate <= 0 || dstRate <= 0 || srcRate == dstRate) return
            try {
                nativePrewarm(type, srcRate, dstRate, quality, cutoff)
            } catch (_: UnsatisfiedLinkError) {
                // JVM unit tests.
            }
        }

        private external fun nativeTypeAvailable(type: Int): Boolean
        private external fun nativePrewarm(type: Int, srcRate: Int, dstRate: Int, quality: Int, cutoff: Float)
    }
}