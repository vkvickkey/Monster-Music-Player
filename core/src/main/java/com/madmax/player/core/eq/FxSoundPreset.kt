package com.madmax.player.core.eq

import kotlin.math.roundToInt

/**
 * One FxSound preset (`.fac` file) as read from disk.
 *
 * The meaning of each value comes from FxSound's public AGPL-3.0 source
 * (github.com/fxsound2/fxsound-app, dsp/DfxDspPreset.cpp): Main 0 = Fidelity, Main 1 = Surround,
 * Main 2 = unused, Main 3 = Ambience, Main 4 = Dynamic Boost, Main 5 = Bass Boost, each 0..127.
 * Integer[0..4] switch those five effects on or off in the same order. No FxSound code is used:
 * this only reads the numbers out of the user's own preset files.
 *
 * @property bands EQ bands as (centre frequency Hz, gain dB).
 */
data class FxSoundPreset(
        val name: String,
        val fidelity: Int,
        val surround: Int,
        val ambience: Int,
        val dynamicBoost: Int,
        val bassBoost: Int,
        val fidelityOn: Boolean,
        val surroundOn: Boolean,
        val ambienceOn: Boolean,
        val dynamicBoostOn: Boolean,
        val bassBoostOn: Boolean,
        val eqOn: Boolean,
        val bands: List<Pair<Float, Float>>
) {
    companion object {
        const val MAX_VALUE = 127
        const val MAX_GAIN_DB = 12f

        /**
         * Q of each imported EQ band. FxSound's band width isn't in the preset file; its 10
         * bands sit about 0.9 octave apart, so a one-octave peak (Q 1.41) joins them smoothly.
         */
        const val BAND_Q = 1.41f

        /** Q for FxSound's 15-band EQ: its bands sit 2/3 octave apart, and a 2/3-octave peak has Q 2.15. */
        const val BAND_Q_15 = 2.15f

        /** FxSound shows each effect as 0..10 on screen; the preset stores 0..127. */
        fun fromScreen(value: Int): Int = (value.coerceIn(0, 10) * MAX_VALUE / 10f).roundToInt()

        /**
         * The user's own FxSound settings from their PC (preset "General"), read off its screen:
         * Clarity 4, Ambience 0, Surround 2, Dynamic Boost 5, Bass Boost 5, and the 15-band EQ.
         * The screen rounds to whole dB, so bands shown as "+0" / "-0" are taken as 0 dB.
         * MadMax's default sound; numbers only, nothing from FxSound itself.
         */
        val MY_PC_GENERAL: FxSoundPreset = FxSoundPreset(
                name = "General (my PC)",
                fidelity = fromScreen(4), surround = fromScreen(2), ambience = 0,
                dynamicBoost = fromScreen(5), bassBoost = fromScreen(5),
                fidelityOn = true, surroundOn = true, ambienceOn = false,
                dynamicBoostOn = true, bassBoostOn = true,
                eqOn = true,
                bands = listOf(
                        25f to 0f, 40f to 0f, 63f to 0f, 100f to 1f, 160f to 2f,
                        250f to 2f, 400f to 0f, 630f to 0f, 1000f to -1f, 1600f to 0f,
                        2500f to 0f, 4000f to -1f, 6300f to -2f, 10000f to -1f, 16000f to 0f
                )
        )

        /** Ambience 100 % becomes this much reverb (wet share). Full FxSound ambience is a room, not a hall. */
        const val REVERB_AT_FULL_AMBIENCE = 0.25f

        private val LINE = Regex("""^\s*([-+]?\d+(?:[.,]\d+)?)\s*:\s*(.+?)\s*$""")
        private val MAIN = Regex("""Main (\d)""")
        private val INTEGER = Regex("""Integer\[(\d)]""")

        /** True when [text] has the FxSound preset header or its effect lines. */
        fun looksLike(text: String): Boolean {
            val head = text.trimStart().take(64)
            return head.startsWith("CLASS1") && head.contains("Effect Type") ||
                    text.contains(": Main 0") && text.contains(": Main 5")
        }

        /**
         * Reads an FxSound `.fac` preset. Returns null if [text] isn't one (no Main 0..5 lines).
         * [fallbackName] is used when the file has no name line.
         */
        fun parse(text: String, fallbackName: String = "FxSound"): FxSoundPreset? {
            if (!looksLike(text)) return null
            val mains = IntArray(6) { -1 }
            val flags = IntArray(5) { 1 }
            var eqOn = true
            var name: String? = null
            val bands = ArrayList<Pair<Float, Float>>()
            var pendingCf: Float? = null
            var seenHeader = false
            text.lineSequence().forEach { raw ->
                val line = raw.trim().trimStart('\uFEFF')
                if (line.isEmpty()) return@forEach
                val m = LINE.matchEntire(line)
                if (m == null) {
                    // After the "CLASS1 : Effect Type" header comes the preset's name ("60 RS");
                    // band headers ("Band 3") are skipped.
                    if (!seenHeader) seenHeader = true
                    else if (name == null && !line.startsWith("Band ")) name = line
                    return@forEach
                }
                seenHeader = true
                val value = m.groupValues[1].replace(',', '.').removePrefix("+").toFloatOrNull() ?: return@forEach
                val label = m.groupValues[2]
                MAIN.matchEntire(label)?.let {
                    mains[it.groupValues[1].toInt()] = value.toInt().coerceIn(0, MAX_VALUE)
                    return@forEach
                }
                INTEGER.matchEntire(label)?.let {
                    val i = it.groupValues[1].toInt()
                    if (i < flags.size) flags[i] = value.toInt()
                    return@forEach
                }
                when (label) {
                    "On/Off Flag" -> eqOn = value.toInt() != 0
                    "CF" -> pendingCf = value
                    "Boost/Cut" -> pendingCf?.let { cf ->
                        if (cf > 0f) bands.add(cf to value)
                        pendingCf = null
                    }
                }
            }
            if (mains[0] < 0 || mains[1] < 0 || mains[3] < 0 || mains[4] < 0 || mains[5] < 0) return null
            return FxSoundPreset(
                    name = name?.takeIf { it.isNotBlank() } ?: fallbackName,
                    fidelity = mains[0],
                    surround = mains[1],
                    ambience = mains[3],
                    dynamicBoost = mains[4],
                    bassBoost = mains[5],
                    fidelityOn = flags[0] != 0,
                    surroundOn = flags[1] != 0,
                    ambienceOn = flags[2] != 0,
                    dynamicBoostOn = flags[3] != 0,
                    bassBoostOn = flags[4] != 0,
                    eqOn = eqOn,
                    bands = bands
            )
        }

        /**
         * Whether to make "60 RS" the starting sound: only once, only on a fresh install (an app
         * update must not switch effects on mid-song), and only if no effect or reverb setting
         * was ever stored (the user's own choice wins).
         */
        fun shouldApplyDefault(alreadyApplied: Boolean, freshInstall: Boolean, storedKeys: Collection<String>): Boolean =
            !alreadyApplied && freshInstall &&
                    storedKeys.none { it.startsWith("effects_") || it.startsWith("eq_reverb_") }

        private fun percent(v: Int): Int = (v * 100f / MAX_VALUE).roundToInt().coerceIn(0, 100)

        /**
         * Turns a preset into MadMax settings: Fidelity -> Clarity, Surround -> Spatial,
         * Ambience -> Reverb, Dynamic Boost -> Volume leveler, Bass Boost -> Bass enhance,
         * EQ bands -> parametric peaks at the same frequencies. These are starting points:
         * MadMax's effects are its own, so the sound is close to FxSound, not identical.
         */
        fun toSound(p: FxSoundPreset): FxSoundSound = FxSoundSound(
                clarityOn = p.fidelityOn && p.fidelity > 0,
                clarityAmount = percent(p.fidelity),
                spatialOn = p.surroundOn && p.surround > 0,
                spatialAmount = percent(p.surround),
                reverbMix = if (p.ambienceOn) percent(p.ambience) / 100f * REVERB_AT_FULL_AMBIENCE else 0f,
                levelerOn = p.dynamicBoostOn && p.dynamicBoost > 0,
                levelerAmount = percent(p.dynamicBoost),
                bassOn = p.bassBoostOn && p.bassBoost > 0,
                bassAmount = percent(p.bassBoost),
                eqOn = p.eqOn,
                bands = p.bands.map { (hz, db) ->
                    FxSoundSound.Band(hz, db.coerceIn(-MAX_GAIN_DB, MAX_GAIN_DB),
                            if (p.bands.size >= 15) BAND_Q_15 else BAND_Q)
                }
        )

        /** The user's own FxSound preset "60 RS" (from their PC), MadMax's default sound. */
        val SIXTY_RS_FAC: String = listOf(
                "CLASS1 : Effect Type", "9: Version", "60 RS", "0: Double Params Flag",
                "1: Total number of elements", "64: Main 0", "38: Main 1", "0: Main 2", "64: Main 3",
                "51: Main 4", "51: Main 5", "0: Element Number",
                "7: Number of Application Dependent Integers", "0: Number of Application Dependent Reals",
                "0: Number of Application Dependent Strings", "1: Integer[0]", "1: Integer[1]",
                "1: Integer[2]", "1: Integer[3]", "1: Integer[4]", "0: Integer[5]", "2: Integer[6]",
                "10: Number of EQ Bands", "1: On/Off Flag",
                "Band 1", "62.5: CF", "0: Boost/Cut", "Band 2", "121.5: CF", "0: Boost/Cut",
                "Band 3", "225: CF", "0: Boost/Cut", "Band 4", "416.5: CF", "0: Boost/Cut",
                "Band 5", "770.5: CF", "0: Boost/Cut", "Band 6", "1425: CF", "0: Boost/Cut",
                "Band 7", "2645: CF", "0: Boost/Cut", "Band 8", "4895: CF", "0: Boost/Cut",
                "Band 9", "9060: CF", "0: Boost/Cut", "Band 10", "13885: CF", "0: Boost/Cut"
        ).joinToString("\r\n")
    }
}

