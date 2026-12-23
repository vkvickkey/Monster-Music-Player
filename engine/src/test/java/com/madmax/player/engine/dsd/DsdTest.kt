package com.madmax.player.engine.dsd

import com.madmax.player.engine.output.PcmQuantizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class DsdTest {

    // ---- DoP ------------------------------------------------------------------------------- //

    @Test
    fun markersAlternatePerFrameAndMatchAcrossChannels() {
        val packer = DopPacker(2)
        val dsd = ByteArray(8 * 2 * 2) { 0x69 }
        val out = IntArray(8 * 2)
        packer.pack(dsd, 0, 8, out)
        for (f in 0 until 8) {
            val expected = if (f % 2 == 0) DopPacker.MARKER_A else DopPacker.MARKER_B
            assertEquals("frame $f left", expected, (out[f * 2] shr 16) and 0xFF)
            assertEquals("frame $f right", expected, (out[f * 2 + 1] shr 16) and 0xFF)
        }
    }

    @Test
    fun markerSequenceContinuesAcrossCallsUntilReset() {
        val packer = DopPacker(1)
        val dsd = ByteArray(2) { 0x69 }
        val out = IntArray(1)
        val seen = (0 until 4).map { packer.pack(dsd, 0, 1, out); (out[0] shr 16) and 0xFF }
        assertEquals(listOf(0x05, 0xFA, 0x05, 0xFA), seen)
        packer.pack(dsd, 0, 1, out)
        packer.reset()
        packer.pack(dsd, 0, 1, out)
        assertEquals(0x05, (out[0] shr 16) and 0xFF)
    }

    @Test
    fun olderByteGoesInTheMiddleAndNewerInTheLowByte() {
        val packer = DopPacker(2)
        // byte-frame 0: L=0x12 R=0x34, byte-frame 1: L=0x56 R=0x78
        val dsd = byteArrayOf(0x12, 0x34, 0x56, 0x78)
        val out = IntArray(2)
        packer.pack(dsd, 0, 1, out)
        assertEquals(0x051256, out[0])
        assertEquals(0x053478, out[1])
    }

    @Test
    fun markerFaIsANegative24BitSample() {
        val packer = DopPacker(1)
        val dsd = byteArrayOf(0x00, 0x00, 0x00, 0x00)
        val out = IntArray(2)
        packer.pack(dsd, 0, 2, out)
        assertEquals(0x050000, out[0])
        assertEquals(0xFA0000 - 0x1000000, out[1])
        assertTrue(DopPacker.hasMarker(out[0]) && DopPacker.hasMarker(out[1]))
    }

    @Test
    fun dopSurvivesTheFloatMixerPathBitExactly() {
        // DoP → float (what the mixer carries) → the USB driver's exact 24-bit conversion.
        val packer = DopPacker(2)
        val frames = 4096
        val dsd = ByteArray(frames * 4) { (it * 37 + 11).toByte() }
        val ints = IntArray(frames * 2)
        val floats = FloatArray(frames * 2)
        packer.pack(dsd, 0, frames, ints)
        packer.reset()
        packer.packFloat(dsd, 0, frames, floats)
        for (i in ints.indices) assertEquals("sample $i", ints[i], PcmQuantizer.toInt24(floats[i]))
    }

    @Test
    fun packLe24WritesLittleEndianBytes() {
        val packer = DopPacker(1)
        val out = ByteArray(3)
        packer.packLe24(byteArrayOf(0x12, 0x34), 0, 1, out)
        assertEquals(listOf(0x34, 0x12, 0x05), out.map { it.toInt() and 0xFF })
    }

    // ---- DSF ------------------------------------------------------------------------------- //

    private fun dsfHeader(rate: Int, channels: Int, bitsPerSample: Int, samples: Long, dataBytes: Long): ByteArray {
        val b = ByteBuffer.allocate(92).order(ByteOrder.LITTLE_ENDIAN)
        b.put("DSD ".toByteArray()); b.putLong(28); b.putLong(92 + dataBytes); b.putLong(0)
        b.put("fmt ".toByteArray()); b.putLong(52); b.putInt(1); b.putInt(0); b.putInt(2)
        b.putInt(channels); b.putInt(rate); b.putInt(bitsPerSample); b.putLong(samples); b.putInt(4096); b.putInt(0)
        b.put("data".toByteArray()); b.putLong(12 + dataBytes)
        return b.array()
    }

    @Test
    fun parsesDsfHeader() {
        val info = DsdFormat.parseDsf(dsfHeader(2_822_400, 2, 1, 2_822_400L * 3, 4096L * 2 * 2100))
        assertEquals("DSF", info.container)
        assertEquals(2_822_400, info.dsdRate)
        assertEquals("DSD64", info.rateName)
        assertEquals(176_400, info.dopPcmRate)
        assertEquals(2, info.channels)
        assertEquals(92L, info.dataOffset)
        assertEquals(4096L * 2 * 2100, info.dataLength)
        assertEquals(4096, info.blockSizePerChannel)
        assertTrue(info.lsbFirst)
        assertEquals(3000L, info.durationMs)
    }

    @Test
    fun dsd128MapsTo352k8() {
        val info = DsdFormat.parseDsf(dsfHeader(5_644_800, 2, 8, 0, 0))
        assertEquals("DSD128", info.rateName)
        assertEquals(352_800, info.dopPcmRate)
        assertEquals(false, info.lsbFirst)
    }

    @Test
    fun rejectsNonDsfAndOddRates() {
        val bad = dsfHeader(2_822_400, 2, 1, 0, 0).also { it[0] = 'X'.code.toByte() }
        assertThrows { DsdFormat.parseDsf(bad) }
        assertThrows { DsdFormat.parseDsf(dsfHeader(44_100, 2, 1, 0, 0)) }
    }

    @Test
    fun interleavesDsfBlocksAndReversesBitOrder() {
        val block = 4
        // left block: 0x01 0x02 0x03 0x04, right block: 0x80 0x40 0x20 0x10 (LSB-first)
        val group = byteArrayOf(0x01, 0x02, 0x03, 0x04, 0x80.toByte(), 0x40, 0x20, 0x10)
        val out = ByteArray(8)
        DsdFormat.interleaveDsfBlocks(group, 2, block, lsbFirst = true, out = out)
        assertEquals(
                listOf(0x80, 0x01, 0x40, 0x02, 0xC0, 0x04, 0x20, 0x08),
                out.map { it.toInt() and 0xFF })
    }

    @Test
    fun reverseBitsIsAnInvolution() {
        for (i in 0..255) {
            val b = i.toByte()
            assertEquals(b, DsdFormat.reverseBits(DsdFormat.reverseBits(b)))
        }
        assertEquals(0x96.toByte(), DsdFormat.reverseBits(0x69))
    }

    // ---- DSDIFF ---------------------------------------------------------------------------- //

    private fun dffHeader(rate: Int, channels: Int, dataBytes: Long, compression: String = "DSD "): ByteArray {
        val b = ByteBuffer.allocate(256).order(ByteOrder.BIG_ENDIAN)
        b.put("FRM8".toByteArray()); b.putLong(0); b.put("DSD ".toByteArray())
        b.put("FVER".toByteArray()); b.putLong(4); b.putInt(0x01050000)
        val chnlSize = 2 + 4 * channels
        val propSize = 4 + (12 + 4) + (12 + chnlSize) + (12 + 4 + 14)
        b.put("PROP".toByteArray()); b.putLong(propSize.toLong()); b.put("SND ".toByteArray())
        b.put("FS  ".toByteArray()); b.putLong(4); b.putInt(rate)
        b.put("CHNL".toByteArray()); b.putLong(chnlSize.toLong()); b.putShort(channels.toShort())
        repeat(channels) { b.put(if (it == 0) "SLFT".toByteArray() else "SRGT".toByteArray()) }
        b.put("CMPR".toByteArray()); b.putLong(18); b.put(compression.toByteArray())
        b.put(13); b.put("not compressed".toByteArray(), 0, 13)
        b.put("DSD ".toByteArray()); b.putLong(dataBytes)
        return b.array().copyOf(b.position())
    }

    @Test
    fun parsesDffHeader() {
        val header = dffHeader(2_822_400, 2, 2_822_400L / 8 * 2 * 5)
        val info = DsdFormat.parseDff(header)
        assertEquals("DFF", info.container)
        assertEquals(2_822_400, info.dsdRate)
        assertEquals(2, info.channels)
        assertEquals(header.size.toLong(), info.dataOffset)
        assertEquals(1, info.blockSizePerChannel)
        assertEquals(false, info.lsbFirst)
        assertEquals(5000L, info.durationMs)
    }

    @Test
    fun rejectsCompressedDff() {
        assertThrows { DsdFormat.parseDff(dffHeader(2_822_400, 2, 0, compression = "DST ")) }
    }

    private fun assertThrows(block: () -> Unit) {
        val threw = try {
            block(); false
        } catch (e: DsdFormat.DsdFormatException) {
            true
        }
        assertTrue("expected DsdFormatException", threw)
    }
}
