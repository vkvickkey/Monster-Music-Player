package com.madmax.player.engine.dsd

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Stream layout of a DSD file, read from its header.
 *
 * @param dsdRate       1-bit sample rate in Hz (2,822,400 for DSD64).
 * @param channels      Channel count.
 * @param samplesPerChannel Number of 1-bit samples per channel (0 when the header does not say).
 * @param dataOffset    File offset of the first audio byte.
 * @param dataLength    Number of audio bytes.
 * @param blockSizePerChannel Bytes of one channel before the next channel starts: 4096 in DSF
 *                      (block-interleaved), 1 in DSDIFF (byte-interleaved).
 * @param lsbFirst      True when the first sample of each byte is in its least significant bit
 *                      (DSF with 1 bit per sample). DoP needs MSB first.
 */
data class DsdStreamInfo(
        val container: String,
        val dsdRate: Int,
        val channels: Int,
        val samplesPerChannel: Long,
        val dataOffset: Long,
        val dataLength: Long,
        val blockSizePerChannel: Int,
        val lsbFirst: Boolean
) {
    /** "DSD64", "DSD128", ... from the 44.1 kHz family, or "DSD" with the rate otherwise. */
    val rateName: String
        get() = if (dsdRate % 44_100 == 0) "DSD${dsdRate / 44_100}" else "DSD ${dsdRate} Hz"

    /** PCM frame rate DoP needs for this stream: 16 DSD bits per 24-bit frame. */
    val dopPcmRate: Int get() = dsdRate / DopPacker.DSD_BITS_PER_FRAME

    val durationMs: Long get() = if (dsdRate > 0) samplesPerChannel * 1000L / dsdRate else 0L
}

/**
 * Reads the headers of DSF (Sony DSD Stream File) and DSDIFF (`.dff`, uncompressed DSD only)
 * files. Written from the published format specifications.
 */
object DsdFormat {

    class DsdFormatException(message: String) : Exception(message)

    private const val DSF_BLOCK_SIZE = 4096

    /** Parses a DSF header. [header] must hold at least the first 92 bytes of the file. */
    fun parseDsf(header: ByteArray): DsdStreamInfo {
        val b = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        if (header.size < 92) throw DsdFormatException("DSF header too short")
        if (fourCc(b, 0) != "DSD ") throw DsdFormatException("Not a DSF file")
        val dsdChunkSize = b.getLong(4)
        val fmt = dsdChunkSize.toInt()
        if (fmt < 28 || fmt + 52 > header.size) throw DsdFormatException("Bad DSD chunk size $dsdChunkSize")
        if (fourCc(b, fmt) != "fmt ") throw DsdFormatException("Missing fmt chunk")
        val fmtSize = b.getLong(fmt + 4)
        val formatId = b.getInt(fmt + 16)
        if (formatId != 0) throw DsdFormatException("Unsupported DSF format id $formatId")
        val channels = b.getInt(fmt + 24)
        val rate = b.getInt(fmt + 28)
        val bitsPerSample = b.getInt(fmt + 32)
        val sampleCount = b.getLong(fmt + 36)
        val blockSize = b.getInt(fmt + 44)
        if (bitsPerSample != 1 && bitsPerSample != 8) throw DsdFormatException("Bad bits per sample $bitsPerSample")
        if (channels !in 1..6) throw DsdFormatException("Bad channel count $channels")
        if (blockSize != DSF_BLOCK_SIZE) throw DsdFormatException("Unexpected block size $blockSize")
        checkRate(rate)

        val data = fmt + fmtSize.toInt()
        if (data + 12 > header.size) throw DsdFormatException("Header ends before the data chunk")
        if (fourCc(b, data) != "data") throw DsdFormatException("Missing data chunk")
        val dataChunkSize = b.getLong(data + 4)
        return DsdStreamInfo(
                container = "DSF",
                dsdRate = rate,
                channels = channels,
                samplesPerChannel = sampleCount,
                dataOffset = data + 12L,
                dataLength = dataChunkSize - 12L,
                blockSizePerChannel = blockSize,
                lsbFirst = bitsPerSample == 1
        )
    }

