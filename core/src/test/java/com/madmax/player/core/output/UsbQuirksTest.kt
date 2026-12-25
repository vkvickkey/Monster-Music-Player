package com.madmax.player.core.output

import org.junit.Assert.assertEquals
import org.junit.Test

class UsbQuirksTest {

    @Test
    fun capLeavesFormatAloneWhenOff() {
        assertEquals(192_000 to 32, UsbQuirks.capFormat(192_000, 32, false))
    }

    @Test
    fun capHalvesRateWithinItsFamilyAndLimitsBits() {
        assertEquals(96_000 to 24, UsbQuirks.capFormat(192_000, 32, true))
        assertEquals(88_200 to 24, UsbQuirks.capFormat(176_400, 24, true))
        assertEquals(88_200 to 24, UsbQuirks.capFormat(352_800, 32, true))
        assertEquals(44_100 to 16, UsbQuirks.capFormat(44_100, 16, true))
        assertEquals(96_000 to 24, UsbQuirks.capFormat(96_000, 24, true))
    }

    @Test
    fun warmupIsWholeFramesOfSilence() {
        assertEquals(0, UsbQuirks.warmupSamples(0, 48_000, 2))
        assertEquals(48_000 / 4 * 2, UsbQuirks.warmupSamples(250, 48_000, 2))
        assertEquals(4_410 * 2, UsbQuirks.warmupSamples(100, 44_100, 2))
    }

    @Test
    fun volumeGoesToExactlyOnePlace() {
        val db: Short = -3000
        assertEquals(db, UsbQuirks.dacVolumeDb256(UsbQuirks.VOLUME_HARDWARE, db))
        assertEquals(1f, UsbQuirks.softwareGain(UsbQuirks.VOLUME_HARDWARE, 0.1f), 0f)
        assertEquals(0.toShort(), UsbQuirks.dacVolumeDb256(UsbQuirks.VOLUME_SOFTWARE, db))
        assertEquals(0.1f, UsbQuirks.softwareGain(UsbQuirks.VOLUME_SOFTWARE, 0.1f), 0f)
        assertEquals(0.toShort(), UsbQuirks.dacVolumeDb256(UsbQuirks.VOLUME_FIXED, db))
        assertEquals(1f, UsbQuirks.softwareGain(UsbQuirks.VOLUME_FIXED, 0.1f), 0f)
    }

    @Test
    fun pickRateKeepsTheTrackRateWhenTheDacTakesIt() {
        val dac = intArrayOf(44_100, 48_000, 96_000, 192_000)
        assertEquals(96_000, UsbQuirks.pickRate(96_000, dac, fullSpeed = false))
        // A DAC that doesn't list its rates: try the track rate.
        assertEquals(88_200, UsbQuirks.pickRate(88_200, IntArray(0), fullSpeed = false))
    }

    @Test
    fun pickRatePrefersTheSameFamilyAbove() {
        val dac = intArrayOf(44_100, 48_000, 96_000, 176_400, 192_000)
        // 88.2 kHz is missing: 176.4 kHz is the same family, a plain 2x.
        assertEquals(176_400, UsbQuirks.pickRate(88_200, dac, fullSpeed = false))
        // No 44.1 family above: the next higher rate of any family.
        assertEquals(96_000, UsbQuirks.pickRate(88_200, intArrayOf(48_000, 96_000), fullSpeed = false))
    }

    @Test
    fun pickRateFallsBackToTheHighestBelow() {
        assertEquals(96_000, UsbQuirks.pickRate(384_000, intArrayOf(44_100, 48_000, 96_000), fullSpeed = false))
    }

    @Test
    fun pickRateRespectsTheUsb11Cap() {
        val dac = intArrayOf(44_100, 48_000, 88_200, 96_000, 192_000)
        assertEquals(88_200, UsbQuirks.pickRate(176_400, dac, fullSpeed = true))
        assertEquals(96_000, UsbQuirks.pickRate(192_000, intArrayOf(48_000, 96_000, 192_000), fullSpeed = true))
    }
}
