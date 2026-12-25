package com.madmax.player.engine.dsd

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Turns the raw sound data of a DSF or DSDIFF file into float PCM (little-endian) at
 * [outputRate] with MadMax's own converter, [DsdBitDecoder], one read unit at a time (see
 * [DsdUnitReader]).
 */
class DsdPcmStreamReader(info: DsdStreamInfo, targetRate: Int) : DsdUnitReader(info) {

    val outputRate: Int = DsdBitDecoder.outputRateFor(info.dsdRate, targetRate)

    val decoder = DsdBitDecoder(channels, info.dsdRate, outputRate)

    override val maxOutputBytes: Int = decoder.maxOutputFrames(unitBytes / channels) * channels * 4

    private val floats = FloatArray(maxOutputBytes / 4)

    override fun reset() = decoder.reset()

    override fun packFrames(source: ByteArray, byteFrames: Int, out: ByteArray): Int {
        val frames = decoder.process(source, 0, byteFrames, floats)
        val n = frames * channels
        ByteBuffer.wrap(out, 0, n * 4).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().put(floats, 0, n)
        return n * 4
    }
}
