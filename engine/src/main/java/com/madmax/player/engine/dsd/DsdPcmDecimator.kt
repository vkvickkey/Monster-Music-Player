package com.madmax.player.engine.dsd

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Brings the PCM that FFmpeg decodes from DSD (DSD rate / 8: 352.8 kHz for DSD64, 1.4 MHz for
 * DSD256) down to a rate the rest of the pipeline and the DAC handle, by an integer [factor].
 *
 * A Kaiser-windowed sinc low-pass (cut-off at the output Nyquist frequency, 16 taps per unit of
 * [factor]) runs only at the output instants. It keeps the audio band flat and aliasing out of
 * it; DSD's own ultrasonic noise above the output Nyquist frequency is filtered out as well,
 * which also takes load off the DAC. Streaming: state carries over between [process] calls.
 */
class DsdPcmDecimator(val channels: Int, val factor: Int) {

    init {
        require(channels in 1..8) { "Unsupported channel count $channels" }
        require(factor >= 1) { "Bad factor $factor" }
    }

    private val taps = if (factor == 1) 1 else TAPS_PER_FACTOR * factor + 1
    private val coeffs = design(taps, factor)

    /** Per-channel history, doubled so a window can always be read without wrapping. */
    private val history = Array(channels) { FloatArray(taps * 2) }
    private var writePos = 0
    private var phase = 0

    fun reset() {
        for (h in history) h.fill(0f)
        writePos = 0
        phase = 0
    }

    /** Output frames that [frames] input frames can produce at most. */
    fun maxOutputFrames(frames: Int): Int = frames / factor + 1

    /**
     * Filters and decimates [frames] interleaved frames of [input]. Writes interleaved frames to
     * [output] and returns how many.
     */
    fun process(input: FloatArray, frames: Int, output: FloatArray): Int {
        if (factor == 1) {
            System.arraycopy(input, 0, output, 0, frames * channels)
            return frames
        }
        var outFrames = 0
        for (f in 0 until frames) {
            val base = f * channels
            for (c in 0 until channels) {
                val h = history[c]
                val v = input[base + c]
                h[writePos] = v
                h[writePos + taps] = v
            }
            writePos++
            if (writePos == taps) writePos = 0
            phase++
            if (phase == factor) {
                phase = 0
                val ob = outFrames * channels
                // Oldest sample of the window sits at writePos; the newest at writePos + taps - 1.
                for (c in 0 until channels) {
                    val h = history[c]
                    var acc = 0f
                    var k = writePos
                    for (t in 0 until taps) acc += coeffs[t] * h[k++]
                    output[ob + c] = acc
                }
                outFrames++
            }
        }
        return outFrames
    }

    companion object {
        const val TAPS_PER_FACTOR = 16
        private const val KAISER_BETA = 7.0

        /** Output rates offered for DSD decoded to PCM. */
        val TARGET_RATES = intArrayOf(88_200, 176_400)
        const val DEFAULT_TARGET_RATE = 176_400

        /**
         * The power-of-two factor that brings [decodedRate] down to the lowest rate that is still
         * at or above [targetRate] (1 when it already is at or below it).
         */
        fun factorFor(decodedRate: Int, targetRate: Int): Int {
            var factor = 1
            while (decodedRate / (factor * 2) >= targetRate && decodedRate % (factor * 2) == 0) factor *= 2
            return factor
        }

        private fun design(taps: Int, factor: Int): FloatArray {
            if (taps == 1) return floatArrayOf(1f)
            val fc = 0.5 / factor // cycles per input sample: the output Nyquist frequency
            val mid = (taps - 1) / 2.0
            val h = DoubleArray(taps)
            val i0Beta = besselI0(KAISER_BETA)
            for (n in 0 until taps) {
                val x = n - mid
                val sinc = if (x == 0.0) 2 * fc else sin(2 * PI * fc * x) / (PI * x)
                val r = x / mid
                val w = besselI0(KAISER_BETA * sqrt(maxOf(0.0, 1 - r * r))) / i0Beta
                h[n] = sinc * w
            }
            val sum = h.sum()
            return FloatArray(taps) { (h[it] / sum).toFloat() }
        }

        private fun besselI0(x: Double): Double {
            var sum = 1.0
            var term = 1.0
            var k = 1
            while (k < 50) {
                term *= (x / (2 * k)) * (x / (2 * k))
                sum += term
                if (abs(term) < 1e-12 * sum) break
                k++
            }
            return sum
        }
    }
}
