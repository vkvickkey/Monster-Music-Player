package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.exp
import kotlin.math.log10

class DynamicsTest {

    @Test
    fun limiterChoicesDefaultsAndLabels() {
        assertEquals(listOf(0, -1, -3, -5, -10, -20, -30), Dynamics.LIMITER_CEILINGS_TENTHS_DB.toList())
        assertEquals(-3, Dynamics.DEFAULT_LIMITER_CEILING)
        assertEquals(-0.3f, Dynamics.tenthsDb(-3), 1e-6f)
        assertEquals("-0.3 dB", Dynamics.tenthsDbLabel(-3))
        assertEquals("0 dB", Dynamics.tenthsDbLabel(0))
        assertEquals("+9.5 dB", Dynamics.tenthsDbLabel(95))
        assertEquals(listOf(20, 50, 80, 150, 300, 500), Dynamics.LIMITER_RELEASES_MS.toList())
        assertEquals(80, Dynamics.DEFAULT_LIMITER_RELEASE_MS)
    }

    @Test
    fun storedValuesOutsideTheChoicesFallBackToTheDefault() {
        assertEquals(-10, Dynamics.pick(-10, Dynamics.LIMITER_CEILINGS_TENTHS_DB, -3))
        assertEquals(-3, Dynamics.pick(-7, Dynamics.LIMITER_CEILINGS_TENTHS_DB, -3))
    }

    @Test
    fun compressorDefaultsAreTheOldNightModeSettings() {
        assertEquals(-20, Dynamics.DEFAULT_COMP_THRESHOLD_DB)
        assertEquals(80, Dynamics.DEFAULT_COMP_RATIO_TENTHS)
        assertEquals(7, Dynamics.DEFAULT_COMP_ATTACK_MS)
        assertEquals(350, Dynamics.DEFAULT_COMP_RELEASE_MS)
        assertEquals(95, Dynamics.DEFAULT_COMP_MAKEUP_TENTHS_DB)
        assertEquals("8:1", Dynamics.ratioLabel(80))
        assertEquals("1.5:1", Dynamics.ratioLabel(15))
    }

    @Test
    fun onePoleCoefficientFollowsTheSampleRate() {
        assertEquals(1f - exp(-1.0 / (48_000 * 0.007)).toFloat(), Dynamics.onePole(7f, 48_000), 1e-7f)
        assertTrue(Dynamics.onePole(7f, 96_000) < Dynamics.onePole(7f, 48_000))
        assertEquals(1f, Dynamics.onePole(0f, 48_000), 0f)
    }

    @Test
    fun compressorGainUsesTheRatioInDecibels() {
        // Below the threshold: no change.
        assertEquals(1f, Dynamics.compressorGain(0.05f, thresholdDb = -20f, ratio = 4f), 0f)
        // 0 dBFS envelope, -20 dB threshold, 4:1 → output -15 dB, so gain is -15 dB.
        val g = Dynamics.compressorGain(1f, thresholdDb = -20f, ratio = 4f)
        assertEquals(-15f, 20f * log10(g), 1e-3f)
        // Silence never divides by zero.
        assertEquals(1f, Dynamics.compressorGain(0f, -20f, 4f), 0f)
    }
}
