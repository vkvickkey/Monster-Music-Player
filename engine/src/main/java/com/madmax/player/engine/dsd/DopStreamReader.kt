package com.madmax.player.engine.dsd

/**
 * Turns the raw sound data of a DSF or DSDIFF file into DoP: 24-bit little-endian PCM at
 * [DsdStreamInfo.dopPcmRate], one read unit at a time (see [DsdUnitReader]).
 */
class DopStreamReader(info: DsdStreamInfo) : DsdUnitReader(info) {

    private val packer = DopPacker(channels)

    override val maxOutputBytes: Int = unitBytes / (2 * channels) * channels * 3

    /** Restarts the marker sequence; call after every seek. */
    override fun reset() = packer.reset()

    override fun packFrames(source: ByteArray, byteFrames: Int, out: ByteArray): Int {
        val frames = byteFrames / 2 // one DoP frame carries 2 bytes per channel
        if (frames <= 0) return 0
        packer.packLe24(source, 0, frames, out)
        return frames * channels * 3
    }

    companion object {
        /** DoP frames per DSDIFF read unit (about 12 ms at DSD64). */
        const val DFF_UNIT_FRAMES = DsdUnitReader.DFF_UNIT_FRAMES
    }
}
