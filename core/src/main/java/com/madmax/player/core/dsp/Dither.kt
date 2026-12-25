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
 * Shibata, low/high Shibata and improved E-weighted use SoX's tables (LGPL 2.1, see below),
 * each made for one sample rate; where none fits they fall back to triangular too.
 */
object Dither {

    const val TYPE_RECTANGULAR = 0
    const val TYPE_TRIANGULAR = 1
    const val TYPE_TRIANGULAR_HIGH_PASS = 2
    const val TYPE_SHAPED_LIPSHITZ = 3
    const val TYPE_SHAPED_F_WEIGHTED = 4
    const val TYPE_SHAPED_E_WEIGHTED = 5
    const val TYPE_SHAPED_SHIBATA = 6
    const val TYPE_SHAPED_SHIBATA_LOW = 7
    const val TYPE_SHAPED_SHIBATA_HIGH = 8

    val TYPES = intArrayOf(TYPE_RECTANGULAR, TYPE_TRIANGULAR, TYPE_TRIANGULAR_HIGH_PASS,
            TYPE_SHAPED_LIPSHITZ, TYPE_SHAPED_F_WEIGHTED, TYPE_SHAPED_E_WEIGHTED,
            TYPE_SHAPED_SHIBATA, TYPE_SHAPED_SHIBATA_LOW, TYPE_SHAPED_SHIBATA_HIGH)

    /** Longest noise-shaping filter (taps). */
    const val MAX_TAPS = 20

    const val DEFAULT_TYPE = TYPE_TRIANGULAR

    /** Noise shaping is used up to this sample rate (Hz). */
    const val SHAPING_MAX_RATE = 50_000

    val LIPSHITZ = floatArrayOf(2.033f, -2.165f, 1.959f, -1.590f, 0.6149f)
    val F_WEIGHTED = floatArrayOf(2.412f, -3.370f, 3.937f, -4.174f, 3.353f, -2.205f, 1.281f, -0.569f, 0.0847f)

    /*
     * Shibata, low/high Shibata and improved E-weighted noise-shaping filters, and the
     * rate each one is designed for, from SoX's dither effect (src/dither.c,
     * Copyright (c) 2008-9 robs@users.sourceforge.net, GNU LGPL 2.1 or later). A filter is
     * used when the output rate is within 5% of its design rate, as SoX does.
     */
    val IEW44 = floatArrayOf(
            2.847f, -4.685f, 6.214f, -7.184f,
            6.639f, -5.032f, 3.263f, -1.632f,
            .4191f,
    )

    val SHI48 = floatArrayOf(
            2.8720729351043701172f, -5.0413231849670410156f, 6.2442994117736816406f, -5.8483986854553222656f,
            3.7067542076110839844f, -1.0495119094848632812f, -1.1830236911773681641f, 2.1126792430877685547f,
            -1.9094531536102294922f, 0.99913084506988525391f, -0.17090806365013122559f, -0.32615602016448974609f,
            0.39127644896507263184f, -0.26876461505889892578f, 0.097676105797290802002f, -0.023473845794796943665f,
    )

    val SHI44 = floatArrayOf(
            2.6773197650909423828f, -4.8308925628662109375f, 6.570110321044921875f, -7.4572014808654785156f,
            6.7263274192810058594f, -4.8481650352478027344f, 2.0412089824676513672f, 0.7006359100341796875f,
            -2.9537565708160400391f, 4.0800385475158691406f, -4.1845216751098632812f, 3.3311812877655029297f,
            -2.1179926395416259766f, 0.879302978515625f, -0.031759146600961685181f, -0.42382788658142089844f,
            0.47882103919982910156f, -0.35490813851356506348f, 0.17496839165687561035f, -0.060908168554306030273f,
    )

    val SHL48 = floatArrayOf(
            2.3925774097442626953f, -3.4350297451019287109f, 3.1853709220886230469f, -1.8117271661758422852f,
            -0.20124770700931549072f, 1.4759907722473144531f, -1.7210904359817504883f, 0.97746700048446655273f,
            -0.13790138065814971924f, -0.38185903429985046387f, 0.27421241998672485352f, 0.066584214568138122559f,
            -0.35223302245140075684f, 0.37672343850135803223f, -0.23964276909828186035f, 0.068674825131893157959f,
    )

    val SHL44 = floatArrayOf(
            2.0833916664123535156f, -3.0418450832366943359f, 3.2047898769378662109f, -2.7571926116943359375f,
            1.4978630542755126953f, -0.3427594602108001709f, -0.71733748912811279297f, 1.0737057924270629883f,
            -1.0225815773010253906f, 0.56649994850158691406f, -0.20968692004680633545f, -0.065378531813621520996f,
            0.10322438180446624756f, -0.067442022264003753662f, -0.00495197344571352005f,
    )

    val SHH44 = floatArrayOf(
            3.0259189605712890625f, -6.0268716812133789062f, 9.195003509521484375f, -11.824929237365722656f,
            12.767142295837402344f, -11.917946815490722656f, 9.1739168167114257812f, -5.3712320327758789062f,
            1.1393624544143676758f, 2.4484779834747314453f, -4.9719839096069335938f, 6.0392003059387207031f,
            -5.9359521865844726562f, 4.903278350830078125f, -3.5527443885803222656f, 2.1909697055816650391f,
            -1.1672389507293701172f, 0.4903914332389831543f, -0.16519790887832641602f, 0.023217858746647834778f,
    )

