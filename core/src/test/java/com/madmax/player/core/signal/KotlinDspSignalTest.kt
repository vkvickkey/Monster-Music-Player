package com.madmax.player.core.signal

import com.madmax.player.core.dsp.Dither
import com.madmax.player.core.output.OutputPcmFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Signal tests of the Kotlin halves of MadMax's output path (the dither/quantizer that mirrors
 * the native one, and the integer conversions). The native code itself is measured on the phone
 * by the in-app signal test.
 */
class KotlinDspSignalTest {

    private val rate = 44_100
    private val n = 1 shl 16

    private fun quantize(x: DoubleArray, bits: Int, type: Int): FloatArray {
        val buf = SignalGen.interleave(x, 1)
        Dither.Quantizer(1).process(buf, buf.size, bits, type, rate)
        return buf
    }

    private fun toDouble(x: FloatArray) = DoubleArray(x.size) { x[it].toDouble() }

    @Test
    fun tpdfOnSilenceIsHalfAnLsbRmsOnTheGrid() {
        // TPDF: rounding noise (LSB²/12) plus dither (LSB²/6) = LSB²/4, so −96.33 dB at 16 bit.
        val out = quantize(DoubleArray(n), 16, Dither.TYPE_TRIANGULAR)
        assertTrue(SignalAnalysis.onGrid(out, 16))
        assertEquals(-96.33, SignalAnalysis.rmsDb(toDouble(out)), 0.3)
        val out24 = quantize(DoubleArray(n), 24, Dither.TYPE_TRIANGULAR)
        assertTrue(SignalAnalysis.onGrid(out24, 24))
        assertEquals(-144.49, SignalAnalysis.rmsDb(toDouble(out24)), 0.3)
    }

    @Test
    fun ditheredSixteenBitThdnIsTheTheoreticalNoiseFloor() {
        val f = SignalAnalysis.coherent(997.0, rate, n)
        val out = quantize(SignalGen.sine(rate, f, n, 0.891), 16, Dither.TYPE_TRIANGULAR) // −1 dBFS
        val r = SignalAnalysis.thdN(toDouble(out), rate, f)
        // −1 dBFS sine (−4.0 dB rms) over −96.3 dB of noise, of which 20 Hz–20 kHz of the
        // 22.05 kHz band holds −96.8 dB: −92.7 dB.
        assertEquals(-92.7, r.thdnDb, 0.5)
        assertEquals(-1.0, r.fundamentalDb, 0.01)
    }

    @Test
    fun ditherTurnsLowLevelDistortionIntoNoise() {
        // A −90 dBFS sine is a few LSBs: plain rounding makes harmonics, TPDF leaves only noise.
        val f = SignalAnalysis.coherent(1000.0, rate, n)
        val x = SignalGen.sine(rate, f, n, Math.pow(10.0, -90.0 / 20))
        val plain = DoubleArray(n) { Math.rint(x[it] * 32768) / 32768 }
        val dithered = toDouble(quantize(x, 16, Dither.TYPE_TRIANGULAR))
        val spurPlain = SignalAnalysis.thdN(plain, rate, f).worstSpurDb
        val spurDither = SignalAnalysis.thdN(dithered, rate, f).worstSpurDb
        assertTrue("plain $spurPlain, dithered $spurDither", spurPlain > -20 && spurDither < spurPlain - 15)
    }

    @Test
    fun noiseShapingMovesTheNoiseAboveTheMidrange() {
        val out = toDouble(quantize(DoubleArray(n), 16, Dither.TYPE_SHAPED_SHIBATA))
        val p = SignalAnalysis.powerSpectrum(out, SignalAnalysis.Window.RECTANGULAR)
        val bin = rate.toDouble() / n
        fun band(lo: Double, hi: Double) = (lo / bin).toInt().let { a -> (a until (hi / bin).toInt()).sumOf { p[it] } / ((hi - lo) / bin) }
        // Less noise where the ear is most sensitive (2–5 kHz) than near the top of the band.
        assertTrue(band(2000.0, 5000.0) * 10 < band(17_000.0, 20_000.0))
    }

    @Test
    fun integerConversionsAreBitExact() {
        // Every 24-bit code survives float → 24-bit, and every 16-bit code too.
        val codes = SignalGen.whiteNoise(100_000, 8_388_607.0).map { Math.rint(it).toInt() } + listOf(-8_388_608, 8_388_607, 0, 1, -1)
        for (c in codes) assertEquals(c, OutputPcmFormat.toInt24((c / 8_388_608.0).toFloat()))
        for (c in -32_768..32_767) assertEquals(c shl 8, OutputPcmFormat.toInt24((c / 32_768.0).toFloat()))
        // 32-bit integers hold every float sample from 2^-8 up exactly (24-bit mantissa), and
        // smaller ones to the nearest code.
        for (v in SignalGen.whiteNoise(100_000, 0.999)) {
            val x = v.toFloat()
            val exact = x.toDouble() * 2_147_483_648.0
            assertEquals(exact, OutputPcmFormat.toInt32(x).toDouble(), if (Math.abs(x) >= 1f / 256) 0.0 else 0.5)
        }
    }
}
