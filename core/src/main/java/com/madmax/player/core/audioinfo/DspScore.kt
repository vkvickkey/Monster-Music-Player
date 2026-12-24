package com.madmax.player.core.audioinfo

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * How much MadMax's processing changes the sound, 0 (untouched) to 100. The opposite view to
 * the Fidelity score: Fidelity asks how close the output is to the file, this asks how much
 * was done to it on purpose. Weights are MadMax's own.
 */
object DspScore {

    data class Input(
            val eqActive: Boolean,
            val eqMaxAbsDb: Float,
            val toneMaxAbsDb: Float,
            val preampDb: Float,
            val stereoWidthPercent: Int,
            val balance: Float,
            val limiter: Boolean,
            val resampling: Boolean,
            val replayGainDb: Float,
            val dvcActive: Boolean,
            val systemEffects: Boolean,
            /** Active stage names from the DSP engine (Clarity, Spatial, Leveler, Bass, ...). */
            val effects: List<String> = emptyList()
    )

    /** Sound effects not already weighed by the fields above. */
    private val SOUND_EFFECTS = setOf("Clarity", "Spatial", "Leveler", "Bass", "Loudness", "Reverb", "Crossfeed", "Saturation")

    private const val FLAT = 0.05f

    fun evaluate(i: Input): Int {
        var score = 0f
        if (i.eqActive) score += min(30f, 6f + abs(i.eqMaxAbsDb) * 2f)
        if (abs(i.toneMaxAbsDb) >= FLAT) score += min(15f, 4f + abs(i.toneMaxAbsDb) * 1.5f)
        if (abs(i.preampDb) >= FLAT) score += min(5f, 1f + abs(i.preampDb) / 2f)
        if (i.stereoWidthPercent != 100) score += min(10f, 3f + abs(i.stereoWidthPercent - 100) / 10f)
        if (abs(i.balance) >= 0.005f) score += min(5f, 1f + abs(i.balance) * 10f)
        if (i.limiter) score += 5f
        if (i.resampling) score += 10f
        if (abs(i.replayGainDb) >= FLAT) score += 5f
        if (i.dvcActive) score += 3f
        if (i.systemEffects) score += 15f
        score += min(32f, 8f * i.effects.count { it in SOUND_EFFECTS })
        return score.roundToInt().coerceIn(0, 100)
    }
}
