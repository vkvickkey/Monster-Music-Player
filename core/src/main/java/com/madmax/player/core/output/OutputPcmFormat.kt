package com.madmax.player.core.output

/**
 * The sample format MadMax asks AAudio / Oboe for: 32-bit float (default) or 16/24/32-bit
 * integer, like Poweramp's output format choice. If the phone refuses the integer format, the
 * stream opens as float instead and Audio Info shows the format that really opened.
 *
 * The conversions below are the rules the native code (`jni/output/pcm_convert.h`) follows; they
 * live here too so they can be unit-tested (16-bit and the dither are only in C). 24-bit uses
 * 2^23 as full scale and clamps before rounding, so ±1.0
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
        else -> "${label(actual)} (${label(requested)} not accepted)"
    }

    /**
     * True when the native output itself dithers (a chosen 16-bit integer stream on AAudio,
     * Oboe or OpenSL ES). MadMax's DSP then skips its own dither, so there is only one pass.
     */
    fun outputDithers(nativeSink: Boolean, format: Int): Boolean = nativeSink && fromStored(format) == INT16

    /** Rounds halves away from zero, like C's lround/llround in pcm_convert.h. */
    private fun roundLikeC(v: Double): Long =
        if (v < 0) -Math.floor(-v + 0.5).toLong() else Math.floor(v + 0.5).toLong()

    fun toInt24(x: Float): Int {
        val v = (x.toDouble() * 8_388_608.0).coerceIn(-8_388_608.0, 8_388_607.0)
        return roundLikeC(v).toInt()
    }

    fun toInt32(x: Float): Int {
        val v = (x.toDouble() * 2_147_483_648.0).coerceIn(-2_147_483_648.0, 2_147_483_647.0)
        return roundLikeC(v).toInt()
    }

    /** Little-endian, 3 bytes, as AAudio's PCM_I24_PACKED expects. */
    fun pack24(v: Int): ByteArray = byteArrayOf(v.toByte(), (v shr 8).toByte(), (v shr 16).toByte())
}
