package com.madmax.player.engine.processors

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The Volume Leveler divides the volume stage's gain out of what it measures, so that gain
 * must be exactly what the stage applied to the last sample.
 */
class VolumeFadeAppliedGainTest {

    private fun block() = FloatArray(960) { 0.5f }

    @Test
    fun unityWhenNothingIsSet() {
        val p = VolumeFadeProcessor()
        val b = block()
        p.processInPlace(b, b.size, 2, 48_000)
        assertEquals(1.0, p.appliedGain(), 0.0)
    }

    @Test
    fun followsVolumeAndDuckAndMatchesTheLastSample() {
        val p = VolumeFadeProcessor()
        p.snapVolumeGain(0.25)
        p.setDuckGain(0.5)
        // Duck is smoothed: run until it has settled.
        var b = block()
        repeat(200) { b = block(); p.processInPlace(b, b.size, 2, 48_000) }
        assertEquals(0.125, p.appliedGain(), 1e-9)
        assertEquals(0.5 * p.appliedGain(), b[b.size - 1].toDouble(), 1e-6)
    }
}
