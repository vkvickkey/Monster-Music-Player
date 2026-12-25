package com.madmax.player.engine.audio

import kotlin.math.tanh

/**
 * The last stage of MadMax's post-mix chain: keeps float samples inside full scale.
 *
 * Samples up to [KNEE] (−0.18 dBFS) pass bit-for-bit unchanged, so normal music is never
 * altered. Only true overs, such as two loud tracks overlapping in a crossfade or a big EQ boost
 * with the limiter off, are rounded off smoothly instead of being hard-clipped by the output.
 * It replaces the mixer's old 16-bit soft clip, which bent everything above −1.4 dBFS.
 */
object PeakGuard {
    const val KNEE = 0.98f
    private const val ROOM = 1f - KNEE

    fun process(samples: FloatArray, count: Int) {
        for (i in 0 until count) {
            val x = samples[i]
            if (x > KNEE) {
                samples[i] = KNEE + ROOM * tanh((x - KNEE) / ROOM) * 0.999f
            } else if (x < -KNEE) {
                samples[i] = -(KNEE + ROOM * tanh((-x - KNEE) / ROOM) * 0.999f)
            }
        }
    }
}
