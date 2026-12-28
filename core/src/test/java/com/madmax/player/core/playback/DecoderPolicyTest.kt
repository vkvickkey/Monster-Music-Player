package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class DecoderPolicyTest {

    @Test
    fun extensionModePerDecoder() {
        assertEquals(0, DecoderPolicy.extensionMode(DecoderPolicy.ANDROID))
        assertEquals(2, DecoderPolicy.extensionMode(DecoderPolicy.FFMPEG))
        assertEquals(1, DecoderPolicy.extensionMode(DecoderPolicy.AUTOMATIC))
        assertEquals(1, DecoderPolicy.extensionMode(99))
    }

    @Test
    fun fallbackDecoderIsSymmetric() {
        assertEquals(DecoderPolicy.ANDROID, DecoderPolicy.fallbackDecoder(DecoderPolicy.FFMPEG))
        assertEquals(DecoderPolicy.FFMPEG, DecoderPolicy.fallbackDecoder(DecoderPolicy.ANDROID))
        assertEquals(DecoderPolicy.FFMPEG, DecoderPolicy.fallbackDecoder(DecoderPolicy.AUTOMATIC))
        assertEquals(DecoderPolicy.FFMPEG, DecoderPolicy.fallbackDecoder(99))
    }
}
