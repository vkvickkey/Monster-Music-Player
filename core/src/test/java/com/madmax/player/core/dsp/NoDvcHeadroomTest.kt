package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Test

class NoDvcHeadroomTest {

    @Test
    fun unityWhenDvcIsActive() {
        val g = EqHeadroom.noDvcHeadroomLinear(
            dvcActive = true,
            eqEnabled = true,
            bypass = false,
            headroomDb = -6.0f
        )
        assertEquals(1.0, g, 1e-9)
    }

    @Test
    fun unityWhenEqIsDisabled() {
        val g = EqHeadroom.noDvcHeadroomLinear(
            dvcActive = false,
            eqEnabled = false,
            bypass = false,
            headroomDb = -6.0f
        )
        assertEquals(1.0, g, 1e-9)
    }

    @Test
    fun unityWhenBypassedPerOutput() {
        val g = EqHeadroom.noDvcHeadroomLinear(
            dvcActive = false,
            eqEnabled = true,
            bypass = true,
            headroomDb = -6.0f
        )
        assertEquals(1.0, g, 1e-9)
    }

    @Test
    fun unityWhenHeadroomIsZero() {
        val g = EqHeadroom.noDvcHeadroomLinear(
            dvcActive = false,
            eqEnabled = true,
            bypass = false,
            headroomDb = 0.0f
        )
        assertEquals(1.0, g, 1e-9)
    }

    @Test
    fun attenuatesByMinus6DbWhenActive() {
        val g = EqHeadroom.noDvcHeadroomLinear(
            dvcActive = false,
            eqEnabled = true,
            bypass = false,
            headroomDb = -6.0f
        )
        // 10^(-6/20) = 0.5011872336...
        assertEquals(0.5011872336, g, 1e-6)
    }

    @Test
    fun clampsBelowMinus12Db() {
        val g = EqHeadroom.noDvcHeadroomLinear(
            dvcActive = false,
            eqEnabled = true,
            bypass = false,
            headroomDb = -24.0f
        )
        // Clamped to -12 dB -> 10^(-12/20) = 0.251188643...
        assertEquals(0.251188643, g, 1e-6)
    }

    @Test
    fun autoLowersByExactlyTheEqBoost() {
        val g = EqHeadroom.noDvcHeadroomLinear(dvcActive = false, eqEnabled = true, bypass = false,
                headroomDb = 0f, auto = true, boostDb = 6.0)
        assertEquals(Math.pow(10.0, -6.0 / 20.0), g, 1e-9)
    }

    @Test
    fun autoIsUnityWithoutABoostAndCappedAt12Db() {
        assertEquals(1.0, EqHeadroom.noDvcHeadroomLinear(false, true, false, -6f, auto = true, boostDb = 0.0), 1e-9)
        assertEquals(Math.pow(10.0, -12.0 / 20.0),
                EqHeadroom.noDvcHeadroomLinear(false, true, false, 0f, auto = true, boostDb = 20.0), 1e-9)
    }

    @Test
    fun autoStillRespectsDvcAndTheBypass() {
        assertEquals(1.0, EqHeadroom.noDvcHeadroomLinear(true, true, false, 0f, auto = true, boostDb = 6.0), 1e-9)
        assertEquals(1.0, EqHeadroom.noDvcHeadroomLinear(false, true, true, 0f, auto = true, boostDb = 6.0), 1e-9)
    }

    @Test
    fun fixedHeadroomAppliesWhenEqIsOffIfToneOrPreampIsActive() {
        val g = EqHeadroom.noDvcHeadroomLinear(
            dvcActive = false,
            eqEnabled = false,
            bypass = false,
            headroomDb = -6.0f,
            toneOrPreampActive = true
        )
        assertEquals(-6.0, 20.0 * kotlin.math.log10(g), 1e-4)
    }
}
