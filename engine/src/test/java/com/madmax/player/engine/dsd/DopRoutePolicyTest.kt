package com.madmax.player.engine.dsd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DopRoutePolicyTest {

    private val ok = DopRoutePolicy.Conditions(
            mode = DopRoutePolicy.MODE_DOP, usbExclusiveActive = true, bitPerfectEnabled = true,
            usbBitDepthSetting = 0, karaoke = false, nightMode = false, forcedDownmix = false,
            crossfade = false, skipSilence = false, speed = 1f, pitchSemitones = 0f)

    @Test
    fun dopStartsOnlyOnAFullyTransparentUsbPath() {
        assertNull(DopRoutePolicy.whyNotDop(ok, 2_822_400, 2))        // DSD64
        assertNull(DopRoutePolicy.whyNotDop(ok, 11_289_600, 2))       // DSD256 → 705.6 kHz
        assertEquals("DSD output is set to PCM",
                DopRoutePolicy.whyNotDop(ok.copy(mode = DopRoutePolicy.MODE_PCM), 2_822_400, 2))
        assertEquals("DoP needs MadMax's USB DAC driver",
                DopRoutePolicy.whyNotDop(ok.copy(usbExclusiveActive = false), 2_822_400, 2))
        assertEquals("DoP needs Bit-Perfect on",
                DopRoutePolicy.whyNotDop(ok.copy(bitPerfectEnabled = false), 2_822_400, 2))
        assertEquals("DoP needs 24- or 32-bit USB output",
                DopRoutePolicy.whyNotDop(ok.copy(usbBitDepthSetting = 16), 2_822_400, 2))
        assertEquals("DoP is limited to stereo", DopRoutePolicy.whyNotDop(ok, 2_822_400, 6))
        assertEquals("DSD rate too high for DoP", DopRoutePolicy.whyNotDop(ok, 22_579_200, 2)) // DSD512
        assertEquals("Speed or pitch is not 1x", DopRoutePolicy.whyNotDop(ok.copy(speed = 1.5f), 2_822_400, 2))
        assertEquals("Speed or pitch is not 1x", DopRoutePolicy.whyNotDop(ok.copy(pitchSemitones = 2f), 2_822_400, 2))
        assertEquals("Karaoke changes the samples", DopRoutePolicy.whyNotDop(ok.copy(karaoke = true), 2_822_400, 2))
        assertEquals("Swap left and right needs the DSP",
                DopRoutePolicy.whyNotDop(ok.copy(channelSwap = true), 2_822_400, 2))
    }

    @Test
    fun remasteringPicksTheDopRateAndNeedsA24BitUsbPath() {
        val on = 176_400
        assertEquals(176_400, DopRoutePolicy.remasterOutputRate(on, true, 0, 44_100))
        assertEquals(176_400, DopRoutePolicy.remasterOutputRate(on, true, 24, 96_000))
        assertEquals(352_800, DopRoutePolicy.remasterOutputRate(on, true, 32, 352_800))   // DSD128 DoP / DXD keeps its rate
        assertEquals(352_800, DopRoutePolicy.remasterOutputRate(352_800, true, 0, 44_100))
        assertEquals(0, DopRoutePolicy.remasterOutputRate(DopRoutePolicy.REMASTER_OFF, true, 0, 44_100))
        assertEquals(0, DopRoutePolicy.remasterOutputRate(on, false, 0, 44_100))
        assertEquals(0, DopRoutePolicy.remasterOutputRate(on, true, 16, 44_100))

        assertTrue(DopRoutePolicy.shouldRemaster(on, true, 176_400, 24, 2))
        assertTrue(DopRoutePolicy.shouldRemaster(on, true, 352_800, 32, 2))
        assertFalse(DopRoutePolicy.shouldRemaster(on, true, 192_000, 24, 2))  // DAC fell back to a non-DoP rate
        assertFalse(DopRoutePolicy.shouldRemaster(on, true, 176_400, 16, 2))
        assertFalse(DopRoutePolicy.shouldRemaster(on, true, 176_400, 24, 6))
        assertFalse(DopRoutePolicy.shouldRemaster(on, false, 176_400, 24, 2))
    }

    @Test
    fun playbackIsSilencedWhenAnythingBreaksBitExactness() {
        assertTrue(DopRoutePolicy.isSafeToPlay(ok, 176_400, 176_400, 24))
        assertTrue(DopRoutePolicy.isSafeToPlay(ok, 176_400, 176_400, 32))
        assertFalse(DopRoutePolicy.isSafeToPlay(ok, 176_400, 192_000, 24))   // DAC fell back to another rate
        assertFalse(DopRoutePolicy.isSafeToPlay(ok, 176_400, 176_400, 16))   // 16-bit kills the marker
        assertFalse(DopRoutePolicy.isSafeToPlay(ok.copy(nightMode = true), 176_400, 176_400, 24))
        assertFalse(DopRoutePolicy.isSafeToPlay(ok.copy(usbExclusiveActive = false), 176_400, 176_400, 24))
    }
}
