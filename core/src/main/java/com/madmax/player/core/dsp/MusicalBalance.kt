package com.madmax.player.core.dsp

import java.util.Locale
import kotlin.math.abs

/**
 * Shared constants, clamping, and summary formatting for MadMax's 4-band Musical Balance
 * DSP stage (Beat/percussion, Bass, Harmonic filler, Melody/lead).
 *
 * Pure Kotlin so it can be unit-tested on the JVM without Android or JNI.
 */
object MusicalBalance {

    const val MIN_DB = -12
    const val MAX_DB = 12
    const val DEFAULT_DB = 0
    const val FLAT_EPSILON_DB = 0.05f

    /** Clamps any gain value into the supported Musical Balance range `[-12, +12]` dB. */
    fun clampDb(db: Int): Int = db.coerceIn(MIN_DB, MAX_DB)

    /** Clamps a float gain value into `[-12f, +12f]` dB. */
    fun clampDb(db: Float): Float = db.coerceIn(MIN_DB.toFloat(), MAX_DB.toFloat())

    /** True when at least one of the 4 controls moves away from 0 dB. */
    fun isActive(beatDb: Float, bassDb: Float, harmonyDb: Float, melodyDb: Float): Boolean =
        abs(beatDb) >= FLAT_EPSILON_DB ||
                abs(bassDb) >= FLAT_EPSILON_DB ||
                abs(harmonyDb) >= FLAT_EPSILON_DB ||
                abs(melodyDb) >= FLAT_EPSILON_DB

    /** Formats a signed dB label for sliders (e.g. `+3 dB`, `0 dB`, `-4 dB`). */
    fun formatDb(db: Int): String {
        val clamped = clampDb(db)
        return if (clamped > 0) "+$clamped dB" else "$clamped dB"
    }

    /** Short Audio Info summary string, or null when all four bands are flat. */
    fun summary(beatDb: Int, bassDb: Int, harmonyDb: Int, melodyDb: Int): String? {
        if (!isActive(beatDb.toFloat(), bassDb.toFloat(), harmonyDb.toFloat(), melodyDb.toFloat())) return null
        val parts = mutableListOf<String>()
        if (beatDb != 0) parts += String.format(Locale.US, "Beat %+d dB", clampDb(beatDb))
        if (bassDb != 0) parts += String.format(Locale.US, "Bass %+d dB", clampDb(bassDb))
        if (harmonyDb != 0) parts += String.format(Locale.US, "Harmony %+d dB", clampDb(harmonyDb))
        if (melodyDb != 0) parts += String.format(Locale.US, "Melody %+d dB", clampDb(melodyDb))
        return "Musical Balance (${parts.joinToString(", ")})"
    }
}
