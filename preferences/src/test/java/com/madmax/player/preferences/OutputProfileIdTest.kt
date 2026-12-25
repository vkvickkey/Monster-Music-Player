package com.madmax.player.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputProfileIdTest {

    @Test
    fun aDeviceAlwaysGetsTheSameIdAndItsCategory() {
        val a = OutputProfilePreferences.deviceProfileId("BLUETOOTH", 8, "Headphones", "AA:BB:CC:DD:EE:FF")
        assertEquals(a, OutputProfilePreferences.deviceProfileId("BLUETOOTH", 8, "Headphones", "AA:BB:CC:DD:EE:FF"))
        assertTrue(Regex("BLUETOOTH:[0-9a-f]{8}").matches(a))
        assertEquals("BLUETOOTH", OutputProfilePreferences.categoryOf(a))
        assertTrue(OutputProfilePreferences.isDeviceProfile(a))
    }

    @Test
    fun theAddressIsNotStoredInTheId() {
        val a = OutputProfilePreferences.deviceProfileId("BLUETOOTH", 8, "Headphones", "AA:BB:CC:DD:EE:FF")
        assertFalse(a.contains("AA:BB", ignoreCase = true))
        assertFalse(a.contains("Headphones"))
    }

    @Test
    fun twoDevicesOfTheSameModelAreToldApart() {
        val a = OutputProfilePreferences.deviceProfileId("BLUETOOTH", 8, "Headphones", "AA:BB:CC:DD:EE:01")
        val b = OutputProfilePreferences.deviceProfileId("BLUETOOTH", 8, "Headphones", "AA:BB:CC:DD:EE:02")
        assertNotEquals(a, b)
        assertNotEquals(a, OutputProfilePreferences.deviceProfileId("WIRED", 4, "Headphones", ""))
    }

    @Test
    fun categoryIdsStayAsTheyWere() {
        assertEquals("WIRED", OutputProfilePreferences.categoryOf("WIRED"))
        assertFalse(OutputProfilePreferences.isDeviceProfile("USB_DAC"))
    }

    @Test
    fun profilesCarryTheResamplerReplayGainAndStereoSettings() {
        val extra = OutputProfilePreferences.EXTRA_KEYS
        for (k in listOf(AudioPreferences.RESAMPLER_TYPE, AudioPreferences.ALLOWED_SAMPLE_RATES,
                EqualizerPreferences.REPLAY_GAIN_MODE, AudioPreferences.CROSSFEED, AudioPreferences.MONO_OUTPUT,
                EqualizerPreferences.STEREO_WIDTH, EqualizerPreferences.BALANCE)) {
            assertTrue(k, k in extra)
        }
    }
}
