package com.madmax.player.core.audioinfo

import java.util.Locale
import kotlin.math.abs

/**
 * Whether each processing stage changes the sound right now and, when it doesn't, why: off in
 * settings, bypassed (bit-perfect, DSP bypass, not needed), or not possible on this output (DoP
 * must reach the DAC bit for bit). Built from the engine's state, so Audio Info never lists a
 * stage as working when it isn't.
 */
object StageStatus {

    enum class State(val word: String) {
        ACTIVE("active"),
        BYPASSED("bypassed"),
        OFF("off"),
        UNSUPPORTED("not possible"),
        UNKNOWN("not reported")
    }

    data class Item(val stage: String, val state: State, val reason: String) {
        fun label(): String = if (reason.isBlank()) "$stage: ${state.word}" else "$stage: ${state.word} · $reason"
    }

    data class Input(
            /** DSD sent as DoP: every sample must stay exactly as it is. */
            val dop: Boolean = false,
            val bitPerfect: Boolean = false,
            /** "Bypass all DSP" is on (preamp, EQ, tone, effects and limiter are skipped). */
            val dspBypass: Boolean = false,
            /** ReplayGain mode as set: "" (off), "track" or "album". */
            val replayGainMode: String = "",
            val replayGainDb: Float = 0f,
            val preampDb: Float = 0f,
            val eqEnabled: Boolean = false,
            /** What the EQ does ("graphic, up to 4.0 dB"); blank when every band is at 0 dB. */
            val eqDetail: String = "",
            val toneMaxAbsDb: Float = 0f,
            /** Effects that run, by name (width, balance, crossfeed, FxSound effects...). */
            val effects: List<String> = emptyList(),
            val resampleFrom: Int = 0,
            val resampleTo: Int = 0,
            val resamplerName: String = "",
            val dvcEnabled: Boolean = false,
            val dvcActive: Boolean = false,
            val limiterEnabled: Boolean = false,
            val limiterEngaged: Boolean = false,
            val ditherEnabled: Boolean = false,
            /** Integer depth MadMax writes: 16/24/32, 0 for float, -1 when not reported. */
            val outputBits: Int = -1,
            val ditherName: String = ""
    )

    private const val DOP = "DoP must reach the DAC bit for bit"
    private const val BIT_PERFECT = "bit-perfect output"
    private const val DSP_BYPASS = "Bypass all DSP is on"
    private const val OFF_IN_SETTINGS = "off in settings"

    private fun db(v: Float): String = String.format(Locale.US, "%+.1f dB", v)

    private fun khz(hz: Int): String = AudioInfoLabels.khz(hz)

    /** The DSP stages (preamp, EQ, tone, effects, limiter): DoP, bit-perfect, then the bypass. */
    private fun dspGate(i: Input): Pair<State, String>? = when {
        i.dop -> State.UNSUPPORTED to DOP
        i.bitPerfect -> State.BYPASSED to BIT_PERFECT
        i.dspBypass -> State.BYPASSED to DSP_BYPASS
        else -> null
    }

    fun items(i: Input): List<Item> = listOf(
            replayGain(i), resampler(i), preamp(i), eq(i), tone(i), effects(i), volume(i), limiter(i), dither(i))

    private fun replayGain(i: Input): Item = when {
        i.dop -> Item("ReplayGain", State.UNSUPPORTED, DOP)
        i.replayGainMode.isBlank() -> Item("ReplayGain", State.OFF, OFF_IN_SETTINGS)
        i.bitPerfect -> Item("ReplayGain", State.BYPASSED, "$BIT_PERFECT: 0 dB")
        abs(i.replayGainDb) < 0.05f -> Item("ReplayGain", State.ACTIVE, "${i.replayGainMode} mode, 0 dB for this track")
        else -> Item("ReplayGain", State.ACTIVE, "${i.replayGainMode} mode, ${db(i.replayGainDb)}")
    }

