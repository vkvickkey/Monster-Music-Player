package com.madmax.player.engine.output

import com.madmax.player.core.output.OutputDither

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Converts float samples back to integer PCM so that integer audio decoded to float comes out
 * unchanged (bit-perfect).
 *
 * Decoders map an N-bit sample `s` to `s / 2^(N-1)`. The inverse is therefore a multiply by
 * `2^(N-1)` and a round to nearest, clamped to the integer range. Multiplying by `2^(N-1) - 1`
 * and truncating, as is often done, moves every positive sample down by one step.
 *
 * The USB driver's `UsbIsoStream::convertAndPack` (`engine/src/main/jni/usb_driver/usb_iso_stream.cpp`)
 * uses the same formulas; keep the two in step.
 */
object PcmQuantizer {

    private const val SCALE_16 = 32768.0f
    private const val SCALE_24 = 8388608.0
    private const val SCALE_32 = 2147483648.0

    fun toInt16(sample: Float): Int = (sample * SCALE_16).roundToInt().coerceIn(-32768, 32767)

    fun toInt24(sample: Float): Int = (sample * SCALE_24).roundToLong().coerceIn(-8388608L, 8388607L).toInt()

    fun toInt32(sample: Float): Int =
        (sample.toDouble() * SCALE_32).roundToLong().coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()

    /**
     * The undithered value written into one USB slot of [subslotBytes] bytes for a DAC of
     * [bitResolution] bits, as `UsbIsoStream::convertAndPack` does: a 24-bit DAC in 4-byte slots
     * reads the top 3 bytes, so the sample is rounded at 24 bits and shifted up (it used to be
     * rounded at 32 bits and then cut at 24 by the DAC).
     */
    fun usbSlotValue(sample: Float, subslotBytes: Int, bitResolution: Int): Int {
        val s = sample.coerceIn(-1f, 1f)
        return when (OutputDither.usbDepth(subslotBytes, bitResolution)) {
            16 -> toInt16(s)
            24 -> if (subslotBytes == 4) toInt24(s) shl 8 else toInt24(s)
            else -> toInt32(s)
        }
    }

    /** Integer sample of [bits] (16, 24 or 32) for [sample]. */
    fun quantize(sample: Float, bits: Int): Int = when (bits) {
        16 -> toInt16(sample)
        24 -> toInt24(sample)
        32 -> toInt32(sample)
        else -> throw IllegalArgumentException("Unsupported bit depth $bits")
    }
}
