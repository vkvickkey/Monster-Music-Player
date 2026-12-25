package com.madmax.player.core.output

import com.madmax.player.core.dsp.Dither

/**
 * Where MadMax dithers, and at what depth. MadMax dithers exactly once, at the point where it
 * turns float samples into integers itself: the AAudio / Oboe / OpenSL ES converter
 * (`jni/output/pcm_convert.h`) and the USB driver (`jni/usb_driver/usb_iso_stream.cpp`), both with
 * the shared engine in `jni/output/dither.h`. The depth is the stream's real one, not the one
 * asked for. A float stream is converted by Android, so MadMax can't dither it; a 32-bit integer
 * holds every float sample exactly, so it needs none.
 */
object OutputDither {

    /** Value for "no dither" handed to the native outputs. */
    const val OFF = -1

    /** Bits MadMax dithers to for an integer stream of [streamBits]: 16 or 24, else 0 (none). */
    fun bitsFor(streamBits: Int): Int = if (streamBits == 16 || streamBits == 24) streamBits else 0

    /**
     * Dither type to hand to a native output, or [OFF]. Never for DoP (it would turn DSD into
     * noise) and never bit-perfect (the samples must arrive unchanged).
     */
    fun typeFor(enabled: Boolean, userType: Int, dop: Boolean, bitPerfect: Boolean): Int =
        if (!enabled || dop || bitPerfect) OFF
        else if (Dither.isValidType(userType)) userType else Dither.TYPE_TRIANGULAR

    /**
     * Bits a USB DAC really takes per sample, from its slot size and resolution. Mirrors
     * `UsbIsoStream::outputDepth`: a 24-bit DAC in 4-byte slots reads the top 3 bytes, so the
     * sample is rounded (and dithered) at 24 bits.
     */
    fun usbDepth(subslotBytes: Int, bitResolution: Int): Int = when {
        subslotBytes == 2 -> 16
        subslotBytes == 3 -> 24
        bitResolution in 1..24 -> 24
        else -> 32
    }

    /** Short English name of a dither type, for Audio Info. */
    fun typeName(type: Int): String = when (type) {
        Dither.TYPE_RECTANGULAR -> "rectangular"
        Dither.TYPE_TRIANGULAR -> "triangular (TPDF)"
        Dither.TYPE_TRIANGULAR_HIGH_PASS -> "high-pass triangular"
        Dither.TYPE_SHAPED_LIPSHITZ -> "Lipshitz noise shaping"
        Dither.TYPE_SHAPED_F_WEIGHTED -> "F-weighted noise shaping"
        Dither.TYPE_SHAPED_E_WEIGHTED -> "improved E-weighted noise shaping"
        Dither.TYPE_SHAPED_SHIBATA -> "Shibata noise shaping"
        Dither.TYPE_SHAPED_SHIBATA_LOW -> "low Shibata noise shaping"
        Dither.TYPE_SHAPED_SHIBATA_HIGH -> "high Shibata noise shaping"
        else -> "triangular (TPDF)"
    }

    /**
     * What Audio Info says about dither for an output. [streamBits]: the integer depth the output
     * really takes (16/24/32), 0 for float, -1 when unknown. [type]: what was handed to the
     * output ([OFF] for none). [offReason]: why it is off when the user has it on ("DoP",
     * "bit-perfect"), or null.
     */
    fun label(streamBits: Int, type: Int, sampleRate: Int, offReason: String? = null): String = when {
        streamBits < 0 -> ""
        streamBits == 0 -> "dither: none by MadMax (float goes to Android, which converts it)"
        streamBits == 32 -> "dither: not needed (32-bit holds every float sample exactly)"
        type == OFF && offReason != null -> "dither: off ($offReason)"
        type == OFF -> "dither: off"
        else -> {
            val used = Dither.effectiveType(type, sampleRate)
            val name = typeName(used)
            val khz = if (sampleRate % 1000 == 0) "${sampleRate / 1000}" else "${sampleRate / 1000.0}"
            val fallback = if (used != type) " (${typeName(type)} isn't designed for $khz kHz)" else ""
            "dither: $name at $streamBits bits$fallback"
        }
    }
}
