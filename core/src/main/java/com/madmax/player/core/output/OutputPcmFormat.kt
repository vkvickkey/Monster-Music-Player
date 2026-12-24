package com.madmax.player.core.output

/**
 * The sample format MadMax asks AAudio / Oboe for: 32-bit float (default) or 16/24/32-bit
 * integer, like Poweramp's output format choice. If the phone refuses the integer format, the
 * stream opens as float instead and Audio Info shows the format that really opened.
 *
 * The conversions below are the rules the native code (`jni/dsp/pcm_convert.h`) follows; they
 * live here too so they can be unit-tested. 24-bit uses 2^23 as full scale and clamps, so ±1.0
 * maps to the full integer range and 0.5 maps exactly. A chosen 16-bit output also gets TPDF
 * dither in native code (a 16-bit stream the phone forced on a float request does not).
 */
object OutputPcmFormat {

    const val FLOAT = 0
    const val INT16 = 16
    const val INT24 = 24
    const val INT32 = 32

    val CHOICES = intArrayOf(FLOAT, INT16, INT24, INT32)

    fun fromStored(value: Int): Int = if (value in CHOICES) value else FLOAT

    fun label(format: Int): String = when (format) {
        INT16 -> "16-bit integer"
        INT24 -> "24-bit integer"
        INT32 -> "32-bit integer"
        else -> "32-bit float"
    }

    /**
     * What Audio Info shows for the stream that opened: its format, and the asked-for format
     * when the phone gave a different one. [actual] -1 (not an AAudio/Oboe stream) gives "".
     */
    fun streamLabel(actual: Int, requested: Int): String = when {
        actual < 0 -> ""
        actual == fromStored(requested) -> label(actual)
        else -> "${label(actual)} (phone refused ${label(requested)})"
    }

    fun toInt24(x: Float): Int {
        val v = Math.round(x.toDouble() * 8_388_608.0)
        return v.coerceIn(-8_388_608L, 8_388_607L).toInt()
    }

    fun toInt32(x: Float): Int {
        val v = Math.round(x.toDouble() * 2_147_483_648.0)
        return v.coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
    }

    /** Little-endian, 3 bytes, as AAudio's PCM_I24_PACKED expects. */
    fun pack24(v: Int): ByteArray = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte())
}