    private fun resampler(i: Input): Item = when {
        i.dop -> Item("Resampler", State.UNSUPPORTED, DOP)
        i.resampleFrom <= 0 || i.resampleTo <= 0 -> Item("Resampler", State.UNKNOWN, "rates not known yet")
        i.resampleFrom == i.resampleTo -> Item("Resampler", State.OFF, "track already at ${khz(i.resampleTo)}")
        else -> Item("Resampler", State.ACTIVE,
                listOf(i.resamplerName, "${khz(i.resampleFrom)} → ${khz(i.resampleTo)}").filter { it.isNotBlank() }.joinToString(", "))
    }

    private fun preamp(i: Input): Item {
        dspGate(i)?.let { return Item("Preamp", it.first, it.second) }
        return if (abs(i.preampDb) < 0.05f) Item("Preamp", State.OFF, "0 dB")
        else Item("Preamp", State.ACTIVE, db(i.preampDb))
    }

    private fun eq(i: Input): Item {
        dspGate(i)?.let { return Item("Equalizer", it.first, it.second) }
        return when {
            !i.eqEnabled -> Item("Equalizer", State.OFF, OFF_IN_SETTINGS)
            i.eqDetail.isBlank() -> Item("Equalizer", State.ACTIVE, "on, every band at 0 dB (changes nothing)")
            else -> Item("Equalizer", State.ACTIVE, i.eqDetail)
        }
    }

    private fun tone(i: Input): Item {
        dspGate(i)?.let { return Item("Tone", it.first, it.second) }
        return if (i.toneMaxAbsDb < 0.05f) Item("Tone", State.OFF, "bass and treble at 0 dB")
        else Item("Tone", State.ACTIVE, "up to ${String.format(Locale.US, "%.1f", i.toneMaxAbsDb)} dB")
    }

    private fun effects(i: Input): Item {
        dspGate(i)?.let { return Item("Effects", it.first, it.second) }
        return if (i.effects.isEmpty()) Item("Effects", State.OFF, "none on")
        else Item("Effects", State.ACTIVE, i.effects.joinToString(", "))
    }

    private fun volume(i: Input): Item = when {
        i.dop -> Item("Digital volume", State.UNSUPPORTED, DOP)
        i.dvcActive -> Item("Digital volume", State.ACTIVE, "MadMax sets the level (DVC)")
        !i.dvcEnabled -> Item("Digital volume", State.OFF, "Android's volume is used")
        i.bitPerfect -> Item("Digital volume", State.BYPASSED, "$BIT_PERFECT: the device sets the level")
        else -> Item("Digital volume", State.BYPASSED, "not used on this output")
    }

    private fun limiter(i: Input): Item {
        dspGate(i)?.let { return Item("Limiter", it.first, it.second) }
        return when {
            !i.limiterEnabled -> Item("Limiter", State.OFF, OFF_IN_SETTINGS)
            i.limiterEngaged -> Item("Limiter", State.ACTIVE, "catches peaks the processing raises")
            else -> Item("Limiter", State.BYPASSED, "nothing in the chain can raise peaks")
        }
    }

    private fun dither(i: Input): Item = when {
        !i.ditherEnabled -> Item("Dither", State.OFF, OFF_IN_SETTINGS)
        i.dop -> Item("Dither", State.UNSUPPORTED, DOP)
        i.bitPerfect -> Item("Dither", State.BYPASSED, BIT_PERFECT)
        i.outputBits == 16 || i.outputBits == 24 ->
            Item("Dither", State.ACTIVE, listOf(i.ditherName, "at ${i.outputBits} bit").filter { it.isNotBlank() }.joinToString(" "))
        i.outputBits == 32 -> Item("Dither", State.BYPASSED, "not needed at 32 bit")
        i.outputBits == 0 -> Item("Dither", State.BYPASSED, "float output: Android converts it")
        else -> Item("Dither", State.UNKNOWN, "output depth not reported")
    }
}