/** MadMax settings made from an FxSound preset (see [FxSoundPreset.toSound]). */
data class FxSoundSound(
        val clarityOn: Boolean,
        val clarityAmount: Int,
        val spatialOn: Boolean,
        val spatialAmount: Int,
        val reverbMix: Float,
        val levelerOn: Boolean,
        val levelerAmount: Int,
        val bassOn: Boolean,
        val bassAmount: Int,
        val eqOn: Boolean,
        val bands: List<Band>
) {
    data class Band(val frequencyHz: Float, val gainDb: Float, val q: Float)

    /** False when every EQ band is at 0 dB (the EQ would change nothing). */
    val eqChangesSound: Boolean get() = eqOn && bands.any { it.gainDb != 0f }

    /**
     * The EQ as MadMax's parametric-band text ("gain:q:frequency:color:type" joined by "|",
     * type 0 = peaking), the same text saved presets and the EQ screen use.
     */
    fun toPeqRaw(color: Int): String = bands.joinToString("|") {
        String.format(java.util.Locale.US, "%.2f:%.2f:%.2f:%d:%d", it.gainDb, it.q, it.frequencyHz, color, 0)
    }

    /** The effect part (not the EQ) as one line, stored next to a saved preset. */
    fun encodeEffects(): String = listOf(
            "v1", b(clarityOn), clarityAmount, b(spatialOn), spatialAmount, reverbMix,
            b(levelerOn), levelerAmount, b(bassOn), bassAmount, b(eqOn)
    ).joinToString(";")

    companion object {
        private fun b(v: Boolean) = if (v) 1 else 0

        /** Reads [encodeEffects] output back (with no bands); null if it isn't one. */
        fun decodeEffects(text: String?): FxSoundSound? {
            val p = text?.split(";") ?: return null
            if (p.size != 11 || p[0] != "v1") return null
            return try {
                FxSoundSound(
                        clarityOn = p[1] == "1", clarityAmount = p[2].toInt().coerceIn(0, 100),
                        spatialOn = p[3] == "1", spatialAmount = p[4].toInt().coerceIn(0, 100),
                        reverbMix = p[5].toFloat().coerceIn(0f, 1f),
                        levelerOn = p[6] == "1", levelerAmount = p[7].toInt().coerceIn(0, 100),
                        bassOn = p[8] == "1", bassAmount = p[9].toInt().coerceIn(0, 100),
                        eqOn = p[10] == "1", bands = emptyList()
                )
            } catch (_: NumberFormatException) {
                null
            }
        }
    }
}
