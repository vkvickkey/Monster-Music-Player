package com.madmax.player.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.sin

class BitDepthMeterTest {

    private fun quantized(bits: Int) = FloatArray(4_000) { i ->
        val full = 1 shl (bits - 1)
        Math.round(0.8 * sin(i * 0.05) * full).toFloat() / full
    }

    @Test
    fun findsTheRealDepthInsideA24BitContainer() {
        for (bits in intArrayOf(16, 20, 24)) {
            val m = BitDepthMeter()
            val s = quantized(bits)
            m.process(s, s.size)
            assertEquals(bits, m.usedBits)
        }
    }

    @Test
    fun floatAndSilenceHaveNoDepth() {
        val f = BitDepthMeter()
        val s = FloatArray(100) { (sin(it * 0.1) * 0.3).toFloat() + 1e-9f }
        f.process(s, s.size)
        assertNull(f.usedBits)
        val z = BitDepthMeter()
        z.process(FloatArray(100), 100)
        assertNull(z.usedBits)
    }
}
