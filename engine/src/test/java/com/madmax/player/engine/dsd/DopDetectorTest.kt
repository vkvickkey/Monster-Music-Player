package com.madmax.player.engine.dsd

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DopDetectorTest {

    private fun packed(frames: Int, channels: Int): IntArray {
        val dsd = ByteArray(frames * 2 * channels) { (it * 37 + 11).toByte() }
        val out = IntArray(frames * channels)
        DopPacker(channels).pack(dsd, 0, frames, out)
        return out
    }

    @Test
    fun packedDopIsRecognisedAsIntsAndAsFloats() {
        val ints = packed(64, 2)
        assertTrue(DopDetector.isDop(ints, 0, 64, 2))
        val floats = FloatArray(ints.size) { ints[it] / 8388608f }
        assertTrue(DopDetector.isDop(floats, 0, 64, 2))
        // A block that starts on the second frame (0xFA first) is still DoP.
        assertTrue(DopDetector.isDop(ints, 2, 32, 2))
    }

    @Test
    fun musicAndDamagedDopAreNot() {
        val sine = FloatArray(128) { kotlin.math.sin(it * 0.1).toFloat() * 0.5f }
        assertFalse(DopDetector.isDop(sine, 0, 64, 2))

        val ints = packed(64, 2)
        // A gain change moves samples off the 24-bit grid / breaks the markers.
        val scaled = FloatArray(ints.size) { ints[it] / 8388608f * 0.9f }
        assertFalse(DopDetector.isDop(scaled, 0, 64, 2))
        // Two frames with the same marker in a row.
        val broken = ints.copyOf()
        broken[2] = ints[0]; broken[3] = ints[1]
        assertFalse(DopDetector.isDop(broken, 0, 64, 2))
        // Too short to judge.
        assertFalse(DopDetector.isDop(ints, 0, DopDetector.MIN_FRAMES - 1, 2))
    }
}