    private class RatedFilter(val type: Int, val rate: Int, val coeffs: FloatArray)

    /** In SoX's order; the first one within 5% of the output rate is used. */
    private val SOX_FILTERS = listOf(
            RatedFilter(TYPE_SHAPED_E_WEIGHTED, 46_000, IEW44),
            RatedFilter(TYPE_SHAPED_SHIBATA, 48_000, SHI48),
            RatedFilter(TYPE_SHAPED_SHIBATA, 44_100, SHI44),
            RatedFilter(TYPE_SHAPED_SHIBATA_LOW, 48_000, SHL48),
            RatedFilter(TYPE_SHAPED_SHIBATA_LOW, 44_100, SHL44),
            RatedFilter(TYPE_SHAPED_SHIBATA_HIGH, 44_100, SHH44),
    )

    private fun soxFilter(type: Int, sampleRate: Int): FloatArray? =
        SOX_FILTERS.firstOrNull { it.type == type && kotlin.math.abs(sampleRate - it.rate) <= it.rate * 0.05 }?.coeffs

    private fun isSoxType(type: Int) = type >= TYPE_SHAPED_E_WEIGHTED

    fun isValidType(type: Int): Boolean = type in TYPES

    /** The type actually used at [sampleRate]: shaped types fall back to triangular above [SHAPING_MAX_RATE]. */
    fun effectiveType(type: Int, sampleRate: Int): Int = when {
        !isValidType(type) -> DEFAULT_TYPE
        (type == TYPE_SHAPED_LIPSHITZ || type == TYPE_SHAPED_F_WEIGHTED) && sampleRate > SHAPING_MAX_RATE -> TYPE_TRIANGULAR
        isSoxType(type) && soxFilter(type, sampleRate) == null -> TYPE_TRIANGULAR
        else -> type
    }

    /** The noise-shaping filter of [type] at [sampleRate], or null for unshaped types. */
    fun coefficientsFor(type: Int, sampleRate: Int = 44_100): FloatArray? = when (type) {
        TYPE_SHAPED_LIPSHITZ -> LIPSHITZ
        TYPE_SHAPED_F_WEIGHTED -> F_WEIGHTED
        else -> if (isSoxType(type)) soxFilter(type, sampleRate) else null
    }

    /**
     * Quantizes interleaved float audio to [bits] (16 or 24) with dither, in place, keeping
     * the result in float on the exact integer grid (so the later conversion to integers is
     * lossless). One instance per stream; it keeps the noise and error history per channel.
     */
    class Quantizer(private val channels: Int, seed: Int = 0x9E3779B9.toInt()) {
        private var state = if (seed == 0) 1 else seed
        private val lastRandom = IntArray(channels)
        private val history = Array(channels) { FloatArray(MAX_TAPS) }

        private fun nextRandom(): Int {
            var x = state
            x = x xor (x shl 13)
            x = x xor (x ushr 17)
            x = x xor (x shl 5)
            state = x
            return x
        }

        /** Uniform in [-0.5, 0.5) LSB. */
        private fun uniform(): Double = (nextRandom().toUInt().toDouble() / 4294967296.0) - 0.5

        fun process(buf: FloatArray, frames: Int, bits: Int, type: Int, sampleRate: Int) {
            val t = effectiveType(type, sampleRate)
            // Double, like the native engine (jni/output/dither.h): at 24 bits a float can't
            // hold the ±1 LSB dither on top of a loud sample.
            val scale = (1 shl (bits - 1)).toDouble()     // LSBs per unit
            val lsb = 1.0 / scale
            val maxCode = scale - 1.0
            val coeffs = coefficientsFor(t, sampleRate)
            for (f in 0 until frames) {
                for (c in 0 until channels) {
                    val i = f * channels + c
                    val x = buf[i] * scale                 // in LSB units
                    var feedback = 0.0
                    val h = history[c]
                    if (coeffs != null) {
                        for (k in coeffs.indices) feedback += coeffs[k].toDouble() * h[k]
                    }
                    val v = x - feedback
                    val d = when (t) {
                        TYPE_RECTANGULAR -> uniform()
                        TYPE_TRIANGULAR_HIGH_PASS -> {
                            val r = nextRandom()
                            val prev = lastRandom[c]
                            lastRandom[c] = r
                            ((r.toUInt().toDouble() - prev.toUInt().toDouble()) / 4294967296.0)
                        }
                        else -> uniform() + uniform()
                    }
                    var y = floor(v + d + 0.5)
                    if (y > maxCode) y = maxCode else if (y < -scale) y = -scale
                    if (coeffs != null) {
                        // Error of this sample, clamped so a clipped burst cannot run away.
                        val e = (y - v).coerceIn(-2.0, 2.0)
                        for (k in h.size - 1 downTo 1) h[k] = h[k - 1]
                        h[0] = e.toFloat()
                    }
                    buf[i] = (y * lsb).toFloat()
                }
            }
        }
    }
}
