package com.madmax.player.engine.dsd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class DsdRemasterTest {

    private val rate = 176_400

    private fun tone(freq: Double, amp: Double, frames: Int, channels: Int) =
        FloatArray(frames * channels) { i -> (amp * sin(2 * PI * freq * (i / channels) / rate)).toFloat() }

    /** DoP floats of channel [ch] → ±1 DSD samples, oldest first. */
    private fun unpack(dop: FloatArray, frames: Int, channels: Int, ch: Int): FloatArray {
        val out = FloatArray(frames * 16)
        for (f in 0 until frames) {
            val word = (dop[f * channels + ch] * 8388608f).toInt() and 0xFFFF
            for (b in 0 until 16) out[f * 16 + b] = if ((word shr (15 - b)) and 1 == 1) 1f else -1f
        }
        return out
    }

    @Test
    fun outputIsAlwaysValidDop() {
        val r = DsdRemaster(2)
        val frames = 4_096
        for (input in listOf(FloatArray(frames * 2), tone(1_000.0, 1.0, frames, 2), FloatArray(frames * 2) { 3f })) {
            val out = FloatArray(frames * 2)
            r.process(input, frames, out)
            assertTrue(DopDetector.isDop(out, 0, frames, 2))
        }
        assertEquals(0, r.resets)
    }

    @Test
    fun aToneComesBackAtHalfLevelWithLowNoise() {
        val frames = 44_100
        val input = tone(1_000.0, 1.0, frames, 1)
        val dop = FloatArray(frames)
        val r = DsdRemaster(1)
        r.process(input, frames, dop)
        assertEquals(0, r.resets)

        // Back to 22.05 kHz PCM (DSD64 ÷ 128). The narrow band keeps the modulator's own noise
        // above 20 kHz, which is meant to be there, out of the measurement.
        val dsd = unpack(dop, frames, 1, 0)
        val dec = DsdPcmDecimator(1, 128)
        val pcm = FloatArray(dec.maxOutputFrames(dsd.size))
        val n = dec.process(dsd, dsd.size, pcm)

        // Least-squares fit of a 1 kHz sine over the settled part; the rest is noise + distortion.
        // 4,410 samples = exactly 200 cycles at 22.05 kHz, so sine and cosine are orthogonal.
        val from = 1_000
        val to = from + 4_410
        assertTrue(n >= to)
        var ss = 0.0; var sc = 0.0
        for (i in from until to) {
            val w = 2 * PI * 1_000.0 * i / 22_050
            ss += pcm[i] * sin(w); sc += pcm[i] * cos(w)
        }
        val a = 2 * ss / (to - from); val b = 2 * sc / (to - from)
        val amp = sqrt(a * a + b * b)
        var res = 0.0
        for (i in from until to) {
            val w = 2 * PI * 1_000.0 * i / 22_050
            val e = pcm[i] - (a * sin(w) + b * cos(w))
            res += e * e
        }
        val residualRms = sqrt(res / (to - from))
        assertEquals(DsdRemaster.INPUT_GAIN, amp, 0.005)
        // Below −100 dB relative to the tone's RMS (0.354); the simulation gives about −124 dB.
        assertTrue("residual $residualRms", residualRms < 0.354 * 1e-5)
    }
}
