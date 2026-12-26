package com.madmax.player.dialogs.app.audioinfo

import com.madmax.player.core.audioinfo.AudioInfoLabels
import com.madmax.player.engine.model.AudioPipelineSnapshot

/** Icon shown in the left column next to a stage. */
enum class StageIcon { FILE, LIBRARY, TRACK, DECODER, FFMPEG, BEST, RESAMPLER, DSP, VOLUME, OUTPUT, SPEAKER, WIRED, BLUETOOTH, USB }

/** The setting a tappable line opens. */
enum class Target { NONE, FADE, RG, TONE, RESAMPLER, DVC, OUTPUT, DECODER, VISUALIZER, EQUALIZER, APPLY_BEST }

data class Line(val text: String, val target: Target = Target.NONE)

/** A block of lines under an optional small heading (e.g. "Tone"). */
data class Group(val heading: String?, val lines: List<Line>)

data class Stage(val icon: StageIcon, val title: String, val titleTarget: Target, val groups: List<Group>)

/**
 * Turns an [AudioPipelineSnapshot] into the stages of the Audio Info screen, in the order the
 * sound travels: File → Library → Track → Decoder → Resampler → DSP → Output → Output Device.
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

    private const val NOT_REPORTED = AudioInfoLabels.NOT_REPORTED

    fun build(s: AudioPipelineSnapshot): List<Stage> = listOfNotNull(
            file(s), library(s), track(s), decoder(s), resampler(s), dsp(s), volumeControl(s), stages(s), output(s), device(s), best(s))

    /** Each processing stage: active, bypassed, off or not possible, and why. */
    private fun stages(s: AudioPipelineSnapshot): Stage? {
        if (s.stageStatus.isEmpty()) return null
        val lines = s.stageStatus.map {
            Line(it.label(), when (it.stage) {
                "ReplayGain" -> Target.RG
                "Resampler", "Dither" -> Target.RESAMPLER
                "Tone", "Limiter" -> Target.TONE
                "Digital volume" -> Target.DVC
                else -> Target.EQUALIZER
            })
        }
        return Stage(StageIcon.DSP, "Processing stages", Target.NONE, listOf(Group(null, lines)))
    }

    /** Settings against MadMax's best-sound profile; the last line applies it. */
    private fun best(s: AudioPipelineSnapshot): Stage? {
        val state = s.bestSound ?: return null
        val items = com.madmax.player.core.audioinfo.BestSoundCheck.items(state)
        val lines = items.map {
            Line(it.text, when (it.setting) {
                com.madmax.player.core.audioinfo.BestSoundCheck.Setting.DECODER -> Target.DECODER
                com.madmax.player.core.audioinfo.BestSoundCheck.Setting.RESAMPLER,
                com.madmax.player.core.audioinfo.BestSoundCheck.Setting.DITHER -> Target.RESAMPLER
                com.madmax.player.core.audioinfo.BestSoundCheck.Setting.LIMITER -> Target.TONE
            })
        } + if (items.all { it.ok }) Line("Everything is at the best setting") else Line("Tap here to apply best sound", Target.APPLY_BEST)
        return Stage(StageIcon.BEST, "Best sound", Target.NONE, listOf(Group(null, lines)))
    }

    /**
     * Plain text of every stage, for "Copy all": the stage title, then its lines indented, with
     * group headings one step in and their lines two steps in.
     */
    fun toText(stages: List<Stage>): String = buildString {
        append("MadMax Audio Info\n")
        for (st in stages) {
            append('\n').append(st.title).append('\n')
            for (g in st.groups) {
                val indent = if (g.heading != null) "    " else "  "
                if (g.heading != null) append("  ").append(g.heading).append('\n')
                for (l in g.lines) append(indent).append(l.text).append('\n')
            }
        }
    }

    private fun file(s: AudioPipelineSnapshot): Stage? {
        if (s.fileName.isBlank()) return null
        val sizeAndLength = listOf(s.fileSizeLabel, s.durationLabel).filter { it.isNotBlank() }.joinToString(" · ")
        val groups = listOfNotNull(
                group(null, Line(s.fileName), Line(sizeAndLength), Line(s.compression), Line(s.filePath)),
                group("Tags",
                        if (s.replayGainTagsLabel.isNotBlank()) Line("ReplayGain: ${s.replayGainTagsLabel}", Target.RG) else null,
                        if (s.artworkLabel.isNotBlank()) Line("Artwork: ${s.artworkLabel}") else null,
                        if (s.lyricsLabel.isNotBlank()) Line("Lyrics: ${s.lyricsLabel}") else null))
        return Stage(StageIcon.FILE, "File", Target.NONE, groups)
    }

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
        Stage(if (s.decoderName.contains("ffmpeg", ignoreCase = true)) StageIcon.FFMPEG else StageIcon.DECODER,
                "Decoder", Target.DECODER,
                listOf(Group(null, lines(Line(s.decoderName.ifBlank { NOT_REPORTED }), Line(s.decoderReason)))))

    private fun resampler(s: AudioPipelineSnapshot): Stage {
        val resampling = s.inputSampleRate > 0 && s.outputSampleRate > 0 && s.inputSampleRate != s.outputSampleRate
        val title = when {
            resampling && s.outputSampleRate > s.inputSampleRate -> "Upsampling"
            resampling && s.outputSampleRate < s.inputSampleRate -> "Downsampling"
            else -> "Resampler"
        }
        val bitsConversion = if (resampling && s.bitDepth > 0 && s.dspFormat.isNotBlank()) {
            val dspLabel = when {
                s.dspFormat.contains("64") -> "Float64"
                s.dspFormat.contains("32") -> "Float32"
                else -> s.dspFormat
            }
            Line("${s.bitDepth} bit → $dspLabel")
        } else null
        val android = s.androidResampling.takeIf { it.isNotBlank() }?.let { Line("Android resamples $it") }
        // Read back from the open stream: a different rate than MadMax writes would play off-pitch
        // or be converted again, so it is said plainly.
        val stream = if (s.streamSampleRate > 0 && s.outputSampleRate > 0 && s.streamSampleRate != s.outputSampleRate)
            Line("Output stream opened at ${khz(s.streamSampleRate)}, not ${khz(s.outputSampleRate)}") else null
        val body = if (!resampling) {
            val selected = s.resamplerSetting.takeIf { it.isNotBlank() }?.let { Line("Selected: $it") }
            lines(Line(if (android != null) "No MadMax resampling" else "No resampling"),
                    selected, android, stream)
        } else lines(
                Line(s.resamplerSetting.ifBlank { s.resamplerQuality }),
                s.resamplerNote.takeIf { it.isNotBlank() }?.let { Line(it) },
                if (s.resamplerCutoffPercent > 0) Line("Cutoff: ${s.resamplerCutoffPercent}%") else null,
                Line("${khz(s.inputSampleRate)} → ${khz(s.outputSampleRate)}"),
                bitsConversion,
                android, stream)
        return Stage(StageIcon.RESAMPLER, title, Target.RESAMPLER, listOf(Group(null, body)))
    }

    private fun dsp(s: AudioPipelineSnapshot): Stage {
        val groups = mutableListOf<Group?>()
        groups += group(null, Line(s.dspFormat), rate(s.dspSampleRate))
        if (s.bitPerfect) {
            groups += group("Processing", Line("Bypassed for bit-perfect output"))
        } else {
            groups += group("Equalizer",
                    if (s.eqMode.isNotBlank()) Line("Equalizer mode: ${s.eqMode}", Target.EQUALIZER) else null,
                    Line(s.eqBandsLabel, Target.EQUALIZER),
                    Line(s.eqStateLabel, Target.EQUALIZER),
                    Line(s.effectsLabel, Target.EQUALIZER))
            // Bass and Treble on their own rows, each opening the Tone settings.
            groups += group("Tone", *s.toneLabel.lines().map { Line(it.trim(), Target.TONE) }.toTypedArray())
            groups += group("RG preamp", Line(s.rgPreampLabel, Target.RG),
                    if (s.appliedReplayGainDb != 0f) Line("Applied: ${AudioInfoLabels.db(s.appliedReplayGainDb)}") else null)
        }
        groups += group("Crossfade", Line(s.crossfadeLabel, Target.FADE))
        groups += if (s.buffers.isNotBlank() && s.buffers != "—") {
            group("Buffers", Line(s.buffers + if (s.buffersMeasured) "" else " (estimate)", Target.OUTPUT))
        } else group("Buffers", Line(NOT_REPORTED, Target.OUTPUT))
        groups += group("Latency", Line(if (s.latencyMs > 0) ms(s.latencyMs) else NOT_REPORTED))
        return Stage(StageIcon.DSP, "DSP", Target.NONE, groups.filterNotNull())
    }

    /** Poweramp-style dedicated Volume Control stage (mode, DVC status, No-DVC reduction, preamp). */
    private fun volumeControl(s: AudioPipelineSnapshot): Stage {
        val groups = mutableListOf<Group?>()
        if (s.bitPerfect) {
            groups += group(null, Line("Default"), Line("No DVC (bit-perfect)", Target.DVC))
        } else {
            val mode = when {
                s.deviceKind == "usb" && s.volumeControlLabel.contains("USB", ignoreCase = true) -> "USB DAC"
                s.volumeControlLabel.startsWith("DVC") -> "DVC"
                else -> "Default"
            }
            val status = when {
                s.volumeControlLabel.contains("Bluetooth absolute volume", ignoreCase = true) ->
                    "No DVC for Bluetooth Absolute Volume"
                s.volumeControlLabel.isNotBlank() -> s.volumeControlLabel
                else -> "No DVC"
            }
            groups += group(null, Line(mode), Line(status, Target.DVC))
            if (s.noDvcReductionDb < -0.05f) {
                groups += group("No DVC - Preamp Reduction",
                        Line(AudioInfoLabels.db(s.noDvcReductionDb), Target.DVC))
            }
            if (s.preampLabel.isNotBlank()) {
                groups += group("Preamp", Line(s.preampLabel, Target.EQUALIZER))
            }
        }
        return Stage(StageIcon.VOLUME, "Volume Control", Target.DVC, groups.filterNotNull())
    }

    private fun output(s: AudioPipelineSnapshot): Stage {
        val bitsLine = when {
            s.bitsChain.isNotBlank() && s.bitsChain != "—" -> Line(s.bitsChain)
            s.deviceBitDepthOut > 0 -> Line("${s.deviceBitDepthOut} bit")
            else -> null
        }
        val groups = listOfNotNull(
                group(null, Line(s.audioOutputMode, Target.OUTPUT),
                        rate(s.outputSampleRate),
                        bitsLine,
                        if (s.streamFormatLabel.isNotBlank()) Line("Stream: ${s.streamFormatLabel}", Target.OUTPUT) else null),
                group("Flags", Line(s.outputFlags)),
                group("Latency",
                        Line(if (s.outputLatencyMs > 0) ms(s.outputLatencyMs) else NOT_REPORTED),
                        Line("Visualization/lyrics delay: ${s.vizDelayMs} ms", Target.VISUALIZER)),
                group("Underruns", Line(AudioInfoLabels.underruns(s.underruns))),
                group("Requested vs actual", *s.requestedVsActual.map { Line(it.label(), Target.OUTPUT) }.toTypedArray()))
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
                // How MadMax knows this is the device: read from the stream, Android, or a guess.
                group("Route", if (s.deviceSource.isNotBlank()) Line(s.deviceSource) else null),
                group("Preset", Line(s.presetLabel, Target.OUTPUT)),
                group("Connection", *s.outputConnection.lines().map { Line(it.trim()) }.toTypedArray()))
        return Stage(icon, "Output Device", Target.OUTPUT, groups)
    }
}
