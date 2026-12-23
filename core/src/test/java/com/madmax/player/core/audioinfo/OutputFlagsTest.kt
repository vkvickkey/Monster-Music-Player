package com.madmax.player.core.audioinfo

import org.junit.Assert.assertEquals
import org.junit.Test

class OutputFlagsTest {

    private val plain = OutputFlags.State(
            bitPerfect = false, floatOutput = false, eqActive = true, dvcActive = true,
            headroomGain = true, exclusive = false, dop = false, dsdRemaster = false, systemEffects = false)

    @Test
    fun nothingSpecialShowsADash() {
        assertEquals("—", OutputFlags.label(plain))
    }

    @Test
    fun flagsComeInAFixedOrder() {
        val s = plain.copy(bitPerfect = true, floatOutput = true, eqActive = false, dvcActive = false,
                headroomGain = false, exclusive = true, dop = true, dsdRemaster = true, systemEffects = true)
        assertEquals("BIT_PERFECT FLOAT NO_EQ NO_DVC NO_HEADROOM_GAIN EXCLUSIVE DOP DSD_REMASTER SYSTEM_FX",
                OutputFlags.label(s))
    }

    @Test
    fun onlyTheFlagsThatApplyAreListed() {
        assertEquals(listOf("FLOAT", "NO_EQ"), OutputFlags.of(plain.copy(floatOutput = true, eqActive = false)))
    }
}
