package com.madmax.player.analysis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Checks against the EBU Tech 3341 (loudness) and Tech 3342 (LRA) reference signals, which
 * are 1 kHz stereo sines at given levels, and the BS.1770 K-weighting coefficient table.
 */
class LoudnessMeterTest {

    private val rate = 48_000

    /** Stereo 1 kHz sine segments: (dBFS, seconds). Channels identical. */
    private fun sine(vararg segments: Pair<Double, Double>, freq: Double = 1000.0, phase: Double = 0.0,
                     invertRight: Boolean = false): FloatArray {
        val total = segments.sumOf { (it.second * rate).toInt() }
        val out = FloatArray(total * 2)
        var n = 0
        for ((db, seconds) in segments) {
            val amp = 10.0.pow(db / 20.0)
            repeat((seconds * rate).toInt()) {
                val v = (amp * sin(2 * PI * freq * n / rate + phase)).toFloat()
                out[2 * n] = v
                out[2 * n + 1] = if (invertRight) -v else v
                n++
            }
        }
        return out
    }

    private fun silence(seconds: Double) = FloatArray((seconds * rate).toInt() * 2)

    private fun measure(samples: FloatArray): LoudnessMeter =
        LoudnessMeter(rate, 2).also { it.process(samples) }

    @Test
    fun kWeighting_matchesBs1770TableAt48k() {
        val shelf = LoudnessMeter.Biquad.highShelf(48_000)
        assertEquals(1.53512485958697, shelf.b0, 1e-6)
        assertEquals(-2.69169618940638, shelf.b1, 1e-6)
        assertEquals(1.19839281085285, shelf.b2, 1e-6)
        assertEquals(-1.69065929318241, shelf.a1, 1e-6)
        assertEquals(0.73248077421585, shelf.a2, 1e-6)
        val hp = LoudnessMeter.Biquad.highPass(48_000)
        assertEquals(-1.99004745483398, hp.a1, 1e-6)
        assertEquals(0.99007225036621, hp.a2, 1e-6)
    }

    @Test
    fun tech3341_case1_minus23() {
        val m = measure(sine(-23.0 to 20.0))
        assertEquals(-23.0, m.integratedLufs, 0.1)
        assertEquals(-23.0, m.maxMomentaryLufs, 0.1)
        assertEquals(-23.0, m.maxShortTermLufs, 0.1)
    }

    @Test
    fun tech3341_case2_minus33() {
        assertEquals(-33.0, measure(sine(-33.0 to 20.0)).integratedLufs, 0.1)
    }

    @Test
    fun tech3341_case3_relativeGate() {
        val m = measure(sine(-36.0 to 10.0, -23.0 to 60.0, -36.0 to 10.0))
        assertEquals(-23.0, m.integratedLufs, 0.1)
    }

    @Test
    fun tech3341_case4_absoluteAndRelativeGate() {
        val m = measure(sine(-72.0 to 10.0, -36.0 to 10.0, -23.0 to 60.0, -36.0 to 10.0, -72.0 to 10.0))
        assertEquals(-23.0, m.integratedLufs, 0.1)
    }

    @Test
    fun tech3342_lra_cases() {
        assertEquals(10.0, measure(sine(-20.0 to 20.0, -30.0 to 20.0)).loudnessRangeLu, 1.0)
        assertEquals(5.0, measure(sine(-20.0 to 20.0, -15.0 to 20.0)).loudnessRangeLu, 1.0)
        assertEquals(20.0, measure(sine(-40.0 to 20.0, -20.0 to 20.0)).loudnessRangeLu, 1.0)
    }

    @Test
    fun silence_isNegativeInfinity() {
        val m = measure(silence(5.0))
        assertTrue(m.integratedLufs.isInfinite() && m.integratedLufs < 0)
        assertEquals(0.0, m.loudnessRangeLu, 0.0)
    }

    @Test
    fun suggestedGain_targetsMinus18_withPeakCeiling() {
        assertEquals(5.0, LoudnessMeter.suggestedGainDb(-23.0, -20.0)!!, 1e-9)
        // −10 LUFS needs −8 dB; the true-peak ceiling allows +2 dB, so −8 wins.
        assertEquals(-8.0, LoudnessMeter.suggestedGainDb(-10.0, -3.0)!!, 1e-9)
        // Quiet but peaky: loudness wants +10, ceiling allows only +0.5.
        assertEquals(0.5, LoudnessMeter.suggestedGainDb(-28.0, -1.5)!!, 1e-9)
    }

    @Test
    fun truePeak_findsInterSamplePeak() {
        // 12 kHz at 48 kHz with a 45° phase: samples hit ±0.707·A, the waveform peaks at A.
        val signal = sine(-6.0206 to 1.0, freq = 12_000.0, phase = PI / 4)
        val samplePeak = signal.maxOf { kotlin.math.abs(it) }
        val tp = TruePeakMeter(rate, 2).also { it.process(signal) }
        assertEquals(0.3536, samplePeak.toDouble(), 0.001)
        assertEquals(-6.02, tp.truePeakDbtp, 0.2)
    }

    @Test
    fun truePeak_lowFrequencyMatchesAmplitude() {
        val tp = TruePeakMeter(rate, 2).also { it.process(sine(-3.0 to 1.0, freq = 997.0)) }
        assertEquals(-3.0, tp.truePeakDbtp, 0.05)
    }

    @Test
    fun truePeak_constantInputKeepsLevel() {
        // Smooth 100 ms raised-cosine ramp into a constant 0.5. An abrupt step would
        // (correctly) overshoot because of Gibbs ringing; a smooth ramp must not.
        val ramp = 4800
        val frames = ramp + 9600
        val dc = FloatArray(2 * frames) { i ->
            val n = i / 2
            if (n < ramp) (0.25 * (1 - kotlin.math.cos(PI * n / ramp))).toFloat() else 0.5f
        }
        val tp = TruePeakMeter(rate, 2).also { it.process(dc) }
        assertEquals(0.5, tp.peaks[0], 1e-3)
    }

    @Test
    fun stereo_identicalAndInverted() {
        val same = StereoMeter(rate, 2).also { it.process(sine(-10.0 to 1.0)) }
        assertEquals(1.0, same.correlation!!, 1e-9)
        assertTrue(same.identicalChannels)
        assertFalse(same.reversedPolarity)

        val inv = StereoMeter(rate, 2).also { it.process(sine(-10.0 to 1.0, invertRight = true)) }
        assertEquals(-1.0, inv.correlation!!, 1e-9)
        assertTrue(inv.reversedPolarity)
        assertFalse(inv.identicalChannels)
    }

    @Test
    fun silence_leadingAndTrailing() {
        val signal = silence(1.0) + sine(-20.0 to 2.0) + silence(0.5)
        val m = StereoMeter(rate, 2).also { it.process(signal) }
        assertEquals(1000.0, m.leadingSilenceMs.toDouble(), 10.0)
        assertEquals(500.0, m.trailingSilenceMs.toDouble(), 10.0)
    }
}
