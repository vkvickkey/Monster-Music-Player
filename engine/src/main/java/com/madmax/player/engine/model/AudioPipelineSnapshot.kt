package com.madmax.player.engine.model

/**
 * Immutable snapshot of the complete audio pipeline state at a single point in time.
 *
 * Populated by [MadMaxPlayerService.buildAndPushSnapshot] and pushed to
 * [AudioPipelineManager] for display in [AudioPipelineDialog]. Every field represents
 * a specific layer of the pipeline from the encoded source file through to the
 * hardware output device.
 *
 * @author Hamza417
 */
data class AudioPipelineSnapshot(
        // Track Info
        val trackFormat: String, // e.g., "FLAC"
        val bitDepth: Int,       // e.g., 16, 24
        val sampleRateHz: Int,   // e.g., 44100
        val bitrateKbps: Int,
        val channels: Int,

        // Decoder Info
        val decoderName: String, // e.g., "c2.android.flac.decoder", ffmpeg, etc.

        // Resampler State (From Audio Engine)
        val inputSampleRate: Int,
        val outputSampleRate: Int,
        /** Who is resampling: `"None"`, `"Software"`, `"Hardware (HAL)"`, or `"SW + HW"`. */
        val resamplerType: String,
        /** Resampler implementation quality: `"Passthrough"`, `"Android SRC"`, `"HAL Native"`, or `"Android SRC + HAL"`. */
        val resamplerQuality: String,
        /** Theoretical Nyquist anti-aliasing cutoff in Hz; `0` when resampling is bypassed. */
        val resamplerCutoffHz: Int,
        val effectiveInputSampleRate: Int, // Effective input sample rate after resampling (e.g., 44100, 48000, etc.)
        val effectiveOutputSampleRate: Int, // Effective output sample rate after resampling (e.g., 44100, 48000, etc.)

        // DSP State
        val dspFormat: String,   // e.g., "Float32"
        val dspSampleRate: Int,
        val activeEqName: String?,
        val stereoExpandPercent: Int,
        val buffers: String, // e.g., "e.g. 2x (40ms, 1800 audio frames)"
        val latencyMs: Int, // Total latency from source to output in milliseconds
        val visualizerLatencyMs: Int, // Latency of the visualizer data relative to the output signal in milliseconds
        val replayGainTrackGain: String?,
        val replayGainTrackPeak: String?,
        val replayGainAlbumGain: String?,
        val replayGainAlbumPeak: String?,
        val appliedReplayGainDb: Float,

        /**
         * Active audio output API mode.
         * "AudioTrack" for the standard Android pipeline; "AAudio (Low Latency)" when the
         * direct-to-HAL [com.madmax.player.engine.processors.AAudioOutputProcessor] path is active.
         */
        val audioOutputMode: String,

        // Hardware Output Device
        val deviceName: String,         // e.g., "realme Buds T310"
        val deviceBitDepthIn: Int,      // e.g., 16
        val deviceBitDepthOut: Int,     // e.g., 24
        val deviceSampleRate: Int,

        /** Output transport, e.g. "Bluetooth · LDAC · 96000 Hz · 24-bit", "Wired", "Speaker", "USB DAC". */
        val outputConnection: String = "",

        /**
         * Measured signal levels since the previous snapshot, e.g.
         * "Peak in -3.2 dBFS · Peak out -0.3 dBFS · Headroom 0.3 dB · Clipped 0 · Limiter -1.1 dB".
         * Empty when the DSP engine has not processed any audio yet.
         */
        val signalMeters: String = "",

        // Output policy (sample-rate choice and bit-perfect state)
        val outputRateDecision: String = "",
        val bitPerfect: Boolean = false,
        val bitPerfectStatus: String = "",

        // Processing chain and fidelity score (see FidelityScore)
        val chainSummary: String = "",
        val fidelityScore: Int = -1,
        val fidelityGrade: String = "",
        val fidelityReasons: String = "",

        // Poweramp-style Audio Info rows (labels built by core AudioInfoLabels)
        /** True when [buffers] and [outputLatencyMs] come from the running output, not a guess. */
        val buffersMeasured: Boolean = false,
        /** Output latency measured by the output itself, or -1 when it can't say. */
        val outputLatencyMs: Int = -1,
        /** Visualizer and lyrics delay setting, in ms. */
        val vizDelayMs: Int = 0,
        val libraryLabel: String = "",
        val gapless: Boolean = false,
        val eqMode: String = "",
        val eqBandsLabel: String = "",
        val eqStateLabel: String = "",
        val effectsLabel: String = "",
        val toneLabel: String = "",
        val preampLabel: String = "",
        val rgPreampLabel: String = "",
        val volumeControlLabel: String = "",
        val crossfadeLabel: String = "",
        /** Per-output settings profile in use (Speaker, Wired, Bluetooth, USB DAC), or blank. */
        val presetLabel: String = "",
        val outputFlags: String = "",
        val rateChain: String = "",
        val bitsChain: String = "",
        /** How much processing changes the sound, 0-100 (see core DspScore), or -1. */
        val dspScore: Int = -1,
        /** speaker, wired, bluetooth or usb: picks the Output Device icon. */
        val deviceKind: String = "",
        /** The resampler as set, e.g. "Built-in sinc – high quality". */
        val resamplerSetting: String = "",
        /** Resampler cutoff setting as a percent of Nyquist, e.g. 97. */
        val resamplerCutoffPercent: Int = 0,
        /** Set when the chosen resampler couldn't start and another runs; empty otherwise. */
        val resamplerNote: String = "",
        /** The rate the output stream really opened at (read back from it); 0 when unknown. */
        val streamSampleRate: Int = 0,
        /** "44.1 kHz → 48 kHz" when Android's mixer changes MadMax's output rate, else blank. */
        val androidResampling: String = "",
        // --- File stage: the current file, from the library and its tags ---
        val fileName: String = "",
        val filePath: String = "",
        /** "34.2 MB"; blank when unknown. */
        val fileSizeLabel: String = "",
        /** "4:12"; blank when unknown. */
        val durationLabel: String = "",
        /** "Lossless" / "Lossy" / blank when the codec can't tell. */
        val compression: String = "",
        val replayGainTagsLabel: String = "",
        /** "Embedded" / "None embedded" / blank while not checked yet. */
        val artworkLabel: String = "",
        /** "Found" / "Not found" / blank while not checked yet. */
        val lyricsLabel: String = "",
        /** Why this decoder runs (setting, format, fallback); blank until known. */
        val decoderReason: String = "",
        /** Output underruns since the output opened; -1 = the output can't report them. */
        val underruns: Int = -1,
        /**
         * Sample format the AAudio/Oboe stream opened with, e.g. "24-bit integer", or
         * "32-bit float (phone refused 24-bit integer)"; "" for other outputs.
         */
        val streamFormatLabel: String = "",
        /** Current settings against the best-sound profile; null when not read. */
        val bestSound: com.madmax.player.core.audioinfo.BestSoundCheck.State? = null,
        /** How the output device is known (stream, Android's media route, USB driver, or a guess). */
        val deviceSource: String = "",
        /** Every processing stage with its state and why (active, bypassed, off, not possible). */
        val stageStatus: List<com.madmax.player.core.audioinfo.StageStatus.Item> = emptyList(),
        /** What the settings ask for against what the output really runs. */
        val requestedVsActual: List<com.madmax.player.core.audioinfo.RequestedActual.Row> = emptyList(),
        /** Live No-DVC headroom reduction in dB (negative when active, e.g. -6.0f; 0f when off or DVC on). */
        val noDvcReductionDb: Float = 0f
) {
    override fun toString(): String {
        return "AudioPipelineSnapshot(trackFormat='$trackFormat'," +
                " bitDepth=$bitDepth," +
                " sampleRateHz=$sampleRateHz," +
                " bitrateKbps=$bitrateKbps," +
                " channels=$channels," +
                " decoderName='$decoderName'," +
                " inputSampleRate=$inputSampleRate," +
                " outputSampleRate=$outputSampleRate," +
                " resamplerType='$resamplerType'," +
                " resamplerQuality='$resamplerQuality'," +
                " resamplerCutoffHz=$resamplerCutoffHz," +
                " dspFormat='$dspFormat'," +
                " dspSampleRate=$dspSampleRate," +
                " activeEqName=$activeEqName," +
                " stereoExpandPercent=$stereoExpandPercent," +
                " buffers='$buffers'," +
                " latencyMs=$latencyMs," +
                " replayGainTrackGain=$replayGainTrackGain," +
                " replayGainTrackPeak=$replayGainTrackPeak," +
                " replayGainAlbumGain=$replayGainAlbumGain," +
                " replayGainAlbumPeak=$replayGainAlbumPeak," +
                " appliedReplayGainDb=$appliedReplayGainDb," +
                " audioOutputMode='$audioOutputMode'," +
                " deviceName='$deviceName'," +
                " deviceBitDepthIn=$deviceBitDepthIn," +
                " deviceBitDepthOut=$deviceBitDepthOut," +
                " deviceSampleRate=$deviceSampleRate," +
                " outputConnection='$outputConnection'," +
                " outputRateDecision='$outputRateDecision'," +
                " bitPerfect=$bitPerfect," +
                " bitPerfectStatus='$bitPerfectStatus')"
    }
}