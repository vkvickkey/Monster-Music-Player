package com.madmax.player.core.dsp

/**
 * Per-sample fade used when an output stage (crossfeed, mono, limiter release) switches,
 * so the change is a 20 ms glide instead of a click. The native engine mirrors this.
 */
object StageRamp {

    const val RAMP_MS = 20

    /** Amount the mix moves per sample to go from 0 to 1 in [RAMP_MS]. */
    fun step(sampleRate: Int): Float = 1f / (sampleRate * (RAMP_MS / 1000f))

    /** Moves [current] toward [target] by at most [step], never past it. */
    fun advance(current: Float, target: Float, step: Float): Float = when {
        current < target -> minOf(current + step, target)
        current > target -> maxOf(current - step, target)
        else -> current
    }
}