    /**
     * Parses a DSDIFF header. [header] must reach the start of the `DSD ` sound data chunk
     * (a few hundred bytes is normally enough; ID3 or comment chunks before it need more).
     */
    fun parseDff(header: ByteArray): DsdStreamInfo {
        val b = ByteBuffer.wrap(header).order(ByteOrder.BIG_ENDIAN)
        if (header.size < 16 || fourCc(b, 0) != "FRM8" || fourCc(b, 12) != "DSD ") {
            throw DsdFormatException("Not a DSDIFF file")
        }
        var rate = 0
        var channels = 0
        var pos = 16
        while (pos + 12 <= header.size) {
            val id = fourCc(b, pos)
            val size = b.getLong(pos + 4)
            val body = pos + 12
            when (id) {
                "PROP" -> {
                    if (fourCc(b, body) != "SND ") throw DsdFormatException("PROP is not SND")
                    var p = body + 4
                    val end = minOf(body + size.toInt(), header.size)
                    while (p + 12 <= end) {
                        val sub = fourCc(b, p)
                        val subSize = b.getLong(p + 4).toInt()
                        val sb = p + 12
                        when (sub) {
                            "FS  " -> rate = b.getInt(sb)
                            "CHNL" -> channels = b.getShort(sb).toInt() and 0xFFFF
                            "CMPR" -> {
                                val cmp = fourCc(b, sb)
                                if (cmp != "DSD ") throw DsdFormatException("Compressed DSDIFF ($cmp) is not supported")
                            }
                        }
                        p = sb + subSize + (subSize and 1)
                    }
                }
                "DSD " -> {
                    if (channels !in 1..6) throw DsdFormatException("Bad channel count $channels")
                    checkRate(rate)
                    return DsdStreamInfo(
                            container = "DFF",
                            dsdRate = rate,
                            channels = channels,
                            samplesPerChannel = size * 8 / channels,
                            dataOffset = body.toLong(),
                            dataLength = size,
                            blockSizePerChannel = 1,
                            lsbFirst = false
                    )
                }
                "DST " -> throw DsdFormatException("DST-compressed DSDIFF is not supported")
            }
            pos = body + size.toInt() + (size.toInt() and 1)
        }
        throw DsdFormatException("No DSD data chunk in the header bytes")
    }

    /**
     * Turns one DSF block group (one [DsdStreamInfo.blockSizePerChannel]-byte block per channel,
     * channel after channel) into byte-interleaved, MSB-first frames: one byte per channel per
     * frame, which is what [DopPacker] takes.
     *
     * @return number of bytes written to [out] (`blockSize * channels`).
     */
    fun interleaveDsfBlocks(group: ByteArray, channels: Int, blockSize: Int, lsbFirst: Boolean, out: ByteArray): Int {
        val total = blockSize * channels
        require(group.size >= total && out.size >= total) { "Buffers smaller than one block group" }
        for (c in 0 until channels) {
            val base = c * blockSize
            for (i in 0 until blockSize) {
                val v = group[base + i]
                out[i * channels + c] = if (lsbFirst) reverseBits(v) else v
            }
        }
        return total
    }

    /** Mirrors the bit order of a byte (LSB-first to MSB-first). */
    fun reverseBits(v: Byte): Byte = REVERSE[v.toInt() and 0xFF]

    private val REVERSE = ByteArray(256) { i ->
        var x = i
        var r = 0
        repeat(8) {
            r = (r shl 1) or (x and 1)
            x = x shr 1
        }
        r.toByte()
    }

    private fun checkRate(rate: Int) {
        // DSD64 (2.8224 MHz) up to DSD512, 44.1 or 48 kHz families.
        val ok = (rate % 44_100 == 0 || rate % 48_000 == 0) && rate / 16 >= 88_200 && rate <= 49_152_000
        if (!ok) throw DsdFormatException("Unsupported DSD rate $rate")
    }

    private fun fourCc(b: ByteBuffer, at: Int): String {
        if (at < 0 || at + 4 > b.limit()) return ""
        val chars = CharArray(4) { (b.get(at + it).toInt() and 0xFF).toChar() }
        return String(chars)
    }
}
