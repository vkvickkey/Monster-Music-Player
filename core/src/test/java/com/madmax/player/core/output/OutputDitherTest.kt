package com.madmax.player.core.output

import com.madmax.player.core.dsp.Dither
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputDitherTest {

    @Test
    fun `only 16 and 24-bit integer streams are dithered`() {
        assertEquals(16, OutputDither.bitsFor(16))
        assertEquals(24, OutputDither.bitsFor(24))
        assertEquals(0, OutputDither.bitsFor(32))
        assertEquals(0, OutputDither.bitsFor(0))   // float
        assertEquals(0, OutputDither.bitsFor(-1))  // unknown
    }

    @Test
    fun `dither is never handed to DoP or bit-perfect audio`() {
        val t = Dither.TYPE_SHAPED_SHIBATA
        assertEquals(t, OutputDither.typeFor(enabled = true, userType = t, dop = false, bitPerfect = false))
        assertEquals(OutputDither.OFF, OutputDither.typeFor(enabled = true, userType = t, dop = true, bitPerfect = false))
        assertEquals(OutputDither.OFF, OutputDither.typeFor(enabled = true, userType = t, dop = false, bitPerfect = true))
        assertEquals(OutputDither.OFF, OutputDither.typeFor(enabled = false, userType = t, dop = false, bitPerfect = false))
    }

    @Test
    fun `an unknown stored type falls back to triangular`() {
        assertEquals(Dither.TYPE_TRIANGULAR, OutputDither.typeFor(true, 42, dop = false, bitPerfect = false))
    }

    @Test
    fun `USB depth follows the slot and the DAC's resolution`() {
        assertEquals(16, OutputDither.usbDepth(2, 16))
        assertEquals(24, OutputDither.usbDepth(3, 24))
        assertEquals(24, OutputDither.usbDepth(4, 24)) // 24-bit DAC in 32-bit slots
        assertEquals(32, OutputDither.usbDepth(4, 32))
        assertEquals(32, OutputDither.usbDepth(4, 0))  // resolution not reported: full slot
    }

    @Test
    fun `Audio Info says what really happens`() {
        assertEquals("dither: triangular (TPDF) at 16 bits",
                OutputDither.label(16, Dither.TYPE_TRIANGULAR, 48_000))
        assertTrue(OutputDither.label(0, Dither.TYPE_TRIANGULAR, 48_000).contains("float goes to Android"))
        assertTrue(OutputDither.label(32, Dither.TYPE_TRIANGULAR, 48_000).contains("not needed"))
        assertEquals("dither: off (DoP / DSD)", OutputDither.label(24, OutputDither.OFF, 48_000, "DoP / DSD"))
        assertEquals("dither: off", OutputDither.label(24, OutputDither.OFF, 48_000))
        assertEquals("", OutputDither.label(-1, Dither.TYPE_TRIANGULAR, 48_000))
    }

    @Test
    fun `a shaped type that doesn't fit the rate is reported as the fallback`() {
        val label = OutputDither.label(24, Dither.TYPE_SHAPED_SHIBATA_HIGH, 96_000)
        assertEquals("dither: triangular (TPDF) at 24 bits (high Shibata noise shaping isn't designed for 96 kHz)", label)
        assertEquals("dither: Shibata noise shaping at 16 bits",
                OutputDither.label(16, Dither.TYPE_SHAPED_SHIBATA, 44_100))
    }
}
