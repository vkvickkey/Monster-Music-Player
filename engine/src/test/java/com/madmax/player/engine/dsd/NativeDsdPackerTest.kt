package com.madmax.player.engine.dsd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class NativeDsdPackerTest {

    @Test
    fun dopBecomesTheOriginalDsdBytesInOrder() {
        val channels = 2
        val byteFrames = 64 // multiple of 4: whole 32-bit words
        val dsd = ByteArray(byteFrames * channels) { (it * 29 + 7).toByte() }
        val dop = FloatArray(byteFrames / 2 * channels)
        DopPacker(channels).packFloat(dsd, 0, byteFrames / 2, dop)

        val words = byteFrames / 4
        val out = ByteArray(words * channels * 4)
        assertEquals(out.size, NativeDsdPacker.pack(dop, words, channels, out))
        // Word w of channel c holds DSD bytes 4w..4w+3 of that channel, oldest first.
        for (w in 0 until words) for (c in 0 until channels) for (k in 0 until 4) {
            assertEquals("word $w ch $c byte $k",
                    dsd[(4 * w + k) * channels + c], out[(w * channels + c) * 4 + k])
        }
    }

    @Test
    fun anythingThatIsNotDopBecomesDsdSilence() {
        val pcm = floatArrayOf(0f, 0.25f, -0.5f, 0.9999f, Float.NaN, 1f, -1f, 0.1f)
        val out = ByteArray(2 * 2 * 4)
        NativeDsdPacker.pack(pcm, 2, 2, out)
        for (b in out) assertEquals(NativeDsdPacker.IDLE.toByte(), b)
    }

    @Test
    fun theWordRateIsHalfTheDopRateOnlyWhenAskedAndOffered() {
        val m = DopRoutePolicy.MODE_NATIVE
        assertEquals(88_200, DopRoutePolicy.nativeWordRate(m, true, 176_400, 2))     // DSD64
        assertEquals(176_400, DopRoutePolicy.nativeWordRate(m, true, 352_800, 2))    // DSD128
        assertEquals(0, DopRoutePolicy.nativeWordRate(m, false, 176_400, 2))         // not offered
        assertEquals(0, DopRoutePolicy.nativeWordRate(DopRoutePolicy.MODE_DOP, true, 176_400, 2))
        assertEquals(0, DopRoutePolicy.nativeWordRate(m, true, 176_400, 6))
    }

    @Test
    fun nativeModeStillNeedsEverythingDopNeeds() {
        val c = DopRoutePolicy.Conditions(
                mode = DopRoutePolicy.MODE_NATIVE, usbExclusiveActive = true, bitPerfectEnabled = false,
                usbBitDepthSetting = 0, karaoke = false, nightMode = false, forcedDownmix = false,
                crossfade = false, skipSilence = false, speed = 1f, pitchSemitones = 0f)
        assertEquals("DoP needs Bit-Perfect on", DopRoutePolicy.whyNotDop(c, 2_822_400, 2))
        assertEquals(null, DopRoutePolicy.whyNotDop(c.copy(bitPerfectEnabled = true), 2_822_400, 2))
    }

    private fun source(path: String): String =
        listOf(File(path), File("engine/$path")).first { it.isFile }.readText()

    @Test
    fun theNativeCodeKeepsTheSameRules() {
        val stream = source("src/main/jni/usb_driver/usb_iso_stream.cpp")
        assertTrue(stream.contains("void UsbIsoStream::packNativeDsd("))
        assertTrue(stream.contains("constexpr int DSD_IDLE_BYTE = 0x69;"))
        // PCM never goes to a raw DSD alt-setting, and native DSD only to one.
        val negotiator = source("src/main/jni/usb_driver/uac_negotiator.cpp")
        assertTrue(negotiator.contains("if (rawDsd != req.nativeDsd)"))
        val descriptors = source("src/main/jni/usb_driver/uac_descriptors.h")
        assertTrue(descriptors.contains("(alt.formatTag & UAC2_FORMAT_DSD) != 0 && (alt.formatTag & UAC2_FORMAT_PCM) == 0"))
    }
}
