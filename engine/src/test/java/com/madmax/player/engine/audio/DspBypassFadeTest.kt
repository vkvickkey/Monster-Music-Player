package com.madmax.player.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DspBypassFadeTest {

    private val rate = 48000
    private val fadeFrames = (DspBypassFade.FADE_SECONDS * rate).toInt() // 960

    @Test
    fun `processing with the switch off never blends`() {
        val fade = DspBypassFade()
        assertEquals(DspBypassFade.Block.PROCESS, fade.begin(bypass = false))
        assertEquals(1f, fade.wet, 0f)
    }

    @Test
    fun `switching on fades out over 20 ms then skips the DSP`() {
        val fade = DspBypassFade()
        assertEquals(DspBypassFade.Block.FADE, fade.begin(bypass = true))
        val dry = FloatArray(fadeFrames * 2) { 0f }
        val wet = FloatArray(fadeFrames * 2) { 1f }
        fade.blend(dry, wet, wet.size, 2, rate)
        // Ramp goes down evenly: first frame almost fully processed, last frame fully dry.
        assertEquals(1f - 1f / fadeFrames, wet[0], 1e-4f)
        assertEquals(wet[0], wet[1], 0f) // both channels share the frame's gain
        assertEquals(0.5f, wet[fadeFrames - 1], 0.01f) // frame index fadeFrames/2 is at 0.5
        assertEquals(0f, wet[wet.size - 1], 1e-4f)
        assertEquals(0f, fade.wet, 0f)
        assertEquals(DspBypassFade.Block.SKIP, fade.begin(bypass = true))
    }

    @Test
    fun `switching off after a full bypass asks for a clean start`() {
        val fade = DspBypassFade()
        fade.begin(bypass = true)
        fade.blend(FloatArray(4000), FloatArray(4000), 4000, 2, rate)
        assertEquals(DspBypassFade.Block.SKIP, fade.begin(bypass = true))
        assertEquals(DspBypassFade.Block.START, fade.begin(bypass = false))
        val dry = FloatArray(fadeFrames * 2) { 0.25f }
        val wet = FloatArray(fadeFrames * 2) { 0.75f }
        fade.blend(dry, wet, wet.size, 2, rate)
        assertEquals(0.75f, wet[wet.size - 1], 1e-5f)
        assertEquals(DspBypassFade.Block.PROCESS, fade.begin(bypass = false))
    }

    @Test
    fun `turning back mid fade reverses from where it is, without a jump`() {
        val fade = DspBypassFade()
        fade.begin(bypass = true)
        val half = fadeFrames / 2
        fade.blend(FloatArray(half), FloatArray(half) { 1f }, half, 1, rate)
        val reached = fade.wet
        assertTrue(reached in 0.45f..0.55f)
        assertEquals(DspBypassFade.Block.FADE, fade.begin(bypass = false))
        val wet = FloatArray(4) { 1f }
        fade.blend(FloatArray(4), wet, 4, 1, rate)
        assertEquals(reached + 1f / fadeFrames, wet[0], 1e-4f)
    }

    @Test
    fun `only the given length is touched`() {
        val fade = DspBypassFade()
        fade.begin(bypass = true)
        val wet = FloatArray(10) { 1f }
        fade.blend(FloatArray(10), wet, 4, 2, rate)
        for (i in 4 until 10) assertEquals(1f, wet[i], 0f)
    }
}
