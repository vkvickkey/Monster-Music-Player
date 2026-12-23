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
}
