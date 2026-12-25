package com.madmax.player.core.dsp

import kotlin.math.abs

/**
 * Left/right balance: centre leaves both channels exactly as they are, and moving away from
 * centre only lowers the far channel, linearly, down to silence at the end
 * (pan +0.5: left × 0.5, i.e. −6 dB; pan +1: left silent). The near channel is never raised.
 *
 * This replaces a constant-power pan law (cos/sin of a quarter turn), which put both
 * channels at 0.707 (−3 dB) at centre, so every stereo track played 3 dB quieter with the
 * balance untouched. The native engine (`nativeDspSetBalance` in dsp-engine.cpp) uses this
 * same law; changes glide over [StageRamp.RAMP_MS] so moving the knob does not click.
 */
object BalanceLaw {

    /** Pan in [-1, 1]: −1 full left, 0 centre, +1 full right. Out-of-range values are clamped. */
    fun leftGain(pan: Float): Float {
        val p = pan.coerceIn(-1f, 1f)
        return if (p > 0f) 1f - p else 1f
    }

    fun rightGain(pan: Float): Float {
        val p = pan.coerceIn(-1f, 1f)
        return if (p < 0f) 1f + p else 1f
    }

    /** True when the balance changes nothing (both gains are 1). */
    fun isNeutral(pan: Float): Boolean = abs(pan) < NEUTRAL_EPSILON

    /** Same tolerance as the native engine's kPanEpsilon. */
    const val NEUTRAL_EPSILON = 0.0001f
}
