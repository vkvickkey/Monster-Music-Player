package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class DitherTest {

    private val rate = 44_100
    private val frames = 8192

    /** Quantization error (in LSBs) of a quiet sine, mono 16-bit, for [type]. */
    private fun errorOf(type: Int): FloatArray {
        val scale = 32768f
        val input = FloatArray(frames) { (0.001 * sin(2 * PI * 1000.0 * it / rate)).toFloat() }
        val out = input.copyOf()
        Dither.Quantizer(1, seed = 12345).process(out, frames, 16, type, rate)
        return FloatArray(frames) { (out[it] - input[it]) * scale }
    }

    /** Noise power between [loHz] and [hiHz], by a plain DFT. */
    private fun bandPower(e: FloatArray, loHz: Double, hiHz: Double): Double {
        var total = 0.0
        val first = (loHz * frames / rate).toInt().coerceAtLeast(1)
        val last = (hiHz * frames / rate).toInt()
        for (bin in first..last) {
            var re = 0.0; var im = 0.0
            for (n in e.indices) {
                val a = 2 * PI * bin * n / frames
                re += e[n] * cos(a); im -= e[n] * sin(a)
            }
            total += re * re + im * im
        }
        return total
    }

    @Test
    fun outputStaysOnTheIntegerGrid() {
        for (type in Dither.TYPES) {
            val buf = FloatArray(2000) { ((it % 200) - 100) / 1000f }
            Dither.Quantizer(2).process(buf, 1000, 16, type, rate)
            for (v in buf) {
                val code = v * 32768f
                assertEquals("type $type", Math.round(code).toFloat(), code, 0f)
            }
        }
    }

    @Test
    fun errorIsSmallForFlatTypes() {
        assertTrue(errorOf(Dither.TYPE_RECTANGULAR).all { abs(it) <= 1.0001f })
        assertTrue(errorOf(Dither.TYPE_TRIANGULAR).all { abs(it) <= 1.5001f })
        assertTrue(errorOf(Dither.TYPE_TRIANGULAR_HIGH_PASS).all { abs(it) <= 1.5001f })
    }

    @Test
    fun noiseShapingMovesNoiseOutOfTheMidBand() {
        val flat = bandPower(errorOf(Dither.TYPE_TRIANGULAR), 1500.0, 5000.0)
        val lipshitz = bandPower(errorOf(Dither.TYPE_SHAPED_LIPSHITZ), 1500.0, 5000.0)
        val fWeighted = bandPower(errorOf(Dither.TYPE_SHAPED_F_WEIGHTED), 1500.0, 5000.0)
        assertTrue("lipshitz $lipshitz vs flat $flat", lipshitz < flat * 0.5)
        assertTrue("f-weighted $fWeighted vs flat $flat", fWeighted < flat * 0.5)
        // ...and stays stable: no runaway error.
        assertTrue(errorOf(Dither.TYPE_SHAPED_F_WEIGHTED).all { abs(it) < 40f })
    }

    @Test
    fun shapingFallsBackAtHighRates() {
        assertEquals(Dither.TYPE_TRIANGULAR, Dither.effectiveType(Dither.TYPE_SHAPED_F_WEIGHTED, 96_000))
        assertEquals(Dither.TYPE_SHAPED_LIPSHITZ, Dither.effectiveType(Dither.TYPE_SHAPED_LIPSHITZ, 48_000))
        assertEquals(Dither.DEFAULT_TYPE, Dither.effectiveType(99, 44_100))
    }
}
