package com.madmax.player.core.output

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class OutputPcmFormatTest {

    @Test
    fun choicesAndNames() {
        assertEquals(listOf(0, 16, 24, 32), OutputPcmFormat.CHOICES.toList())
        assertEquals("32-bit float", OutputPcmFormat.label(OutputPcmFormat.FLOAT))
        assertEquals("24-bit integer", OutputPcmFormat.label(24))
        assertEquals(OutputPcmFormat.FLOAT, OutputPcmFormat.fromStored(7))
        assertEquals(24, OutputPcmFormat.fromStored(24))
    }

    @Test
    fun streamLabelSaysWhenThePhoneRefusedTheFormat() {
        assertEquals("24-bit integer", OutputPcmFormat.streamLabel(actual = 24, requested = 24))
        assertEquals("32-bit float (24-bit integer not accepted)",
                OutputPcmFormat.streamLabel(actual = 0, requested = 24))
        assertEquals("32-bit float", OutputPcmFormat.streamLabel(actual = 0, requested = 0))
        assertEquals("16-bit integer (32-bit float not accepted)",
                OutputPcmFormat.streamLabel(actual = 16, requested = 0))
        assertEquals("", OutputPcmFormat.streamLabel(actual = -1, requested = 24))
    }

    @Test
    fun floatTo24BitIsExactAndClamped() {
        assertEquals(8_388_607, OutputPcmFormat.toInt24(1.0f))
        assertEquals(-8_388_608, OutputPcmFormat.toInt24(-1.0f))
        assertEquals(4_194_304, OutputPcmFormat.toInt24(0.5f))
        assertEquals(0, OutputPcmFormat.toInt24(0f))
        assertEquals(8_388_607, OutputPcmFormat.toInt24(1.7f))
        assertEquals(-8_388_608, OutputPcmFormat.toInt24(-3f))
    }

    @Test
    fun negativeHalvesRoundAwayFromZeroLikeC() {
        assertEquals(-1, OutputPcmFormat.toInt24(-1f / 16_777_216f))
        assertEquals(1, OutputPcmFormat.toInt24(1f / 16_777_216f))
    }

    @Test
    fun onlyAChosen16BitNativeStreamDithersInsteadOfTheDsp() {
        assertEquals(true, OutputPcmFormat.outputDithers(nativeSink = true, format = 16))
        assertEquals(false, OutputPcmFormat.outputDithers(nativeSink = false, format = 16))
        assertEquals(false, OutputPcmFormat.outputDithers(nativeSink = true, format = 24))
        assertEquals(false, OutputPcmFormat.outputDithers(nativeSink = true, format = 0))
    }

    @Test
    fun floatTo32BitIsClamped() {
        assertEquals(Int.MAX_VALUE, OutputPcmFormat.toInt32(1.0f))
        assertEquals(Int.MIN_VALUE, OutputPcmFormat.toInt32(-1.0f))
        assertEquals(1_073_741_824, OutputPcmFormat.toInt32(0.5f))
        assertEquals(Int.MAX_VALUE, OutputPcmFormat.toInt32(2f))
    }

    @Test
    fun twentyFourBitIsPackedLittleEndianInThreeBytes() {
        assertArrayEquals(byteArrayOf(0x00, 0x00, 0x40), OutputPcmFormat.pack24(4_194_304))
        assertArrayEquals(byteArrayOf(0x00, 0x00, 0x80.toByte()), OutputPcmFormat.pack24(-8_388_608))
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0x7F), OutputPcmFormat.pack24(8_388_607))
    }
}
