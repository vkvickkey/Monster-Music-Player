package com.madmax.player.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class MixerFormatTest {

    @Test
    fun directOutputsGetFloatSoTwentyFourBitSurvivesTheDsp() {
        // AAudio, Oboe and OpenSL ES run MadMax's DSP on float and open a float stream.
        assertEquals(true, MixerFormat.wantsFloat(hiresOutput = false, usbDirect = false, directOutput = true))
    }

    @Test
    fun hiResAndUsbStayFloat() {
        assertEquals(true, MixerFormat.wantsFloat(hiresOutput = true, usbDirect = false, directOutput = false))
        assertEquals(true, MixerFormat.wantsFloat(hiresOutput = false, usbDirect = true, directOutput = false))
    }

    @Test
    fun plainAudioTrackStays16Bit() {
        // Media3 skips the DSP chain on float AudioTrack output, so this path must stay 16-bit.
        assertEquals(false, MixerFormat.wantsFloat(hiresOutput = false, usbDirect = false, directOutput = false))
    }
}
