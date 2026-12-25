package com.madmax.player.engine.audio

import kotlin.math.log10
import kotlin.math.pow

/**
 * Pure ReplayGain math: tag parsing, mode selection, preamp, a default gain for untagged
 * files, and peak protection. No Android dependencies, so it is unit-tested on the JVM.
 *
 * Reference level is ReplayGain 2 (−18 LUFS). R128 tags (Opus / EBU R128, reference −23 LUFS,
 * stored as Q7.8 integers) are converted with [r128ToReplayGainDb].
 */
object ReplayGainCalculator {

    enum class Mode {
        OFF,

        /** Track gain, falling back to album gain when the track tag is missing. */
        TRACK,

        /** Album gain, falling back to track gain when the album tag is missing. */
        ALBUM
    }

    /** Raw tag values as stored by the library scanner. Any of them may be null. */
    data class Tags(
            val trackGain: String? = null,
            val trackPeak: String? = null,
            val albumGain: String? = null,
            val albumPeak: String? = null
    )

    data class Settings(
            val mode: Mode = Mode.TRACK,
            /** Added to every tagged gain, in dB. */
            val preampDb: Float = 0f,
            /** Gain for files with no usable tag, in dB. */
            val untaggedDb: Float = 0f,
            /** Lower the gain so that peak × gain never exceeds full scale. */
            val peakProtection: Boolean = true
    )

    data class Result(
            /** Final gain in dB after preamp, clamping and peak protection. */
            val gainDb: Float,
            /** Where the gain came from: "track", "album", "untagged" or "off". */
            val source: String,
            /** True when peak protection reduced the gain. */
            val peakLimited: Boolean,
            /** The chosen tag came with a usable peak, so peak protection could check it. */
            val peakKnown: Boolean = false
    ) {
        val linear: Float get() = dbToLinear(gainDb)
    }

    const val MIN_DB = -30f
    const val MAX_DB = 30f

    /** dB between the R128 reference (−23 LUFS) and the ReplayGain 2 reference (−18 LUFS). */
    const val R128_TO_RG_OFFSET_DB = 5f

    fun compute(tags: Tags, settings: Settings): Result {
        if (settings.mode == Mode.OFF) return Result(0f, "off", false)

        val track = parseGainDb(tags.trackGain)
        val album = parseGainDb(tags.albumGain)

        val (gain, peak, source) = when (settings.mode) {
            Mode.ALBUM -> when {
                album != null -> Triple(album, parsePeak(tags.albumPeak) ?: parsePeak(tags.trackPeak), "album")
                track != null -> Triple(track, parsePeak(tags.trackPeak), "track")
                else -> Triple(null, null, "untagged")
            }
            else -> when {
                track != null -> Triple(track, parsePeak(tags.trackPeak), "track")
                album != null -> Triple(album, parsePeak(tags.albumPeak) ?: parsePeak(tags.trackPeak), "album")
                else -> Triple(null, null, "untagged")
            }
        }

        var db = if (gain != null) gain + settings.preampDb else settings.untaggedDb
        db = db.coerceIn(MIN_DB, MAX_DB)

        var limited = false
        if (settings.peakProtection && peak != null && peak > 0f) {
            // Largest gain that keeps the peak at or below 0 dBFS.
            val maxDb = -20f * log10(peak)
            if (db > maxDb) {
                db = maxDb
                limited = true
            }
        }
        return Result(db, source, limited, peakKnown = peak != null && peak > 0f)
    }

    /**
     * Parses "+5.32 dB", "-2.1dB", "3,5 dB" or "  -7 " into dB. Returns null for null, blank,
     * non-numeric or non-finite values.
     */
    fun parseGainDb(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim()
            .replace(Regex("(?i)\\s*(dB|LU)$"), "")
            .trim()
            .replace(',', '.')
        val value = cleaned.toFloatOrNull() ?: return null
        return if (value.isFinite()) value else null
    }

    /** Parses a linear peak such as "0.987654". Returns null when absent, invalid or ≤ 0. */
    fun parsePeak(raw: String?): Float? {
        if (raw.isNullOrBlank()) return null
        val value = raw.trim().replace(',', '.').toFloatOrNull() ?: return null
        return if (value.isFinite() && value > 0f) value else null
    }

    /**
     * Converts an R128_TRACK_GAIN / R128_ALBUM_GAIN tag (signed Q7.8 integer, relative to
     * −23 LUFS) to a ReplayGain 2 gain in dB (relative to −18 LUFS).
     */
    fun r128ToReplayGainDb(q78: Int): Float = q78 / 256f + R128_TO_RG_OFFSET_DB

    /** Parses an R128 tag string ("-1234") and converts it like [r128ToReplayGainDb]. */
    fun parseR128(raw: String?): Float? = raw?.trim()?.toIntOrNull()?.let { r128ToReplayGainDb(it) }

    fun dbToLinear(db: Float): Float = 10f.pow(db / 20f)

    /** Parses a stored mode string ("off", "track", "album"); anything else means TRACK. */
    fun modeOf(value: String?): Mode = when (value?.lowercase()) {
        "off" -> Mode.OFF
        "album" -> Mode.ALBUM
        else -> Mode.TRACK
    }
}
