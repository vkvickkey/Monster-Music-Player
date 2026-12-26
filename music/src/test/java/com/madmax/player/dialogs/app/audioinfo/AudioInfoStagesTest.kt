package com.madmax.player.dialogs.app.audioinfo

import com.madmax.player.core.audioinfo.BestSoundCheck
import com.madmax.player.engine.model.AudioPipelineSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioInfoStagesTest {

    private fun snapshot(
            inRate: Int = 88200, outRate: Int = 192000, bitPerfect: Boolean = false,
            measured: Boolean = true, kind: String = "speaker", library: String = "Queue - 1 / 111",
            outputLatency: Int = 120, connection: String = "", androidResampling: String = "",
            dspRate: Int = outRate, buffers: String = "2x (80 ms, 15360 frames)", latency: Int = 160,
            fileName: String = "", underruns: Int = 0, streamFormat: String = "",
            tone: String = "Bass 90 Hz, Q: 0.80 (flat)\nTreble 10K, Q: 0.60 (flat)",
            decoder: String = "Android (hardware)",
            best: BestSoundCheck.State? = null,
            resamplerNote: String = "", streamRate: Int = 0, noDvcReductionDb: Float = 0f
    ) = AudioPipelineSnapshot(
            trackFormat = "FLAC", bitDepth = 24, sampleRateHz = 88200, bitrateKbps = 2823, channels = 2,
            decoderName = decoder, inputSampleRate = inRate, outputSampleRate = outRate,
            resamplerType = "Software (Native)", resamplerQuality = "MadMax Native Sinc", resamplerCutoffHz = 42000,
            effectiveInputSampleRate = inRate, effectiveOutputSampleRate = outRate,
            dspFormat = "Float32", dspSampleRate = dspRate, activeEqName = null, stereoExpandPercent = 100,
            buffers = buffers, latencyMs = latency, visualizerLatencyMs = 160,
            replayGainTrackGain = null, replayGainTrackPeak = null, replayGainAlbumGain = null,
            replayGainAlbumPeak = null, appliedReplayGainDb = 0f, audioOutputMode = "OpenSL ES Output",
            deviceName = "LinkBuds S", deviceBitDepthIn = 32, deviceBitDepthOut = 24, deviceSampleRate = 96000,
            outputConnection = connection, bitPerfect = bitPerfect, fidelityScore = 80, buffersMeasured = measured,
            outputLatencyMs = outputLatency, vizDelayMs = 300, libraryLabel = library, gapless = true,
            eqMode = "graphic", eqBandsLabel = "10 (31 - 16K, Q: 1.50)", eqStateLabel = "Equ Off",
            effectsLabel = "Balance (0%)", toneLabel = tone, preampLabel = "0.0 dB",
            rgPreampLabel = "0.0 dB", volumeControlLabel = "DVC", crossfadeLabel = "No fading",
            outputFlags = "FLOAT", rateChain = "192 kHz → 96 kHz", bitsChain = "32 bit → 24 bit", dspScore = 12,
            deviceKind = kind, resamplerSetting = "Built-in sinc – high quality", resamplerCutoffPercent = 97,
            androidResampling = androidResampling,
            fileName = fileName, filePath = "/storage/emulated/0/Music/$fileName", fileSizeLabel = "34.2 MB",
            durationLabel = "4:12", compression = "Lossless", replayGainTagsLabel = "Track -7.20 dB",
            artworkLabel = "Embedded", lyricsLabel = "Not found",
            decoderReason = "Automatic: Android has a decoder for this format", underruns = underruns,
            streamFormatLabel = streamFormat, bestSound = best,
            resamplerNote = resamplerNote, streamSampleRate = streamRate, noDvcReductionDb = noDvcReductionDb)

    private fun stage(s: List<Stage>, title: String) = s.first { it.title == title }
    private fun headings(st: Stage) = st.groups.map { it.heading }

    @Test
    fun stagesComeInPowerampOrder() {
        assertEquals(listOf("Library", "Track", "Decoder", "Upsampling", "DSP", "Volume Control", "Output", "Output Device"),
                AudioInfoStages.build(snapshot()).map { it.title })
    }

    @Test
    fun ffmpegDecoderShowsTheFfmpegBadge() {
        val ffmpeg = stage(AudioInfoStages.build(snapshot(decoder = "MadMax built-in FFmpeg decoder")), "Decoder")
        assertEquals(StageIcon.FFMPEG, ffmpeg.icon)
        assertEquals(StageIcon.DECODER, stage(AudioInfoStages.build(snapshot()), "Decoder").icon)
    }

    @Test
    fun bestSoundStepComesLastAndOffersToApply() {
        val notBest = BestSoundCheck.State(decoder = 2, resamplerType = 0, resamplerQuality = 64, dither = false, limiter = true)
        val st = AudioInfoStages.build(snapshot(best = notBest))
        assertEquals("Best sound", st.last().title)
        val lines = st.last().groups.single().lines
        assertEquals(Target.DECODER, lines[0].target)
        assertEquals(Target.APPLY_BEST, lines.last().target)

        val best = BestSoundCheck.State(decoder = 1, resamplerType = 1, resamplerQuality = 128, dither = true, limiter = true)
        assertEquals(Target.NONE, AudioInfoStages.build(snapshot(best = best)).last().groups.single().lines.last().target)
    }

    @Test
    fun libraryStageIsLeftOutWhenThereIsNoQueue() {
        assertFalse(AudioInfoStages.build(snapshot(library = "")).any { it.title == "Library" })
    }

    @Test
    fun trackReadsAsOneLineThenChannelsThenAGaplessLink() {
        val lines = stage(AudioInfoStages.build(snapshot()), "Track").groups.single().lines
        assertEquals("FLAC 24 bit 88.2 kHz 2823 kbps", lines[0].text)
        assertEquals("2 Channels", lines[1].text)
        assertEquals(Line("Gapless", Target.FADE), lines[2])
    }

    @Test
    fun decoderTitleOpensDecoderSettings() {
        assertEquals(Target.DECODER, stage(AudioInfoStages.build(snapshot()), "Decoder").titleTarget)
    }

    @Test
    fun resamplerShowsSettingCutoffAndRates() {
        val lines = stage(AudioInfoStages.build(snapshot()), "Upsampling").groups.single().lines.map { it.text }
        assertEquals(listOf("Built-in sinc – high quality", "Cutoff: 97%", "88.2 kHz → 192 kHz", "24 bit → Float32"), lines)
    }

    @Test
    fun aResamplerFallbackIsShownUnderTheEngine() {
        val lines = stage(AudioInfoStages.build(snapshot(
                resamplerNote = "SoX could not start for this rate; Built-in sinc is used")), "Upsampling")
            .groups.single().lines.map { it.text }
        assertEquals("SoX could not start for this rate; Built-in sinc is used", lines[1])
    }

    @Test
    fun aStreamThatOpenedAtAnotherRateIsFlagged() {
        val lines = stage(AudioInfoStages.build(snapshot(inRate = 96000, outRate = 96000, streamRate = 48000)), "Resampler")
            .groups.single().lines.map { it.text }
        assertEquals(listOf("No resampling", "Selected: Built-in sinc – high quality", "Output stream opened at 48 kHz, not 96 kHz"), lines)
        // The same rate read back says nothing extra.
        val same = stage(AudioInfoStages.build(snapshot(inRate = 96000, outRate = 96000, streamRate = 96000)), "Resampler")
            .groups.single().lines.map { it.text }
        assertEquals(listOf("No resampling", "Selected: Built-in sinc – high quality"), same)
    }

    @Test
    fun resamplerSaysNoResamplingWhenRatesMatch() {
        val lines = stage(AudioInfoStages.build(snapshot(inRate = 96000, outRate = 96000)), "Resampler")
            .groups.single().lines.map { it.text }
        assertEquals(listOf("No resampling", "Selected: Built-in sinc – high quality"), lines)
    }

    @Test
    fun fileStageComesFirstWithSizeLengthCompressionAndTags() {
        val st = AudioInfoStages.build(snapshot(fileName = "01 Song.flac"))
        assertEquals("File", st.first().title)
        val f = st.first()
        assertEquals(listOf("01 Song.flac", "34.2 MB · 4:12", "Lossless", "/storage/emulated/0/Music/01 Song.flac"),
                f.groups[0].lines.map { it.text })
        assertEquals(listOf("ReplayGain: Track -7.20 dB", "Artwork: Embedded", "Lyrics: Not found"),
                f.groups.first { it.heading == "Tags" }.lines.map { it.text })
    }

    @Test
    fun noFileStageBeforeATrackIsKnown() {
        assertFalse(AudioInfoStages.build(snapshot()).any { it.title == "File" })
    }

    @Test
    fun decoderStageSaysWhyThatDecoderRuns() {
        assertEquals(listOf("Android (hardware)", "Automatic: Android has a decoder for this format"),
                stage(AudioInfoStages.build(snapshot()), "Decoder").groups.single().lines.map { it.text })
    }

    @Test
    fun outputShowsUnderrunsAndNotReportedForUnknowns() {
        val out = stage(AudioInfoStages.build(snapshot(underruns = -1, outputLatency = 0)), "Output")
        assertEquals("Not reported", out.groups.first { it.heading == "Underruns" }.lines.single().text)
        assertTrue(out.groups.first { it.heading == "Latency" }.lines.any { it.text == "Not reported" })
        assertEquals("None", stage(AudioInfoStages.build(snapshot()), "Output")
                .groups.first { it.heading == "Underruns" }.lines.single().text)
    }

    @Test
    fun outputShowsTheStreamFormatInsteadOfTheDeviceGuessWhenKnown() {
        val known = stage(AudioInfoStages.build(snapshot(streamFormat = "16-bit integer")), "Output")
        assertEquals(listOf("OpenSL ES Output", "192 kHz", "32 bit → 24 bit", "Stream: 16-bit integer"),
                known.groups.first().lines.map { it.text })
        val unknown = stage(AudioInfoStages.build(snapshot()), "Output")
        assertEquals(listOf("OpenSL ES Output", "192 kHz", "32 bit → 24 bit"),
                unknown.groups.first().lines.map { it.text })
    }

    @Test
    fun toneShowsBassAndTrebleAsTwoRowsThatOpenTheToneSettings() {
        val tone = stage(AudioInfoStages.build(snapshot(
                tone = "Bass 90 Hz, Q: 0.80 (+3.0 dB)\nTreble 10K, Q: 0.60 (flat)")), "DSP")
            .groups.single { it.heading == "Tone" }.lines
        assertEquals(listOf("Bass 90 Hz, Q: 0.80 (+3.0 dB)", "Treble 10K, Q: 0.60 (flat)"), tone.map { it.text })
        assertTrue(tone.all { it.target == Target.TONE })
    }

    @Test
    fun copyTextListsEveryStageHeadingAndLine() {
        val text = AudioInfoStages.toText(AudioInfoStages.build(snapshot(fileName = "01 Song.flac")))
        assertTrue(text.startsWith("MadMax Audio Info\n\nFile\n  01 Song.flac\n"))
        assertTrue(text.contains("\nDSP\n  Float32\n"))
        assertTrue(text.contains("\n  Tone\n    Bass 90 Hz, Q: 0.80 (flat)\n    Treble 10K, Q: 0.60 (flat)\n"))
        assertTrue(text.contains("\nOutput Device\n  LinkBuds S\n"))
    }

    @Test
    fun resamplingByAndroidIsShownEvenWhenMadMaxDoesNone() {
        val lines = stage(AudioInfoStages.build(snapshot(inRate = 44100, outRate = 44100,
                androidResampling = "44.1 kHz → 48 kHz")), "Resampler").groups.single().lines.map { it.text }
        assertEquals(listOf("No MadMax resampling", "Selected: Built-in sinc – high quality", "Android resamples 44.1 kHz → 48 kHz"), lines)
    }

    @Test
    fun latencyIsRoundedToFiveMillisecondsSoTheScreenDoesNotFlicker() {
        val a = AudioInfoStages.build(snapshot(latency = 161, outputLatency = 121))
        val b = AudioInfoStages.build(snapshot(latency = 162, outputLatency = 122))
        assertEquals(a, b)
        assertEquals("160 ms", stage(a, "DSP").groups.first { it.heading == "Latency" }.lines.single().text)
    }

    @Test
    fun unknownRatesAndBuffersLeaveNoEmptyLines() {
        val st = AudioInfoStages.build(snapshot(outRate = 0, inRate = 0, dspRate = 0, buffers = ""))
        val all = st.flatMap { s -> s.groups.flatMap { g -> g.lines.map { it.text } } }
        assertFalse(all.any { it == "—" || it.startsWith(" (") })
        assertEquals("Not reported", stage(st, "DSP").groups.first { it.heading == "Buffers" }.lines.single().text)
    }

    @Test
    fun dspHasPowerampsGroupsWithLinks() {
        val built = AudioInfoStages.build(snapshot(noDvcReductionDb = -6.0f))
        val dsp = stage(built, "DSP")
        assertEquals(listOf(null, "Equalizer", "Tone", "RG preamp", "Crossfade",
                "Buffers", "Latency"), headings(dsp))
        assertTrue(dsp.groups.first { it.heading == "Tone" }.lines.all { it.target == Target.TONE })
        assertEquals(Line("Equalizer mode: graphic", Target.EQUALIZER),
                dsp.groups.first { it.heading == "Equalizer" }.lines.first())
        val vol = stage(built, "Volume Control")
        assertEquals(listOf(null, "No DVC - Preamp Reduction", "Preamp"), headings(vol))
        assertEquals(Line("-6.0 dB", Target.DVC),
                vol.groups.first { it.heading == "No DVC - Preamp Reduction" }.lines.single())
        assertEquals(Line("0.0 dB", Target.EQUALIZER),
                vol.groups.first { it.heading == "Preamp" }.lines.single())
    }

    @Test
    fun bitPerfectShowsProcessingAsBypassed() {
        val built = AudioInfoStages.build(snapshot(bitPerfect = true))
        val dsp = stage(built, "DSP")
        val h = headings(dsp)
        assertFalse(h.contains("Equalizer") || h.contains("Tone") || h.contains("Preamp"))
        assertEquals("Bypassed for bit-perfect output", dsp.groups.first { it.heading == "Processing" }.lines.single().text)
        val vol = stage(built, "Volume Control")
        assertTrue(vol.groups.first().lines.any { it.text == "No DVC (bit-perfect)" })
    }

    @Test
    fun buffersSayWhenTheyAreOnlyAnEstimate() {
        val dsp = stage(AudioInfoStages.build(snapshot(measured = false)), "DSP")
        assertEquals("2x (80 ms, 15360 frames) (estimate)", dsp.groups.first { it.heading == "Buffers" }.lines.single().text)
    }

    @Test
    fun outputHasDriverFlagsLatencyAndVizDelayLink() {
        val out = stage(AudioInfoStages.build(snapshot()), "Output")
        assertEquals(Target.OUTPUT, out.titleTarget)
        assertEquals(listOf("OpenSL ES Output", "192 kHz", "32 bit → 24 bit"), out.groups[0].lines.map { it.text })
        assertEquals(listOf(null, "Flags", "Latency", "Underruns"), headings(out))
        val latency = out.groups.first { it.heading == "Latency" }.lines
        assertEquals("120 ms", latency[0].text)
        assertEquals(Line("Visualization/lyrics delay: 300 ms", Target.VISUALIZER), latency[1])
    }

    @Test
    fun outputLatencySaysNotReportedWhenNotMeasured() {
        val latency = stage(AudioInfoStages.build(snapshot(outputLatency = -1)), "Output")
            .groups.first { it.heading == "Latency" }.lines
        assertEquals("Not reported", latency[0].text)
    }

    @Test
    fun deviceIconFollowsTheKindOfOutput() {
        fun icon(kind: String) = stage(AudioInfoStages.build(snapshot(kind = kind)), "Output Device").icon
        assertEquals(StageIcon.BLUETOOTH, icon("bluetooth"))
        assertEquals(StageIcon.USB, icon("usb"))
        assertEquals(StageIcon.WIRED, icon("wired"))
        assertEquals(StageIcon.SPEAKER, icon("speaker"))
        assertEquals(StageIcon.SPEAKER, icon(""))
    }

    @Test
    fun deviceShowsNameBitsRateAndConnection() {
        val dev = stage(AudioInfoStages.build(snapshot(connection = "Bluetooth\nLDAC 990 kbps")), "Output Device")
        assertEquals(listOf("LinkBuds S", "32 bit → 24 bit", "192 kHz → 96 kHz"), dev.groups[0].lines.map { it.text })
        assertEquals(listOf("Bluetooth", "LDAC 990 kbps"), dev.groups.first { it.heading == "Connection" }.lines.map { it.text })
        assertTrue(dev.groups[0].lines[0].target == Target.OUTPUT)
    }

    @Test
    fun stageStatusRequestedVsActualAndRouteAreShownWhenKnown() {
        val items = com.madmax.player.core.audioinfo.StageStatus.items(
                com.madmax.player.core.audioinfo.StageStatus.Input(dspBypass = true, eqEnabled = true))
        val rows = listOf(com.madmax.player.core.audioinfo.RequestedActual.Row("Sample format", "24-bit integer", "32-bit float"))
        val s = AudioInfoStages.build(snapshot().copy(stageStatus = items, requestedVsActual = rows,
                deviceSource = "reported by the output stream"))
        assertEquals(listOf("Library", "Track", "Decoder", "Upsampling", "DSP", "Volume Control", "Processing stages", "Output", "Output Device"),
                s.map { it.title })
        val eq = stage(s, "Processing stages").groups[0].lines.first { it.text.startsWith("Equalizer") }
        assertEquals("Equalizer: bypassed · Bypass all DSP is on", eq.text)
        assertEquals(Target.EQUALIZER, eq.target)
        val output = stage(s, "Output")
        assertTrue(headings(output).contains("Requested vs actual"))
        assertTrue(output.groups.last().lines[0].text == "Sample format: set 24-bit integer, running 32-bit float")
        val device = stage(s, "Output Device")
        assertEquals("reported by the output stream", device.groups.first { it.heading == "Route" }.lines[0].text)
        assertTrue(AudioInfoStages.toText(s).contains("Processing stages"))
    }
}
