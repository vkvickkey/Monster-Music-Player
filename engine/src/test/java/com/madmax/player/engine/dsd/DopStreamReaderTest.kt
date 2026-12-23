package com.madmax.player.engine.dsd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DopStreamReaderTest {

    private fun le24(out: ByteArray, i: Int): Int =
        ((out[i * 3 + 2].toInt() shl 16) or ((out[i * 3 + 1].toInt() and 0xFF) shl 8) or (out[i * 3].toInt() and 0xFF))

    @Test
    fun dsfBlockGroupBecomesStereoDopWithMsbFirstBytes() {
        // 1 block group of 4096 bytes per channel, LSB-first, 10,000 samples per channel (1250 bytes).
        val info = DsdStreamInfo("DSF", 2_822_400, 2, 10_000, 92, 8192, 4096, lsbFirst = true)
        val r = DopStreamReader(info)
        assertEquals(8192, r.unitBytes)
        assertEquals(8192L, r.dataBytes)
        val raw = ByteArray(8192)
        raw[0] = 0x01; raw[1] = 0x02          // left channel, first two bytes (LSB-first)
        raw[4096] = 0x80.toByte()             // right channel, first byte
        val out = ByteArray(r.maxOutputBytes)
        val n = r.pack(raw, raw.size, 0, out)
        assertEquals(1250 / 2 * 2 * 3, n)     // 625 DoP frames, 2 channels, 3 bytes
        assertEquals(0x058040, le24(out, 0))  // marker 05, bit-reversed 0x01 → 0x80, 0x02 → 0x40
        assertEquals(0x050100, le24(out, 1) and 0xFFFFFF)
        assertTrue(DopPacker.hasMarker(le24(out, 2)))
        assertEquals(0xFA, (le24(out, 2) shr 16) and 0xFF)
        assertEquals(1250 * 8 * 1_000_000L / 2_822_400, r.durationUs)
    }

    @Test
    fun dffIsReadInWholeDopFramesAndSeeksOnUnitBoundaries() {
        val info = DsdStreamInfo("DFF", 2_822_400, 2, 2_822_400L * 10, 100, 2_822_400L * 10 * 2 / 8 + 3, 1, lsbFirst = false)
        val r = DopStreamReader(info)
        assertEquals(DopStreamReader.DFF_UNIT_FRAMES * 4, r.unitBytes)
        assertEquals(0L, r.dataBytes % 4)                       // the odd tail is dropped
        val raw = ByteArray(r.unitBytes) { 0x69 }
        val out = ByteArray(r.maxOutputBytes)
        assertEquals(DopStreamReader.DFF_UNIT_FRAMES * 2 * 3, r.pack(raw, raw.size, 0, out))
        assertEquals(0x056969, le24(out, 0))

        val pos = r.seekPosition(5_000_000L)
        assertEquals(0L, pos % r.unitBytes)
        val t = r.timeUsAt(pos)
        assertTrue(t in 4_980_000L..5_000_000L)
        assertEquals(0L, r.seekPosition(-1))
        assertTrue(r.seekPosition(Long.MAX_VALUE / 4_000_000L) < r.dataBytes)
    }
}
