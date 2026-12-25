package com.madmax.player.core.signal

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin

/**
 * Test signals for MadMax's signal tests: sine, exponential sweep, white noise and impulse,
 * in double precision. 1.0 is digital full scale.
 */
object SignalGen {

    /** [n] samples of a sine of amplitude [amp] at [freq] Hz. */
    fun sine(rate: Int, freq: Double, n: Int, amp: Double, phase: Double = 0.0): DoubleArray =
        DoubleArray(n) { amp * sin(2.0 * PI * freq * it / rate + phase) }

    /**
     * Exponential sine sweep from [f0] to [f1] Hz over [n] samples (Farina's swept sine): equal
     * energy per octave, so every part of the band is measured.
     */
    fun logSweep(rate: Int, f0: Double, f1: Double, n: Int, amp: Double): DoubleArray {
        val t = n.toDouble() / rate
        val k = ln(f1 / f0)
        return DoubleArray(n) { i ->
            val time = i.toDouble() / rate
            amp * sin(2.0 * PI * f0 * t / k * (exp(time / t * k) - 1.0))
        }
    }

    /** White noise, uniform in [-amp, amp], the same for the same [seed] (xorshift32). */
    fun whiteNoise(n: Int, amp: Double, seed: Int = 0x2545F491): DoubleArray {
        var s = if (seed == 0) 1 else seed
        return DoubleArray(n) {
            s = s xor (s shl 13)
            s = s xor (s ushr 17)
            s = s xor (s shl 5)
            amp * ((s.toUInt().toDouble() / 4294967295.0) * 2.0 - 1.0)
        }
    }

    /** A single sample of [amp] at [at], silence elsewhere. */
    fun impulse(n: Int, at: Int, amp: Double = 1.0): DoubleArray = DoubleArray(n).also { it[at] = amp }

    /** The same signal on every one of [channels], interleaved, as float. */
    fun interleave(x: DoubleArray, channels: Int): FloatArray {
        val out = FloatArray(x.size * channels)
        for (i in x.indices) for (c in 0 until channels) out[i * channels + c] = x[i].toFloat()
        return out
    }

    /** Channel [ch] of interleaved [x], [n] frames from frame [from]. */
    fun channel(x: FloatArray, channels: Int, ch: Int, from: Int, n: Int): DoubleArray =
        DoubleArray(n) { x[(from + it) * channels + ch].toDouble() }
}
