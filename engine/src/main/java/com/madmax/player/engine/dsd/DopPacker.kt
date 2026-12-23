package com.madmax.player.engine.dsd

/**
 * Packs native DSD into DoP ("DSD over PCM", open standard v1.1) so a DSD-capable DAC can
 * receive it over an ordinary 24-bit PCM connection.
 *
 * Each 24-bit PCM sample carries 16 DSD bits of one channel: the marker byte in the top 8 bits,
 * then the older DSD byte, then the newer one, both most-significant-bit first. The marker is the
 * same for every channel of a frame and alternates 0x05, 0xFA, 0x05, ... from frame to frame. The
 * PCM frame rate is the DSD rate / 16 (DSD64 → 176.4 kHz, DSD128 → 352.8 kHz).
 *
 * DoP only survives a path that changes no bit: no resampling, DSP, volume or dither. A DAC that
 * does not recognise DoP plays it as loud noise, so only send it to an output known to accept it.
 */
class DopPacker(val channels: Int) {

    init {
        require(channels in 1..8) { "Unsupported channel count $channels" }
    }

    /** True when the next frame gets [MARKER_A] (0x05). */
    private var nextIsA = true

    /** Starts the marker sequence again, e.g. after a seek. */
    fun reset() {
        nextIsA = true
    }

    /**
     * Packs [frames] DoP frames. [dsd] holds byte-interleaved, MSB-first DSD (one byte per channel
     * per byte-frame, as [DsdFormat.interleaveDsfBlocks] produces): each DoP frame consumes two
     * byte-frames, so `frames * 2 * channels` bytes are read from [dsdOffset].
     *
     * Writes `frames * channels` signed 24-bit values (sign-extended to Int) to [out].
     */
    fun pack(dsd: ByteArray, dsdOffset: Int, frames: Int, out: IntArray, outOffset: Int = 0) {
        require(dsdOffset + frames * 2 * channels <= dsd.size) { "Not enough DSD bytes" }
        require(outOffset + frames * channels <= out.size) { "Output too small" }
        var src = dsdOffset
        var dst = outOffset
        for (f in 0 until frames) {
            val marker = if (nextIsA) MARKER_A else MARKER_B
            nextIsA = !nextIsA
            for (c in 0 until channels) {
                val older = dsd[src + c].toInt() and 0xFF
                val newer = dsd[src + channels + c].toInt() and 0xFF
                val word = (marker shl 16) or (older shl 8) or newer
                out[dst++] = (word shl 8) shr 8 // sign-extend 24 → 32 bits
            }
            src += 2 * channels
        }
    }

    /** Same as [pack], but as floats (`value / 2^23`), the form the mixer carries exactly. */
    fun packFloat(dsd: ByteArray, dsdOffset: Int, frames: Int, out: FloatArray, outOffset: Int = 0) {
        val tmp = IntArray(frames * channels)
        pack(dsd, dsdOffset, frames, tmp)
        for (i in tmp.indices) out[outOffset + i] = (tmp[i] / SCALE_24).toFloat()
    }

    /** Same as [pack], written as little-endian packed 24-bit bytes (3 per sample). */
    fun packLe24(dsd: ByteArray, dsdOffset: Int, frames: Int, out: ByteArray, outOffset: Int = 0) {
        val tmp = IntArray(frames * channels)
        pack(dsd, dsdOffset, frames, tmp)
        var o = outOffset
        for (v in tmp) {
            out[o++] = v.toByte()
            out[o++] = (v shr 8).toByte()
            out[o++] = (v shr 16).toByte()
        }
    }

    companion object {
        const val MARKER_A = 0x05
        const val MARKER_B = 0xFA

        /** DSD bits carried by one DoP PCM sample. */
        const val DSD_BITS_PER_FRAME = 16

        /** DSD idle pattern: equal ones and zeros, decodes to silence. */
        const val DSD_SILENCE: Byte = 0x69

        private const val SCALE_24 = 8388608.0

        /** True when [sample] (a 24-bit value) carries a DoP marker in its top byte. */
        fun hasMarker(sample: Int): Boolean {
            val top = (sample shr 16) and 0xFF
            return top == MARKER_A || top == MARKER_B
        }
    }
}
