package com.madmax.player.engine.processors

import com.madmax.player.preferences.PlaybackPreferences
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class VolumeFadePassThroughTest {

    private fun ramp(n: Int) = FloatArray(n) { (it % 200 - 100) / 128f }

    @Test
    fun passThroughCompletesAPendingFadeAtOnce() {
        val p = VolumeFadeProcessor()
        val finished = mutableListOf<Int>()
        p.onFadeFinished = { finished += it }
        val id = p.requestFade(0.0, 2_000, PlaybackPreferences.CURVE_LINEAR)
        p.passThrough(48_000)
        assertEquals(listOf(id), finished)
    }

    @Test
    fun passThroughCompletesARunningFade() {
        val p = VolumeFadeProcessor()
        val finished = mutableListOf<Int>()
        p.onFadeFinished = { finished += it }
        val id = p.requestFade(0.0, 2_000, PlaybackPreferences.CURVE_LINEAR)
        val buf = ramp(960)
        p.processInPlace(buf, buf.size, 2, 48_000) // the fade is now running
        assertEquals(emptyList<Int>(), finished)
        p.passThrough(48_000)
        assertEquals(listOf(id), finished)
        // It fires once, not again on the next block.
        p.passThrough(48_000)
        assertEquals(listOf(id), finished)
    }

    @Test
    fun processingAfterPassThroughStartsFromTheSettledGain() {
        val p = VolumeFadeProcessor()
        p.setVolumeGain(0.5)
        p.passThrough(48_000)
        // Volume settled on its target in pass-through, so there is no smoothing ramp left:
        // every sample of the next processed block is scaled by exactly 0.5.
        val buf = ramp(480)
        val expected = FloatArray(buf.size) { (buf[it] * 0.5).toFloat() }
        p.processInPlace(buf, buf.size, 2, 48_000)
        assertArrayEquals(expected, buf, 0f)
    }
}
