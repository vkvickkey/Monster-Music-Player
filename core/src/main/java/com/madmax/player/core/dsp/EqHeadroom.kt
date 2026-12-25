package com.madmax.player.core.dsp

import kotlin.math.max
import kotlin.math.pow

/**
 * Smooth EQ near max volume (Settings > Audio > Volume > Smooth EQ At High Volume).
 *
 * An EQ that boosts some bands clips once the volume is high enough that the boosted bands
 * pass full scale. With MadMax's own volume control (DVC) on, the volume can give that
 * headroom back: below the point where clipping starts nothing changes, and above it the
 * volume is lowered by exactly the overshoot, with a soft knee so the change is gradual.
 */
object EqHeadroom {

    /** Width of the soft knee around the clipping point, in dB. */
    const val KNEE_DB = 6.0

    /**
     * The largest boost, in dB, the EQ can add to any frequency: preamp plus the largest band,
     * bass or treble gain (never below zero). An approximation: overlapping filters can add a
     * little more, which the limiter catches. 0 when the EQ is off.
     */
    fun maxBoostDb(eqEnabled: Boolean, preampDb: Float, bandGainsDb: FloatArray, bassDb: Float, trebleDb: Float): Double {
        if (!eqEnabled) return 0.0
        var top = 0f
        for (g in bandGainsDb) top = max(top, g)
        top = max(top, max(bassDb, trebleDb))
        return max(0.0, (preampDb + top).toDouble())
    }

    /**
     * How much to lower the volume, in dB (0 or more), when the volume is [volumeDb] (0 = full
     * scale) and the EQ boosts by up to [boostDb].
     */
    fun reductionDb(volumeDb: Double, boostDb: Double, kneeDb: Double = KNEE_DB): Double {
        if (boostDb <= 0.0) return 0.0
        val over = volumeDb + boostDb
        val half = kneeDb / 2.0
        return when {
            over <= -half -> 0.0
            over >= half -> over
            else -> (over + half) * (over + half) / (2.0 * kneeDb)
        }
    }

    /** Most the automatic headroom lowers the level, in dB. */
    const val MAX_AUTO_HEADROOM_DB = 12.0

    /**
     * Pure linear gain for "No DVC Headroom Gain", applied before the DSP. Nothing when DVC is
     * on (it has its own Smooth EQ) or the output's bypass is on. With [auto], the level drops by
     * exactly [boostDb], the largest boost the EQ and tone add (see [maxBoostDb]), up to
     * [MAX_AUTO_HEADROOM_DB]. Otherwise the fixed [headroomDb], only while the EQ is on.
     */
    fun noDvcHeadroomLinear(
        dvcActive: Boolean,
        eqEnabled: Boolean,
        bypass: Boolean,
        headroomDb: Float,
        auto: Boolean = false,
        boostDb: Double = 0.0
    ): Double {
        if (dvcActive || bypass) return 1.0
        if (auto) {
            val db = boostDb.coerceIn(0.0, MAX_AUTO_HEADROOM_DB)
            return if (db <= 0.0) 1.0 else 10.0.pow(-db / 20.0)
        }
        if (!eqEnabled || headroomDb >= 0f) return 1.0
        return 10.0.pow(headroomDb.coerceIn(-12f, 0f).toDouble() / 20.0)
    }
}
