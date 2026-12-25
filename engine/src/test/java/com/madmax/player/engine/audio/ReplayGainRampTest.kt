package com.madmax.player.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class ReplayGainRampTest {

    private val rate = 48_000

    private fun ones(frames: Int, channels: Int = 2, level: Float = 1f) = FloatArray(frames * channels) { level }

    @Test
    fun firstBlockAfterResetPlaysAtItsGainAtOnce() {
        val ramp = ReplayGainRamp()
        val buf = ones(256)
        ramp.process(buf, 0, 256, 2, rate, 0.5f, false, 1)
        assertEquals(0.5f, buf[0], 0f)
        assertEquals(0.5f, buf[buf.size - 1], 0f)
    }

    @Test
    fun aNewTrackGainRampsInsteadOfJumping() {
        val ramp = ReplayGainRamp()
        ramp.process(ones(256), 0, 256, 2, rate, 0.5f, false, 1)
        val frames = 2048
        val buf = ones(frames)
        ramp.process(buf, 0, frames, 2, rate, 1.0f, false, 2)
        val rampFrames = rate * ReplayGainRamp.RAMP_MS / 1000
        // Moves in small steps: no frame differs from the previous one by more than one step
        // (plus the float rounding the last step absorbs when it lands exactly on the target).
        val maxStep = 0.5f / rampFrames * 1.05f
        for (f in 1 until frames) {
            val d = abs(buf[f * 2] - buf[(f - 1) * 2])
            assertTrue("frame $f moved by $d (max $maxStep): ${buf[(f - 1) * 2]} -> ${buf[f * 2]}", d <= maxStep)
        }
        assertTrue(buf[0] > 0.5f && buf[0] < 0.51f)
        assertEquals(1.0f, buf[(frames - 1) * 2], 1e-6f)
        // Both channels of a frame get the same gain.
        for (f in 0 until frames) assertEquals(buf[f * 2], buf[f * 2 + 1], 0f)
    }

    @Test
    fun aLateGainForTheSameTrackAlsoRamps() {
        val ramp = ReplayGainRamp()
        ramp.process(ones(64), 0, 64, 2, rate, 1f, false, 7)
        val buf = ones(64)
        ramp.process(buf, 0, 64, 2, rate, 0.25f, false, 7)
        assertTrue(buf[0] > 0.9f)
    }

    @Test
    fun resetMakesTheNextBlockSnap() {
        val ramp = ReplayGainRamp()
        ramp.process(ones(64), 0, 64, 2, rate, 1f, false, 1)
        ramp.reset()
        val buf = ones(64)
        ramp.process(buf, 0, 64, 2, rate, 0.25f, false, 2)
        assertEquals(0.25f, buf[0], 0f)
    }

    @Test
    fun clipGuardLowersABoostedUntaggedTrackSoItStopsClipping() {
        val ramp = ReplayGainRamp()
        val gain = 2f // +6 dB, no peak tag
        val loud = 0.8f // 0.8 * 2 = 1.6: would clip
        ramp.process(ones(512, level = loud), 0, 512, 2, rate, gain, true, 1)
        // After the guard's short ramp, the same audio stays at or below full scale.
        val buf = ones(4096, level = loud)
        ramp.process(buf, 0, 4096, 2, rate, gain, true, 1)
        val tail = buf.copyOfRange(buf.size - 1000, buf.size)
        assertTrue(tail.all { it <= 1f })
        assertEquals(1f, tail.last(), 0.002f)
    }

    @Test
    fun clipGuardLeavesTaggedOrQuietTracksAlone() {
        val tagged = ReplayGainRamp()
        tagged.process(ones(512, level = 0.8f), 0, 512, 2, rate, 2f, false, 1)
        val a = ones(512, level = 0.8f)
        tagged.process(a, 0, 512, 2, rate, 2f, false, 1)
        assertEquals(1.6f, a.last(), 1e-5f)

        val quiet = ReplayGainRamp()
        quiet.process(ones(512, level = 0.3f), 0, 512, 2, rate, 2f, true, 1)
        val b = ones(512, level = 0.3f)
        quiet.process(b, 0, 512, 2, rate, 2f, true, 1)
        assertEquals(0.6f, b.last(), 1e-5f)
    }

    @Test
    fun clipGuardCapIsForgottenAtTheNextTrack() {
        val ramp = ReplayGainRamp()
        ramp.process(ones(512, level = 0.8f), 0, 512, 2, rate, 2f, true, 1)
        ramp.process(ones(4096, level = 0.8f), 0, 4096, 2, rate, 2f, true, 1)
        val buf = ones(4096, level = 0.3f)
        ramp.process(buf, 0, 4096, 2, rate, 2f, true, 2)
        assertEquals(0.6f, buf.last(), 1e-5f)
    }

    @Test
    fun heldAudioKeepsTheLastGain() {
        val ramp = ReplayGainRamp()
        ramp.process(ones(64), 0, 64, 2, rate, 0.5f, false, 1)
        val tail = ones(32)
        ramp.processHeld(tail, 0, 32, 2, rate)
        assertEquals(0.5f, tail.last(), 0f)
    }

    @Test
    fun onlyTheGivenRangeIsTouched() {
        val ramp = ReplayGainRamp()
        val buf = ones(10)
        ramp.process(buf, 4, 3, 2, rate, 0.5f, false, 1)
        assertEquals(1f, buf[3], 0f)
        assertEquals(0.5f, buf[4], 0f)
        assertEquals(0.5f, buf[9], 0f)
        assertEquals(1f, buf[10], 0f)
    }
}
