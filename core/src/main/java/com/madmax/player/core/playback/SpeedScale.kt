package com.madmax.player.core.playback

import kotlin.math.ln
import kotlin.math.pow

/**
 * Playback speed range and the mapping between the speed knob (0..100) and the speed.
 *
 * The knob is logarithmic on both sides of the centre: 0 = [MIN_SPEED], 50 = 1.0x and
 * 100 = [MAX_SPEED]. The two halves use different bases so the centre stays at 1.0x while
 * the range is 0.5x–3.0x, the same range as Poweramp's tempo control.
 */
object SpeedScale {

    const val MIN_SPEED = 0.5f
    const val MAX_SPEED = 3.0f

    /**
     * Highest speed while pitch is locked to speed. Pitch is limited to ±12 semitones,
     * which is 0.5x–2.0x in the tape-speed relationship.
     */
    const val MAX_LOCKED_SPEED = 2.0f

    private const val CENTRE = 50f

    fun clamp(speed: Float): Float = speed.coerceIn(MIN_SPEED, MAX_SPEED)

    fun knobToSpeed(knob: Float): Float {
        val k = knob.coerceIn(0f, 100f)
        val base = if (k <= CENTRE) 1f / MIN_SPEED else MAX_SPEED
        return clamp(base.pow((k - CENTRE) / CENTRE))
    }

    fun speedToKnob(speed: Float): Float {
        val s = clamp(speed)
        val base = if (s <= 1f) 1f / MIN_SPEED else MAX_SPEED
        return (CENTRE + CENTRE * ln(s) / ln(base)).coerceIn(0f, 100f)
    }
}
