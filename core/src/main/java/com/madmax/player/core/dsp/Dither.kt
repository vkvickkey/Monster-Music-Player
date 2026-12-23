package com.madmax.player.core.dsp

import kotlin.math.floor

/**
 * Dither types for converting the float signal to 16- or 24-bit output (Poweramp: Dither
 * type). This is the reference implementation: the native engine (`dsp-engine.cpp`,
 * `applyDither`) runs the same steps, and the unit tests check this one.
 *
 * Noise-shaped types feed the quantization error back through a filter so the noise moves
 * to frequencies where hearing is least sensitive. Their coefficients are published ones:
 *  - Lipshitz, Vanderkooy & Wannamaker, "Minimally audible noise shaping", JAES 1991 (5 taps)
 *  - Wannamaker, "Psychoacoustically optimal noise shaping", JAES 1992 (9-tap F-weighted)
 * Both are designed for 44.1/48 kHz; above [SHAPING_MAX_RATE] they fall back to triangular,
 * because there the extra noise would land in the audible band's neighbourhood for no gain.
 */
object Dither {

    const val TYPE_RECTANGULAR = 0
    const val TYPE_TRIANGULAR = 1
    const val TYPE_TRIANGULAR_HIGH_PASS = 2
    const val TYPE_SHAPED_LIPSHITZ = 3
    const val TYPE_SHAPED_F_WEIGHTED = 4

    val TYPES = intArrayOf(TYPE_RECTANGULAR, TYPE_TRIANGULAR, TYPE_TRIANGULAR_HIGH_PASS,
            TYPE_SHAPED_LIPSHITZ, TYPE_SHAPED_F_WEIGHTED)

    const val DEFAULT_TYPE = TYPE_TRIANGULAR

    /** Noise shaping is used up to this sample rate (Hz). */
    const val SHAPING_MAX_RATE = 50_000

    val LIPSHITZ = floatArrayOf(2.033f, -2.165f, 1.959f, -1.590f, 0.6149f)
    val F_WEIGHTED = floatArrayOf(2.412f, -3.370f, 3.937f, -4.174f, 3.353f, -2.205f, 1.281f, -0.569f, 0.0847f)

    fun isValidType(type: Int): Boolean = type in TYPES

    /** The type actually used at [sampleRate]: shaped types fall back to triangular above [SHAPING_MAX_RATE]. */
    fun effectiveType(type: Int, sampleRate: Int): Int = when {
        !isValidType(type) -> DEFAULT_TYPE
        (type == TYPE_SHAPED_LIPSHITZ || type == TYPE_SHAPED_F_WEIGHTED) && sampleRate > SHAPING_MAX_RATE -> TYPE_TRIANGULAR
        else -> type
    }

    fun coefficientsFor(type: Int): FloatArray? = when (type) {
        TYPE_SHAPED_LIPSHITZ -> LIPSHITZ
        TYPE_SHAPED_F_WEIGHTED -> F_WEIGHTED
        else -> null
    }

    /**
     * Quantizes interleaved float audio to [bits] (16 or 24) with dither, in place, keeping
     * the result in float on the exact integer grid (so the later conversion to integers is
     * lossless). One instance per stream; it keeps the noise and error history per channel.
     */
    class Quantizer(private val channels: Int, seed: Int = 0x9E3779B9.toInt()) {
        private var state = if (seed == 0) 1 else seed
        private val lastRandom = IntArray(channels)
        private val history = Array(channels) { FloatArray(F_WEIGHTED.size) }

        private fun nextRandom(): Int {
            var x = state
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            state = x
            return x
        }

        /** Uniform in [-0.5, 0.5) LSB. */
        private fun uniform(): Float = (nextRandom().toUInt().toFloat() / 4294967296f) - 0.5f

        fun process(buf: FloatArray, frames: Int, bits: Int, type: Int, sampleRate: Int) {
            val t = effectiveType(type, sampleRate)
            val scale = (1 shl (bits - 1)).toFloat()      // LSBs per unit
            val lsb = 1f / scale
            val maxCode = scale - 1f
            val coeffs = coefficientsFor(t)
            for (f in 0 until frames) {
                for (c in 0 until channels) {
                    val i = f * channels + c
                    val x = buf[i] * scale                 // in LSB units
                    var feedback = 0f
                    val h = history[c]
                    if (coeffs != null) {
                        for (k in coeffs.indices) feedback += coeffs[k] * h[k]
                    }
                    val v = x - feedback
                    val d = when (t) {
                        TYPE_RECTANGULAR -> uniform()
                        TYPE_TRIANGULAR_HIGH_PASS -> {
                            val r = nextRandom()
                            val prev = lastRandom[c]
                            lastRandom[c] = r
                            ((r.toUInt().toFloat() - prev.toUInt().toFloat()) / 4294967296f)
                        }
                        else -> uniform() + uniform()
                    }
                    var y = floor(v + d + 0.5f)
                    if (y > maxCode) y = maxCode else if (y < -scale) y = -scale
                    if (coeffs != null) {
                        // Error of this sample, clamped so a clipped burst cannot run away.
                        val e = (y - v).coerceIn(-2f, 2f)
                        for (k in h.size - 1 downTo 1) h[k] = h[k - 1]
                        h[0] = e
                    }
                    buf[i] = y * lsb
                }
            }
        }
    }
}
