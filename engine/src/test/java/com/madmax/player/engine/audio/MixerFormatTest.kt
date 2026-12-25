package com.madmax.player.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class MixerFormatTest {

    @Test
    fun everyOutputGetsFloatSoTheDspNeverSees16Bit() {
        // MadMax's sink runs the DSP on float for every route, AudioTrack included.
        for (hires in listOf(false, true)) {
            assertEquals(true, MixerFormat.wantsFloat(hiresOutput = hires, usbDirect = false, directOutput = false, bitPerfect = false))
            assertEquals(true, MixerFormat.wantsFloat(hiresOutput = hires, usbDirect = false, directOutput = true, bitPerfect = false))
            assertEquals(true, MixerFormat.wantsFloat(hiresOutput = hires, usbDirect = true, directOutput = false, bitPerfect = true))
        }
    }

    @Test
    fun forcedStereoOnlyFoldsSurround() {
        assertEquals(2, MixerFormat.outputChannels(6, forceStereo = true))
        assertEquals(8, MixerFormat.outputChannels(8, forceStereo = false))
        assertEquals(1, MixerFormat.outputChannels(1, forceStereo = true))
        assertEquals(2, MixerFormat.outputChannels(2, forceStereo = true))
    }

    @Test
    fun bitPerfectOnAudioTrackKeepsTheIntegerFormatTheMixerOffers() {
        // Android's bit-perfect mixer matches the stream format, which is usually 16-bit integer.
        assertEquals(false, MixerFormat.wantsFloat(hiresOutput = false, usbDirect = false, directOutput = false, bitPerfect = true))
        assertEquals(true, MixerFormat.wantsFloat(hiresOutput = true, usbDirect = false, directOutput = false, bitPerfect = true))
    }
}
