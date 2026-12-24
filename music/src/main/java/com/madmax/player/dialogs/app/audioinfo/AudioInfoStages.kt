package com.madmax.player.dialogs.app.audioinfo

import com.madmax.player.core.audioinfo.AudioInfoLabels
import com.madmax.player.engine.model.AudioPipelineSnapshot

/** Icon shown in the left column next to a stage. */
enum class StageIcon { LIBRARY, TRACK, DECODER, RESAMPLER, DSP, OUTPUT, SPEAKER, WIRED, BLUETOOTH, USB }

/** The setting a tappable line opens. */
enum class Target { NONE, FADE, RG, TONE, RESAMPLER, DVC, OUTPUT, DECODER, VISUALIZER, EQUALIZER }

data class Line(val text: String, val target: Target = Target.NONE)

/** A block of lines under an optional small heading (e.g. "Tone"). */
data class Group(val heading: String?, val lines: List<Line>)

data class Stage(val icon: StageIcon, val title: String, val titleTarget: Target, val groups: List<Group>)

/**
 * Turns an [AudioPipelineSnapshot] into the stages of the Audio Info screen, in the order the
 * sound travels: Library → Track → Decoder → Resampler → DSP → Output → Output Device.
 * The layout follows Poweramp's screen; the wording and the code are MadMax's own.
 */
object AudioInfoStages {

    private fun khz(hz: Int) = AudioInfoLabels.khz(hz)

    /** A rate line, or nothing when the rate is unknown. */
    private fun rate(hz: Int): Line? = if (hz > 0) Line(khz(hz)) else null

    /**
     * Latency rounded to 5 ms: measured values move by a few ms on every read, and redrawing the
     * whole screen for that would make it flicker.
     */
    private fun ms(v: Int): String = "${(v + 2) / 5 * 5} ms"

    private fun lines(vararg l: Line?): List<Line> = l.filterNotNull().filter { it.text.isNotBlank() }

    private fun group(heading: String?, vararg l: Line?): Group? =
        lines(*l).takeIf { it.isNotEmpty() }?.let { Group(heading, it) }

    fun build(s: AudioPipelineSnapshot): List<Stage> = listOfNotNull(
            library(s), track(s), decoder(s), resampler(s), dsp(s), output(s), device(s))

    private fun library(s: AudioPipelineSnapshot): Stage? =
        if (s.libraryLabel.isBlank()) null
        else Stage(StageIcon.LIBRARY, "Library", Target.NONE, listOf(Group(null, listOf(Line(s.libraryLabel)))))

    private fun track(s: AudioPipelineSnapshot): Stage {
        val summary = listOfNotNull(
                s.trackFormat.takeIf { it.isNotBlank() },
                s.bitDepth.takeIf { it > 0 }?.let { "$it bit" },
                s.sampleRateHz.takeIf { it > 0 }?.let { khz(it) },
                s.bitrateKbps.takeIf { it > 0 }?.let { "$it kbps" }
        ).joinToString(" ")
        val channels = when (s.channels) {
            0 -> ""
            1 -> "Mono"
            else -> "${s.channels} Channels"
        }
        val body = lines(Line(summary), Line(channels), if (s.gapless) Line("Gapless", Target.FADE) else null)
        return Stage(StageIcon.TRACK, "Track", Target.NONE, listOf(Group(null, body)))
    }

    private fun decoder(s: AudioPipelineSnapshot) =
        Stage(StageIcon.DECODER, "Decoder", Target.DECODER,
                listOf(Group(null, listOf(Line(s.decoderName.ifBlank { "—" })))))

    private fun resampler(s: AudioPipelineSnapshot): Stage {
        val resampling = s.inputSampleRate > 0 && s.outputSampleRate > 0 && s.inputSampleRate != s.outputSampleRate
        val android = s.androidResampling.takeIf { it.isNotBlank() }?.let { Line("Android resamples $it") }
        val body = if (!resampling) {
            lines(Line(if (android != null) "No MadMax resampling" else "No resampling"), android)
        } else lines(
                Line(s.resamplerSetting.ifBlank { s.resamplerQuality }),
                if (s.resamplerCutoffPercent > 0) Line("Cutoff: ${s.resamplerCutoffPercent}%") else null,
                Line("${khz(s.inputSampleRate)} → ${khz(s.outputSampleRate)}"),
                android)
        return Stage(StageIcon.RESAMPLER, "Resampler", Target.RESAMPLER, listOf(Group(null, body)))
    }

    private fun dsp(s: AudioPipelineSnapshot): Stage {
        val groups = mutableListOf<Group?>()
        groups += group(null, Line(s.dspFormat), rate(s.dspSampleRate))
        if (s.bitPerfect) {
            groups += group("Processing", Line("Bypassed for bit-perfect output"))
            groups += group("Volume Control", Line("No DVC (bit-perfect)", Target.DVC))
        } else {
            groups += group("Equalizer",
                    if (s.eqMode.isNotBlank()) Line("Equalizer mode: ${s.eqMode}", Target.EQUALIZER) else null,
                    Line(s.eqBandsLabel, Target.EQUALIZER),
                    Line(s.eqStateLabel, Target.EQUALIZER),
                    Line(s.effectsLabel, Target.EQUALIZER))
            groups += group("Tone", Line(s.toneLabel, Target.TONE))
            groups += group("Preamp", Line(s.preampLabel, Target.EQUALIZER))
            groups += group("RG preamp", Line(s.rgPreampLabel, Target.RG),
                    if (s.appliedReplayGainDb != 0f) Line("Applied: ${AudioInfoLabels.db(s.appliedReplayGainDb)}") else null)
            groups += group("Volume Control", Line(s.volumeControlLabel, Target.DVC))
        }
        groups += group("Crossfade", Line(s.crossfadeLabel, Target.FADE))
        if (s.buffers.isNotBlank() && s.buffers != "—") {
            groups += group("Buffers", Line(s.buffers + if (s.buffersMeasured) "" else " (estimate)", Target.OUTPUT))
        }
        groups += group("Latency", if (s.latencyMs > 0) Line(ms(s.latencyMs)) else null)
        return Stage(StageIcon.DSP, "DSP", Target.NONE, groups.filterNotNull())
    }

    private fun output(s: AudioPipelineSnapshot): Stage {
        val groups = listOfNotNull(
                group(null, Line(s.audioOutputMode, Target.OUTPUT),
                        if (s.deviceBitDepthOut > 0) Line("${s.deviceBitDepthOut} bit") else null,
                        rate(s.outputSampleRate)),
                group("Flags", Line(s.outputFlags)),
                group("Latency",
                        if (s.outputLatencyMs > 0) Line(ms(s.outputLatencyMs)) else null,
                        Line("Visualization/lyrics delay: ${s.vizDelayMs} ms", Target.VISUALIZER)))
        return Stage(StageIcon.OUTPUT, "Output", Target.OUTPUT, groups)
    }

    private fun device(s: AudioPipelineSnapshot): Stage {
        val icon = when (s.deviceKind) {
            "bluetooth" -> StageIcon.BLUETOOTH
            "usb" -> StageIcon.USB
            "wired" -> StageIcon.WIRED
            else -> StageIcon.SPEAKER
        }
        val groups = listOfNotNull(
                group(null, Line(s.deviceName, Target.OUTPUT), Line(s.bitsChain), Line(s.rateChain)),
                group("Preset", Line(s.presetLabel, Target.OUTPUT)),
                group("Connection", *s.outputConnection.lines().map { Line(it.trim()) }.toTypedArray()))
        return Stage(icon, "Output Device", Target.OUTPUT, groups)
    }
}
