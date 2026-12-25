package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.log10

class BalanceLawTest {

    private fun db(g: Float) = 20.0 * log10(g.toDouble())

    @Test
    fun centreIsUnityOnBothChannels() {
        // The old constant-power law gave 0.707 (−3.01 dB) here.
        assertEquals(1f, BalanceLaw.leftGain(0f), 0f)
        assertEquals(1f, BalanceLaw.rightGain(0f), 0f)
        assertTrue(BalanceLaw.isNeutral(0f))
    }

    @Test
    fun onlyTheFarChannelIsLowered() {
        assertEquals(0.5f, BalanceLaw.leftGain(0.5f), 1e-6f)
        assertEquals(1f, BalanceLaw.rightGain(0.5f), 0f)
        assertEquals(-6.02, db(BalanceLaw.leftGain(0.5f)), 0.01)
        assertEquals(1f, BalanceLaw.leftGain(-0.5f), 0f)
        assertEquals(0.5f, BalanceLaw.rightGain(-0.5f), 1e-6f)
    }

    @Test
    fun endsSilenceTheFarChannel() {
        assertEquals(0f, BalanceLaw.leftGain(1f), 0f)
        assertEquals(1f, BalanceLaw.rightGain(1f), 0f)
        assertEquals(1f, BalanceLaw.leftGain(-1f), 0f)
        assertEquals(0f, BalanceLaw.rightGain(-1f), 0f)
    }

    @Test
    fun outOfRangeIsClampedAndGainsNeverExceedOne() {
        assertEquals(0f, BalanceLaw.leftGain(3f), 0f)
        assertEquals(0f, BalanceLaw.rightGain(-3f), 0f)
        var p = -1f
        while (p <= 1f) {
            assertTrue(BalanceLaw.leftGain(p) in 0f..1f)
            assertTrue(BalanceLaw.rightGain(p) in 0f..1f)
            p += 0.01f
        }
        assertFalse(BalanceLaw.isNeutral(0.01f))
    }

    /** The native engine must use the same law: no cos/sin pan, unity at centre. */
    @Test
    fun nativeEngineUsesTheSameLaw() {
        val cpp = listOf(
                File("../engine/src/main/jni/dsp/dsp-engine.cpp"),
                File("engine/src/main/jni/dsp/dsp-engine.cpp")).first { it.isFile }.readText()
                // A Windows checkout (core.autocrlf) has CRLF; the end-of-function match needs \n.
                .replace("\r\n", "\n")
        val setter = cpp.substringAfter("DspProcessor_nativeDspSetBalance(").substringBefore("\n}\n")
        assertFalse("constant-power pan is back", setter.contains("cos(") || setter.contains("sin("))
        assertTrue(setter.contains("p > 0.f ? 1.f - p : 1.f"))
        assertTrue(setter.contains("p < 0.f ? 1.f + p : 1.f"))
    }
}
