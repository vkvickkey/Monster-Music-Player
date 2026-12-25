package com.madmax.player.core.signal

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The textbook answer for MadMax's bass and treble controls: the response of an RBJ
 * ("Audio EQ Cookbook", Robert Bristow-Johnson) low or high shelf with corner [f0], [gainDb] and
 * [q] at sample rate [fs]. The signal test compares the real native shelves against it.
 */
object ShelfReference {

    /** Gain in dB at [f] Hz. [low]: low shelf (bass), else high shelf (treble). */
    fun gainDb(low: Boolean, f0: Double, gainDb: Double, q: Double, fs: Double, f: Double): Double {
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2.0 * PI * f0 / fs
        val cw = cos(w0)
        val alpha = sin(w0) / (2.0 * q)
        val t = 2.0 * sqrt(a) * alpha
        val b0: Double; val b1: Double; val b2: Double; val a0: Double; val a1: Double; val a2: Double
        if (low) {
            b0 = a * ((a + 1) - (a - 1) * cw + t)
            b1 = 2 * a * ((a - 1) - (a + 1) * cw)
            b2 = a * ((a + 1) - (a - 1) * cw - t)
            a0 = (a + 1) + (a - 1) * cw + t
            a1 = -2 * ((a - 1) + (a + 1) * cw)
            a2 = (a + 1) + (a - 1) * cw - t
        } else {
            b0 = a * ((a + 1) + (a - 1) * cw + t)
            b1 = -2 * a * ((a - 1) + (a + 1) * cw)
            b2 = a * ((a + 1) + (a - 1) * cw - t)
            a0 = (a + 1) - (a - 1) * cw + t
            a1 = 2 * ((a - 1) - (a + 1) * cw)
            a2 = (a + 1) - (a - 1) * cw - t
        }
        return biquadDb(b0, b1, b2, a0, a1, a2, 2.0 * PI * f / fs)
    }

    /** |H(e^jw)| in dB of (b0 + b1 z^-1 + b2 z^-2) / (a0 + a1 z^-1 + a2 z^-2). */
    fun biquadDb(b0: Double, b1: Double, b2: Double, a0: Double, a1: Double, a2: Double, w: Double): Double {
        val nr = b0 + b1 * cos(w) + b2 * cos(2 * w)
        val ni = -(b1 * sin(w) + b2 * sin(2 * w))
        val dr = a0 + a1 * cos(w) + a2 * cos(2 * w)
        val di = -(a1 * sin(w) + a2 * sin(2 * w))
        return 10.0 * log10((nr * nr + ni * ni) / (dr * dr + di * di))
    }
}
