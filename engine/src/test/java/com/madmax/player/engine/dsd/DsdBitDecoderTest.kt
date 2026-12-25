package com.madmax.player.engine.dsd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class DsdBitDecoderTest {

    private val dsd64 = 2_822_400

    /** Second-order sigma-delta modulator: [frames] DSD bytes per channel of a sine, MSB first. */
    private fun dsdSine(rate: Int, freq: Double, amp: Double, bytes: Int, channels: Int): ByteArray {
        val out = ByteArray(bytes * channels)
        for (c in 0 until channels) {
            var i1 = 0.0
            var i2 = 0.0
            var y = 0.0
            for (b in 0 until bytes) {
                var v = 0
                for (bit in 0 until 8) {
                    val n = b * 8 + bit
                    val x = amp * sin(2 * PI * freq * n / rate)
                    i1 += x - y
                    i2 += i1 - y
                    y = if (i2 >= 0) 1.0 else -1.0
                    v = (v shl 1) or (if (y > 0) 1 else 0)
                }
                out[b * channels + c] = v.toByte()
            }
        }
        return out
    }

    /** Amplitude of [freq] in channel [ch] of [x] from frame [from], by projecting on sin and cos. */
    private fun amplitude(x: FloatArray, channels: Int, ch: Int, from: Int, to: Int, freq: Double, rate: Int): Double {
        var s = 0.0
        var c = 0.0
        for (f in from until to) {
            val a = 2 * PI * freq * f / rate
            s += x[f * channels + ch] * sin(a)
            c += x[f * channels + ch] * cos(a)
        }
        val n = (to - from) / 2.0
        return sqrt(s * s + c * c) / n
    }

    @Test
    fun outputRatesFollowTheDsdFamily() {
        assertEquals(176_400, DsdBitDecoder.outputRateFor(dsd64, 176_400))
        assertEquals(88_200, DsdBitDecoder.outputRateFor(dsd64, 88_200))
        assertEquals(176_400, DsdBitDecoder.outputRateFor(dsd64 * 8, 176_400)) // DSD512
        assertEquals(192_000, DsdBitDecoder.outputRateFor(3_072_000, 176_400)) // 48 kHz family
        assertEquals(96_000, DsdBitDecoder.outputRateFor(3_072_000, 88_200))
    }

    @Test
    fun lookupTablesMatchPlainBitConvolution() {
        val d = DsdBitDecoder(2, dsd64, 176_400)
        val bytes = 300
        val src = ByteArray(bytes * 2) { ((it * 37 + 11) xor (it shr 3)).toByte() }
        val out = FloatArray(bytes * 2)
        d.stage1(src, 0, bytes, out)
        val h = d.stage1Coeffs
        val taps = h.size
        for (c in 0 until 2) {
            // Bit sequence with the idle history in front, as the decoder starts.
            val pre = taps / 8
            val bits = DoubleArray((pre + bytes) * 8)
            for (b in 0 until pre + bytes) {
                val v = if (b < pre) DsdBitDecoder.IDLE else src[(b - pre) * 2 + c].toInt() and 0xFF
                for (i in 0 until 8) bits[b * 8 + i] = if ((v shr (7 - i)) and 1 == 1) 1.0 else -1.0
            }
            for (n in 0 until bytes) {
                val m = (pre + n) * 8 + 7
                var y = 0.0
                for (j in 0 until taps) y += h[j] * bits[m - j]
                assertEquals("ch $c byte $n", y, out[n * 2 + c].toDouble(), 2e-5)
            }
        }
    }

    @Test
    fun dsdSilenceIsSilentAndFullModulationIsFullScale() {
        val d = DsdBitDecoder(1, dsd64, 176_400)
        val idle = ByteArray(20_000) { DsdBitDecoder.IDLE.toByte() }
        val out = FloatArray(d.maxOutputFrames(idle.size))
        val n = d.process(idle, 0, idle.size, out)
        assertEquals(idle.size * 8 / 16, n)
        for (i in 0 until n) assertTrue("idle $i = ${out[i]}", abs(out[i]) < 1e-5f)

        val d2 = DsdBitDecoder(1, dsd64, 176_400)
        val ones = ByteArray(20_000) { 0xFF.toByte() }
        val n2 = d2.process(ones, 0, ones.size, out)
        for (i in 500 until n2) assertEquals(1.0, out[i].toDouble(), 1e-5)
    }

    @Test
    fun aSineComesThroughAtItsLevel() {
        for ((target, rate) in listOf(176_400 to dsd64, 88_200 to dsd64, 176_400 to dsd64 * 4)) {
            val bytes = rate / 8 / 10 // 0.1 s
            val src = dsdSine(rate, 1_000.0, 0.5, bytes, 2)
            val d = DsdBitDecoder(2, rate, target)
            val out = FloatArray(d.maxOutputFrames(bytes) * 2)
            val n = d.process(src, 0, bytes, out)
            for (ch in 0 until 2) {
                val a = amplitude(out, 2, ch, n / 5, n / 5 + target / 100 * 5, 1_000.0, target)
                val db = 20 * log10(a / 0.5)
                assertTrue("DSD $rate → $target ch $ch: level $db dB", abs(db) < 0.05)
            }
        }
    }

    @Test
    fun streamingInPiecesMatchesOneCall() {
        val bytes = 6_000
        val src = dsdSine(dsd64, 3_000.0, 0.4, bytes, 2)
        val one = DsdBitDecoder(2, dsd64, 88_200)
        val a = FloatArray(one.maxOutputFrames(bytes) * 2)
        val na = one.process(src, 0, bytes, a)

        val parts = DsdBitDecoder(2, dsd64, 88_200)
        val b = FloatArray(a.size)
        var nb = 0
        var pos = 0
        for (len in intArrayOf(5, 1_000, 333, 4_662)) {
            val tmp = FloatArray(parts.maxOutputFrames(len) * 2)
            val k = parts.process(src, pos * 2, len, tmp)
            System.arraycopy(tmp, 0, b, nb * 2, k * 2)
            nb += k
            pos += len
        }
        assertEquals(na, nb)
        for (i in 0 until na * 2) assertEquals(a[i], b[i], 0f)
    }

    @Test
    fun stageOneStopsEverythingThatWouldAlias() {
        for ((rate, target) in listOf(dsd64 to 176_400, dsd64 to 88_200, dsd64 * 8 to 88_200)) {
            val d = DsdBitDecoder(1, rate, target)
            val h = d.stage1Coeffs
            val r1 = rate / 8.0
            // Everything from R1 - Fo/2 up folds into [0, Fo/2] after ÷8.
            var f = (r1 - target / 2.0) / rate
            while (f < 0.5) {
                val db = DsdFilterDesign.responseDb(h, f)
                assertTrue("DSD $rate → $target at ${f * rate} Hz: $db dB", db < -119.0)
                f += 0.003
            }
            assertTrue(abs(DsdFilterDesign.responseDb(h, 20_000.0 / rate)) < 0.001)
        }
    }
}
