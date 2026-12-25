package com.madmax.player.engine.output

import org.junit.Assert.assertEquals
import org.junit.Test

class PcmQuantizerTest {

    @Test
    fun every16BitSampleRoundTripsExactly() {
        for (s in -32768..32767) {
            val decoded = s / 32768f
            assertEquals("16-bit sample $s", s, PcmQuantizer.toInt16(decoded))
        }
    }

    @Test
    fun sixteenBitPadsLosslesslyInto24And32() {
        for (s in -32768..32767) {
            val decoded = s / 32768f
            assertEquals("16→24 sample $s", s * 256, PcmQuantizer.toInt24(decoded))
            assertEquals("16→32 sample $s", s * 65536, PcmQuantizer.toInt32(decoded))
        }
    }

    @Test
    fun every24BitSampleRoundTripsExactly() {
        var s = -8388608
        while (s <= 8388607) {
            val decoded = (s / 8388608.0).toFloat()
            assertEquals("24-bit sample $s", s, PcmQuantizer.toInt24(decoded))
            s += 1
        }
    }

    @Test
    fun fullScaleAndOverloadsClampWithoutWrapping() {
        assertEquals(32767, PcmQuantizer.toInt16(1.0f))
        assertEquals(-32768, PcmQuantizer.toInt16(-1.0f))
        assertEquals(32767, PcmQuantizer.toInt16(3.5f))
        assertEquals(8388607, PcmQuantizer.toInt24(1.0f))
        assertEquals(-8388608, PcmQuantizer.toInt24(-2.0f))
        assertEquals(Int.MAX_VALUE, PcmQuantizer.toInt32(1.0f))
        assertEquals(Int.MIN_VALUE, PcmQuantizer.toInt32(-1.0f))
        assertEquals(Int.MAX_VALUE, PcmQuantizer.toInt32(1.5f))
    }

    @Test
    fun truncatingFormulaIsNotBitPerfect() {
        // The formula the USB driver used before: f * 32767, truncated toward zero.
        val oldWay = { f: Float -> (f * 32767f).toInt() }
        val wrong = (-32768..32767).count { oldWay(it / 32768f) != it }
        assertEquals(true, wrong > 30000)
    }

    @Test
    fun usbSlotsTakeTheDacsRealDepth() {
        val x = 0.123456789f
        assertEquals(PcmQuantizer.toInt16(x), PcmQuantizer.usbSlotValue(x, 2, 16))
        assertEquals(PcmQuantizer.toInt24(x), PcmQuantizer.usbSlotValue(x, 3, 24))
        // A 24-bit DAC in 4-byte slots: rounded at 24 bits, then shifted into the top 3 bytes,
        // so the low byte the DAC ignores is zero.
        val packed = PcmQuantizer.usbSlotValue(x, 4, 24)
        assertEquals(PcmQuantizer.toInt24(x) shl 8, packed)
        assertEquals(0, packed and 0xFF)
        assertEquals(PcmQuantizer.toInt32(x), PcmQuantizer.usbSlotValue(x, 4, 32))
        // Full scale stays in range after the shift.
        assertEquals(8388607 shl 8, PcmQuantizer.usbSlotValue(1f, 4, 24))
        assertEquals(-8388608 shl 8, PcmQuantizer.usbSlotValue(-1.5f, 4, 24))
    }
}
