package com.madmax.player.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpeedStageTest {

    private fun sine(frames: Int, channels: Int, rate: Int, start: Int): FloatArray =
            FloatArray(frames * channels) { i ->
                val f = start + i / channels
                (0.5 * sin(2 * PI * 440.0 * f / rate)).toFloat()
            }

    @Test
    fun normalSpeedPassesStraightThrough() {
        val s = SpeedStage()
        assertEquals(SpeedStage.PASSTHROUGH, s.process(sine(512, 2, 48_000, 0), 1024, 2, 48_000))
    }

    @Test
    fun doubleSpeedGivesAboutHalfTheSamples() {
        val s = SpeedStage()
        s.setParameters(speed = 2f, pitch = 1f)
        var inFrames = 0
        var outSamples = 0
        repeat(200) {
            val block = sine(1024, 2, 48_000, inFrames)
            val n = s.process(block, block.size, 2, 48_000)
            assertTrue(n >= 0)
            outSamples += n
            inFrames += 1024
        }
        val ratio = (outSamples / 2).toDouble() / inFrames
        assertEquals(0.5, ratio, 0.02)
    }

    @Test
    fun backToNormalSpeedPassesThroughAgain() {
        val s = SpeedStage()
        s.setParameters(1.5f, 1f)
        s.process(sine(1024, 2, 44_100, 0), 2048, 2, 44_100)
        s.setParameters(1f, 1f)
        assertEquals(SpeedStage.PASSTHROUGH, s.process(sine(1024, 2, 44_100, 1024), 2048, 2, 44_100))
    }
}
