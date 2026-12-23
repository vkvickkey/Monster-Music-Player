package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Test

class StageRampTest {

    @Test
    fun stepCoversTwentyMilliseconds() {
        assertEquals(1f / 960f, StageRamp.step(48_000), 1e-9f)
    }

    @Test
    fun advanceMovesTowardTargetWithoutOvershoot() {
        assertEquals(0.5f, StageRamp.advance(0.4f, 1f, 0.1f), 1e-6f)
        assertEquals(1f, StageRamp.advance(0.95f, 1f, 0.1f), 0f)
    }

    @Test
    fun reversesMidRamp() {
        assertEquals(0.3f, StageRamp.advance(0.4f, 0f, 0.1f), 1e-6f)
    }
}
