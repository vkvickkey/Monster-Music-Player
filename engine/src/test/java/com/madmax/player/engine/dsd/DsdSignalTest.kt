package com.madmax.player.engine.dsd

import com.madmax.player.core.signal.SignalAnalysis
import com.madmax.player.core.signal.SignalGen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/** THD+N and aliasing of MadMax's DSD to PCM converter, measured like the in-app signal test. */
class DsdSignalTest {

    private val dsd64 = 2_822_400
    private val out = 88_200
    private val n = 16_384

    /** Second-order sigma-delta modulator of [signal] (a function of time in seconds), mono, MSB first. */
    private fun modulate(bytes: Int, signal: (Double) -> Double): ByteArray {
        val dsd = ByteArray(bytes)
        var i1 = 0.0
        var i2 = 0.0
        var y = 0.0
        for (b in 0 until bytes) {
            var v = 0
            for (bit in 0 until 8) {
                val x = signal((b * 8 + bit).toDouble() / dsd64)
                i1 += x - y
                i2 += i1 - y
                y = if (i2 >= 0) 1.0 else -1.0
                v = (v shl 1) or (if (y > 0) 1 else 0)
            }
            dsd[b] = v.toByte()
        }
        return dsd
    }

    /** Converts to PCM and returns [n] samples after the filters have settled. */
    private fun convert(dsd: ByteArray): DoubleArray {
        val decoder = DsdBitDecoder(1, dsd64, out)
        val pcm = FloatArray(decoder.maxOutputFrames(dsd.size))
        val got = decoder.process(dsd, 0, dsd.size, pcm)
        assertTrue(got >= n + 2000)
        return SignalGen.channel(pcm, 1, 0, got - n, n)
    }

    private val bytes = (n + 3000) * (dsd64 / 8 / out)

    @Test
    fun aDsd64SineComesOutClean() {
        val f = SignalAnalysis.coherent(1000.0, out, n)
        val r = SignalAnalysis.thdN(convert(modulate(bytes) { 0.5 * sin(2 * PI * f * it) }), out, f)
        assertEquals(-6.02, r.fundamentalDb, 0.05)
        // Limited by this test's simple second-order modulator, not by the converter.
        assertTrue("THD+N ${r.thdnDb}", r.thdnDb < -70)
    }

    @Test
    fun anUltrasonicToneDoesNotFoldIntoTheAudioBand() {
        // 76.4 kHz would fold to 11.8 kHz at 88.2 kHz output; the filters must remove it.
        val alias = SignalAnalysis.coherent(11_800.0, out, n)
        val ultra = out - alias
        val tone = SignalAnalysis.coherent(1000.0, out, n) // coherent, so it can't leak into the alias bin
        val pcm = convert(modulate(bytes) { 0.25 * sin(2 * PI * ultra * it) + 0.25 * sin(2 * PI * tone * it) })
        val folded = SignalAnalysis.toneDb(pcm, out, alias)
        // The ultrasonic tone was −12 dB; what folds back must be at least 98 dB below it.
        assertTrue("folded $folded dB", folded < -12 - 98)
    }
}
