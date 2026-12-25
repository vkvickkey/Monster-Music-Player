package com.madmax.player.engine.output

import com.madmax.player.engine.output.SampleRatePolicy.FOLLOW_TRACK
import com.madmax.player.engine.output.SampleRatePolicy.choose
import com.madmax.player.engine.output.SampleRatePolicy.maskOf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SampleRatePolicyTest {

    private val any = IntArray(0)
    private val phone48Only = intArrayOf(48_000)
    private val typicalDac = intArrayOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)
    private val dac48Family = intArrayOf(48_000, 96_000, 192_000)

    @Test
    fun followTrack_exactMatch_keepsTrackRate() {
        assertEquals(44_100, choose(44_100, typicalDac))
        assertEquals(96_000, choose(96_000, typicalDac))
        assertEquals(384_000, choose(384_000, typicalDac))
    }

    @Test
    fun emptyDeviceList_meansAnyRate() {
        assertEquals(44_100, choose(44_100, any))
        assertEquals(22_050, choose(22_050, any))
    }

    @Test
    fun baseRate_prefersIntegerMultiple() {
        // 44.1 kHz track on a 48k-family DAC: no integer multiple available, take the next higher.
        assertEquals(48_000, choose(44_100, dac48Family))
        // 22.05 kHz track: 44.1 kHz is an exact x2.
        assertEquals(44_100, choose(22_050, typicalDac))
        // 24 kHz track: 48 kHz is x2.
        assertEquals(48_000, choose(24_000, typicalDac))
    }

    @Test
    fun baseRate_off_takesNextHigher() {
        val dac = intArrayOf(48_000, 88_200, 96_000)
        // With base-rate on, 44.1 kHz goes to 88.2 kHz (x2); with it off, to 48 kHz (next higher).
        assertEquals(88_200, choose(44_100, dac, preferBaseRate = true))
        assertEquals(48_000, choose(44_100, dac, preferBaseRate = false))
    }

    @Test
    fun neverDownsampleWhenHigherExists() {
        assertEquals(48_000, choose(44_100, phone48Only))
    }

    @Test
    fun onlyLowerRates_takesHighestAvailable() {
        assertEquals(192_000, choose(384_000, dac48Family))
    }

    @Test
    fun allowedMask_blocksRates() {
        val mask = maskOf(44_100, 48_000, 96_000)
        // 192 kHz track not allowed: highest allowed supported is 96 kHz.
        assertEquals(96_000, choose(192_000, typicalDac, allowedMask = mask))
        // 88.2 kHz track not allowed: base-rate multiples 176.4 blocked, next higher allowed is 96 kHz.
        assertEquals(96_000, choose(88_200, typicalDac, allowedMask = mask))
    }

    @Test
    fun nonStandardRates_notBlockedByMask() {
        val mask = maskOf(48_000)
        assertEquals(32_000, choose(32_000, intArrayOf(32_000, 48_000), allowedMask = mask))
    }

    @Test
    fun fixedRate_winsWhenSupported() {
        assertEquals(96_000, choose(44_100, typicalDac, fixedRate = 96_000))
        // Unsupported fixed rate falls back to follow-track logic.
        assertEquals(48_000, choose(48_000, dac48Family, fixedRate = 44_100))
        assertEquals(48_000, choose(48_000, dac48Family, fixedRate = FOLLOW_TRACK))
    }

    @Test
    fun invalidTrackRate_returnedAsIs() {
        assertEquals(0, choose(0, typicalDac))
        assertEquals(-1, choose(-1, typicalDac))
    }

    @Test
    fun isBase44k_detectsFamilies() {
        assertTrue(SampleRatePolicy.isBase44k(44_100))
        assertTrue(SampleRatePolicy.isBase44k(176_400))
        assertFalse(SampleRatePolicy.isBase44k(48_000))
        assertFalse(SampleRatePolicy.isBase44k(0))
    }

    private val menu = intArrayOf(SampleRatePolicy.FOLLOW_TRACK, 44_100, 48_000, 96_000, 192_000, 384_000)

    @Test
    fun settingsOfferOnlyRatesTheOutputReports() {
        val offered = SampleRatePolicy.offeredRates(menu, deviceRates = intArrayOf(44_100, 48_000, 96_000),
                current = SampleRatePolicy.FOLLOW_TRACK)
        assertArrayEquals(intArrayOf(SampleRatePolicy.FOLLOW_TRACK, 44_100, 48_000, 96_000), offered)
    }

    @Test
    fun anOutputWithNoRateListGetsTheWholeMenu() {
        assertArrayEquals(menu, SampleRatePolicy.offeredRates(menu, IntArray(0), SampleRatePolicy.FOLLOW_TRACK))
    }

    @Test
    fun theRateAlreadyChosenStaysVisibleEvenIfThisOutputLacksIt() {
        val offered = SampleRatePolicy.offeredRates(menu, intArrayOf(48_000), current = 192_000)
        assertArrayEquals(intArrayOf(SampleRatePolicy.FOLLOW_TRACK, 48_000, 192_000), offered)
    }
}
