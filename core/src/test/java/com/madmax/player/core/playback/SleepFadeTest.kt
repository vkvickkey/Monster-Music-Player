package com.madmax.player.core.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SleepFadeTest {

    @Test
    fun choicesAndWindow() {
        assertEquals(listOf(0, 10, 30, 60), SleepFade.CHOICES_SEC.toList())
        assertEquals(30, SleepFade.DEFAULT_SEC)
        assertEquals(30_000L, SleepFade.windowMs(30, finishLastSong = false))
        assertEquals(0L, SleepFade.windowMs(0, finishLastSong = false))
        // "Finish the last song" plays on after the timer, so a fade would leave it silent.
        assertEquals(0L, SleepFade.windowMs(30, finishLastSong = true))
    }

    @Test
    fun fadeStartsOnceInsideTheWindowWhilePlaying() {
        assertTrue(SleepFade.shouldStart(remainingMs = 29_000, windowMs = 30_000, fading = false, playing = true))
        assertFalse(SleepFade.shouldStart(remainingMs = 31_000, windowMs = 30_000, fading = false, playing = true))
        assertFalse(SleepFade.shouldStart(remainingMs = 29_000, windowMs = 30_000, fading = true, playing = true))
        assertFalse(SleepFade.shouldStart(remainingMs = 29_000, windowMs = 30_000, fading = false, playing = false))
        assertFalse(SleepFade.shouldStart(remainingMs = 0, windowMs = 30_000, fading = false, playing = true))
        assertFalse(SleepFade.shouldStart(remainingMs = 5_000, windowMs = 0, fading = false, playing = true))
    }

    @Test
    fun aFadeThatNoLongerAppliesIsCancelled() {
        assertTrue(SleepFade.shouldCancel(windowMs = 0, fading = true))
        assertFalse(SleepFade.shouldCancel(windowMs = 30_000, fading = true))
        assertFalse(SleepFade.shouldCancel(windowMs = 0, fading = false))
    }

    @Test
    fun restartLevelFollowsTheTimeLeft() {
        // Resumed or seeked mid-fade: pick up where the fade would be now, not from full or zero.
        assertEquals(0.5, SleepFade.restartGain(remainingMs = 15_000, windowMs = 30_000), 1e-9)
        assertEquals(1.0, SleepFade.restartGain(remainingMs = 40_000, windowMs = 30_000), 1e-9)
        assertEquals(0.0, SleepFade.restartGain(remainingMs = 0, windowMs = 30_000), 1e-9)
    }

    @Test
    fun labels() {
        assertEquals("Off", SleepFade.label(0))
        assertEquals("30 s", SleepFade.label(30))
        assertEquals("1 min", SleepFade.label(60))
    }
}
