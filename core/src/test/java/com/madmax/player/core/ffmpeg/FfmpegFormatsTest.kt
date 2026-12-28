package com.madmax.player.core.ffmpeg

import com.madmax.player.core.ffmpeg.FfmpegFormats.Container
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FfmpegFormatsTest {

    private fun header(text: String, size: Int = FfmpegFormats.HEADER_BYTES): ByteArray {
        val b = ByteArray(size)
        text.forEachIndexed { i, c -> b[i] = c.code.toByte() }
        return b
    }

    @Test
    fun detectsEachContainer() {
        assertEquals(Container.APE, FfmpegFormats.detect(header("MAC ")))
        assertEquals(Container.TAK, FfmpegFormats.detect(header("tBaK")))
        assertEquals(Container.WAVPACK, FfmpegFormats.detect(header("wvpk")))
        assertEquals(Container.MUSEPACK_SV8, FfmpegFormats.detect(header("MPCK")))
        assertEquals(Container.MUSEPACK_SV7, FfmpegFormats.detect(header("MP+\u0007")))
        assertEquals(Container.TTA, FfmpegFormats.detect(header("TTA1")))
        assertEquals(Container.DSF, FfmpegFormats.detect(header("DSD ")))
        val dff = header("FRM8")
        "DSD ".forEachIndexed { i, c -> dff[12 + i] = c.code.toByte() }
        assertEquals(Container.DSDIFF, FfmpegFormats.detect(dff))
        val asf = byteArrayOf(0x30, 0x26, 0xB2.toByte(), 0x75, 0x8E.toByte(), 0x66, 0xCF.toByte(), 0x11,
                0xA6.toByte(), 0xD9.toByte(), 0x00, 0xAA.toByte(), 0x00, 0x62, 0xCE.toByte(), 0x6C)
        assertEquals(Container.ASF, FfmpegFormats.detect(asf))
    }

    @Test
    fun leavesMedia3FormatsAlone() {
        assertNull(FfmpegFormats.detect(header("fLaC")))
        assertNull(FfmpegFormats.detect(header("OggS")))
        assertNull(FfmpegFormats.detect(header("RIFF")))
        assertNull(FfmpegFormats.detect(header("ID3\u0004")))
        val mp3 = ByteArray(16); mp3[0] = 0xFF.toByte(); mp3[1] = 0xFB.toByte()
        assertNull(FfmpegFormats.detect(mp3))
        // FRM8 that is not DSD (e.g. a non-audio IFF variant)
        assertNull(FfmpegFormats.detect(header("FRM8")))
    }

    @Test
    fun id3v2Size() {
        assertEquals(0, FfmpegFormats.id3v2Size(header("MAC ")))
        // size bytes 00 00 02 01 = (2 << 7) | 1 = 257
        val tag = header("ID3"); tag[3] = 4; tag[8] = 2; tag[9] = 1
        assertEquals(10 + 257, FfmpegFormats.id3v2Size(tag))
        tag[5] = 0x10 // footer present
        assertEquals(10 + 257 + 10, FfmpegFormats.id3v2Size(tag))
        tag[6] = 0x80.toByte() // not syncsafe
        assertEquals(-1, FfmpegFormats.id3v2Size(tag))
    }

    @Test
    fun extensions() {
        assertTrue(FfmpegFormats.hasExtension("Album/01 Track.APE"))
        assertTrue(FfmpegFormats.hasExtension("primary:Music/a.b/song.wv"))
        assertTrue(FfmpegFormats.hasExtension("x.dsf"))
        assertTrue(FfmpegFormats.hasExtension("x.mp+"))
        assertFalse(FfmpegFormats.hasExtension("song.flac"))
        assertFalse(FfmpegFormats.hasExtension("folder.ape/song"))
        assertFalse(FfmpegFormats.hasExtension("noextension"))
        assertFalse(FfmpegFormats.hasExtension("trailingdot."))
        assertFalse(FfmpegFormats.hasExtension(null))
    }

    @Test
    fun containerMimeTypes() {
        assertEquals("audio/x-ape", FfmpegFormats.mimeTypeForDemuxer("ape"))
        assertEquals("audio/x-musepack", FfmpegFormats.mimeTypeForDemuxer("mpc8"))
        assertEquals("audio/x-dff", FfmpegFormats.mimeTypeForDemuxer("iff"))
        assertNull(FfmpegFormats.mimeTypeForDemuxer("mp3"))
    }

    @Test
    fun bytePositionEstimate() {
        assertEquals(0L, FfmpegFormats.estimateBytePosition(0, 1_000_000, 1000))
        assertEquals(500L, FfmpegFormats.estimateBytePosition(500_000, 1_000_000, 1000))
        assertEquals(999L, FfmpegFormats.estimateBytePosition(5_000_000, 1_000_000, 1000))
        assertEquals(0L, FfmpegFormats.estimateBytePosition(-5, 1_000_000, 1000))
        assertEquals(0L, FfmpegFormats.estimateBytePosition(500_000, 0, 1000))
        assertEquals(0L, FfmpegFormats.estimateBytePosition(500_000, 1_000_000, 0))
    }

    @Test
    fun averageBitrateEstimate() {
        // 10 MB over 100 s = 800_000 bps (800 kbps)
        assertEquals(800_000, FfmpegFormats.estimateAverageBitrateBps(10_000_000L, 100_000_000L))
        // Missing / non-positive values return -1
        assertEquals(-1, FfmpegFormats.estimateAverageBitrateBps(0L, 1_000_000L))
        assertEquals(-1, FfmpegFormats.estimateAverageBitrateBps(1000L, 0L))
        assertEquals(-1, FfmpegFormats.estimateAverageBitrateBps(-100L, 1_000_000L))
        assertEquals(-1, FfmpegFormats.estimateAverageBitrateBps(1000L, -100L))
    }
}
