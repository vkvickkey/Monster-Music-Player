package com.madmax.player.core.audioinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BestSoundCheckTest {

    private val best = BestSoundCheck.State(decoder = 1, resamplerType = 1, resamplerQuality = 128, dither = true, limiter = true)

    @Test
    fun bestStateIsAllTicked() {
        val items = BestSoundCheck.items(best)
        assertTrue(items.all { it.ok })
        assertTrue(BestSoundCheck.isBest(best))
        assertEquals("Decoder: FFmpeg ✓", items[0].text)
        assertEquals("Resampler: SoX, highest quality ✓", items[1].text)
    }

    @Test
    fun eachDifferenceNamesTheBestChoice() {
        val s = BestSoundCheck.State(decoder = 2, resamplerType = 0, resamplerQuality = 64, dither = false, limiter = false)
        val items = BestSoundCheck.items(s)
        assertFalse(BestSoundCheck.isBest(s))
        assertEquals(listOf(false, false, false, false), items.map { it.ok })
        assertEquals("Decoder: Automatic (best: FFmpeg)", items[0].text)
        assertEquals("Resampler: MadMax sinc, high (best: SoX, high (28-bit VHQ) or better)", items[1].text)
        assertEquals("Dither: off (best: on)", items[2].text)
        assertEquals("Output limiter: off (best: on)", items[3].text)
    }

    @Test
    fun soxHighAndUltraAreBothBestWhileStandardIsNot() {
        assertTrue(BestSoundCheck.items(best.copy(resamplerQuality = 64))[1].ok)
        assertTrue(BestSoundCheck.items(best.copy(resamplerQuality = 128))[1].ok)
        assertFalse(BestSoundCheck.items(best.copy(resamplerQuality = 32))[1].ok)
    }
}
