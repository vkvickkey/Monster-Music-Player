package com.madmax.player.core.audioinfo

/**
 * MadMax's own short words for how the output is set up, shown under Output in Audio Info.
 * Listed in a fixed order so the line doesn't jump around between songs.
 */
object OutputFlags {

    data class State(
            val bitPerfect: Boolean,
            val floatOutput: Boolean,
            val eqActive: Boolean,
            val dvcActive: Boolean,
            val headroomGain: Boolean,
            val exclusive: Boolean,
            val dop: Boolean,
            val dsdRemaster: Boolean,
            val systemEffects: Boolean
    )

    fun of(s: State): List<String> = buildList {
        if (s.bitPerfect) add("BIT_PERFECT")
        if (s.floatOutput) add("FLOAT")
        if (!s.eqActive) add("NO_EQ")
        if (!s.dvcActive) add("NO_DVC")
        if (!s.headroomGain) add("NO_HEADROOM_GAIN")
        if (s.exclusive) add("EXCLUSIVE")
        if (s.dop) add("DOP")
        if (s.dsdRemaster) add("DSD_REMASTER")
        if (s.systemEffects) add("SYSTEM_FX")
    }

    fun label(s: State): String = of(s).joinToString(" ").ifEmpty { "—" }
}
