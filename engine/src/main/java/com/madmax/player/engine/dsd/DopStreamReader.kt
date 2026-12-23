package com.madmax.player.engine.dsd

/**
 * Turns the raw sound data of a DSF or DSDIFF file into DoP: 24-bit little-endian PCM at
 * [DsdStreamInfo.dopPcmRate], one read unit at a time. No Android code, so it is unit-tested.
 *
 * The caller reads [unitBytes] bytes of sound data (fewer only at the end of the file), hands them
 * to [pack], and writes the result out. Units start on [seekPosition] boundaries, so a seek can
 * land on any of them and the output stays aligned.
 */
class DopStreamReader(val info: DsdStreamInfo) {

    private val channels = info.channels
    private val packer = DopPacker(channels)

    /** True for DSF: sound data comes in per-channel blocks that must be interleaved first. */
    private val blockInterleaved = info.blockSizePerChannel > 1

    /** Bytes of sound data in one read unit: one DSF block group, or [DFF_UNIT_FRAMES] DoP frames. */
    val unitBytes: Int =
        if (blockInterleaved) info.blockSizePerChannel * channels else DFF_UNIT_FRAMES * 2 * channels

    /** Bytes of real DSD per channel (DSF pads the last block group with zeros). */
    private val validBytesPerChannel: Long =
        if (blockInterleaved) (info.samplesPerChannel + 7) / 8 else info.dataLength / channels

    /** DSD sample frames (one bit per channel) represented by one read unit. */
    private val samplesPerUnit: Long = unitBytes.toLong() / channels * 8

    private val interleaved = ByteArray(unitBytes)

    /** Most PCM bytes one [pack] call can produce. */
    val maxOutputBytes: Int = unitBytes / (2 * channels) * channels * 3

    /** Total sound data bytes to read, padding included. */
    val dataBytes: Long =
        if (blockInterleaved) {
            val groups = (validBytesPerChannel + info.blockSizePerChannel - 1) / info.blockSizePerChannel
            minOf(info.dataLength, groups * unitBytes)
        } else {
            info.dataLength - info.dataLength % (2L * channels)
        }

    val durationUs: Long get() = info.samplesPerChannel * 1_000_000L / info.dsdRate

    /** Presentation time of the unit that starts at [dataPosition] (bytes into the sound data). */
    fun timeUsAt(dataPosition: Long): Long = dataPosition / unitBytes * samplesPerUnit * 1_000_000L / info.dsdRate

    /** Start (bytes into the sound data) of the unit that holds [timeUs]. */
    fun seekPosition(timeUs: Long): Long {
        if (timeUs <= 0) return 0L
        val unit = timeUs * info.dsdRate / 1_000_000L / samplesPerUnit
        val last = maxOf(0L, (dataBytes - 1) / unitBytes)
        return minOf(unit, last) * unitBytes
    }

    /** Restarts the marker sequence; call after every seek. */
    fun reset() = packer.reset()

    /**
     * Packs the unit that starts at [dataPosition]. [raw] holds [length] bytes of it (a full unit
     * except at the end of the file). Writes LE 24-bit DoP samples to [out].
     *
     * @return bytes written to [out]; 0 when the unit holds no complete DoP frame.
     */
    fun pack(raw: ByteArray, length: Int, dataPosition: Long, out: ByteArray): Int {
        val frames: Int
        val source: ByteArray
        if (blockInterleaved) {
            if (length < unitBytes) return 0 // DSF always stores whole block groups
            val block = info.blockSizePerChannel
            val firstByte = dataPosition / unitBytes * block
            val valid = (validBytesPerChannel - firstByte).coerceIn(0, block.toLong()).toInt()
            DsdFormat.interleaveDsfBlocks(raw, channels, block, info.lsbFirst, interleaved)
            frames = valid / 2
            source = interleaved
        } else {
            frames = length / (2 * channels)
            source = raw
        }
        if (frames <= 0) return 0
        packer.packLe24(source, 0, frames, out)
        return frames * channels * 3
    }

    companion object {
        /** DoP frames per DSDIFF read unit (about 12 ms at DSD64). */
        const val DFF_UNIT_FRAMES = 2048
    }
}
