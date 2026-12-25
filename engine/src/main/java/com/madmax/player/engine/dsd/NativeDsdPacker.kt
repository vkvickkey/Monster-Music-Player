package com.madmax.player.engine.dsd

/**
 * Kotlin mirror of `UsbIsoStream::packNativeDsd` (jni/usb_driver/usb_iso_stream.cpp), which runs
 * on the USB thread in native DSD mode; this copy is unit-tested. Keep the two in step.
 *
 * Every two DoP frames become one native DSD frame: per channel a 32-bit word of 32 DSD bits,
 * big-endian, oldest bit first (DSD_U32_BE), made of the 16 DSD bits of the first DoP sample
 * then the 16 of the second. A sample without a valid DoP marker becomes DSD silence, so nothing
 * but DSD ever reaches the DAC's raw DSD input.
 */
object NativeDsdPacker {

    /** DSD silence byte (four ones, four zeros). */
    const val IDLE = 0x69

    private const val SCALE_24 = 8_388_608.0

    /**
     * Packs [words] native frames from `2 * words` DoP frames of [dop] (interleaved [channels]).
     * Writes `words * channels * 4` bytes to [out] and returns that count.
     */
    fun pack(dop: FloatArray, words: Int, channels: Int, out: ByteArray): Int {
        var o = 0
        for (f in 0 until words) {
            val first = 2 * f * channels
            val second = first + channels
            for (c in 0 until channels) {
                for (base in intArrayOf(first, second)) {
                    val x = dop[base + c].toDouble()
                    val s24 = Math.round(x * SCALE_24).toInt()
                    val marker = (s24 shr 16) and 0xFF
                    val valid = x.isFinite() && (marker == DopPacker.MARKER_A || marker == DopPacker.MARKER_B)
                    out[o++] = (if (valid) (s24 shr 8) and 0xFF else IDLE).toByte()
                    out[o++] = (if (valid) s24 and 0xFF else IDLE).toByte()
                }
            }
        }
        return o
    }
}
