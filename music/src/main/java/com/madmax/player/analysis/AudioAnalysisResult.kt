package com.madmax.player.analysis

/**
 * Everything [AudioAnalyzer] learned about a single song after decoding it end to end.
 *
 * Levels are linear amplitudes relative to digital full scale (1.0 == 0 dBFS) unless the
 * property name says otherwise; the UI layer is responsible for turning them into dB.
 */
data class AudioAnalysisResult(
        /** MIME type of the compressed audio track, e.g. `audio/flac`. */
        val mime: String,
        /** Sample rate of the decoded PCM in Hz. */
        val sampleRate: Int,
        /** Number of decoded channels. */
        val channelCount: Int,
        /** PCM encoding the decoder produced, one of the `AudioFormat.ENCODING_PCM_*` constants. */
        val decodedEncoding: Int,
        /** Duration of the decoded audio in microseconds, derived from the frame count. */
        val durationUs: Long,
        /** Absolute sample peak per channel. */
        val peak: FloatArray,
        /** RMS level per channel. */
        val rms: FloatArray,
        /** RMS level over all channels combined. */
        val overallRms: Float,
        /** Mean sample value per channel (DC offset). */
        val dcOffset: FloatArray,
        /** DR value per channel, null when the track is too short to measure. */
        val drPerChannel: FloatArray?,
        /** Number of samples that belong to runs of 2+ consecutive full-scale samples. */
        val clippedSamples: Long,
        /** Number of separate clipping runs (2+ consecutive full-scale samples). */
        val clipEvents: Long = 0L,
        /** Length in samples of the longest single clipping run. */
        val longestClipRun: Int = 0,
        /** Timestamp in ms of the first clipping run, or null when none. */
        val firstClipMs: Long? = null,
        /** Timestamp in ms of the longest clipping run, or null when none. */
        val longestClipMs: Long? = null,
        /** Timestamp in ms of the highest sample peak across all channels. */
        val peakTimeMs: Long? = null,
        /** Band energy averages (absolute dBFS and relative to total track RMS) via Parseval-normalized FFT. */
        val subsonicDb: Float? = null,
        val deepBassDb: Float? = null,
        val bassDb: Float? = null,
        val midDb: Float? = null,
        val trebleDb: Float? = null,
        val subsonicRelDb: Float? = null,
        val deepBassRelDb: Float? = null,
        val bassRelDb: Float? = null,
        val midRelDb: Float? = null,
        val trebleRelDb: Float? = null,
        /** Averaged power spectrum in dB, [AudioAnalyzer.FFT_SIZE] / 2 + 1 bins from 0 Hz to Nyquist. */
        val spectrumDb: FloatArray,
        /** Estimated highest frequency carrying real content, in Hz. */
        val bandwidthHz: Float,
        /** True when the spectrum falls off a cliff right above [bandwidthHz]. */
        val sharpCutoff: Boolean,
        /** Heuristic conclusion about the source quality. */
        val verdict: Verdict,

        // EBU R128 / BS.1770 loudness (−∞ when silent or too short)
        /** Gated integrated loudness in LUFS. */
        val integratedLufs: Double = Double.NEGATIVE_INFINITY,
        /** Loudness range (EBU Tech 3342) in LU. */
        val loudnessRangeLu: Double = 0.0,
        /** Highest 400 ms momentary loudness in LUFS. */
        val maxMomentaryLufs: Double = Double.NEGATIVE_INFINITY,
        /** Highest 3 s short-term loudness in LUFS. */
        val maxShortTermLufs: Double = Double.NEGATIVE_INFINITY,
        /** Oversampled (inter-sample) peak in dBTP. */
        val truePeakDbtp: Double = Double.NEGATIVE_INFINITY,
        /** ReplayGain 2 style gain to −18 LUFS, limited so the true peak stays ≤ −1 dBTP. */
        val suggestedGainDb: Double? = null,

        // Stereo image and silence
        /** L/R correlation, null for mono. */
        val correlation: Double? = null,
        /** Side energy relative to mid in dB, null for mono. */
        val sideToMidDb: Double? = null,
        val identicalChannels: Boolean = false,
        val reversedPolarity: Boolean = false,
        val leadingSilenceMs: Long = 0L,
        val trailingSilenceMs: Long = 0L,
        /** Rate the file was probably upsampled from, when [Verdict.LIKELY_UPSAMPLED] applies. */
        val likelyUpsampledFromHz: Int? = null,

        /** Bits the audio really uses (see [BitDepthMeter]); null for float or silence. */
        val usedBits: Int? = null,

        /** Time × frequency grid of dB levels (see [SpectrogramBuilder]); null when too short. */
        val spectrogramDb: Array<FloatArray>? = null,

        /** 31 ISO 1/3-octave band levels in dBFS (20 Hz – 20 kHz). */
        val thirdOctaveDb: FloatArray = FloatArray(0),

        /** Estimated quietest-block RMS noise floor in dBFS, null when track is silent/too short. */
        val noiseFloorDb: Float? = null
) {

    /** Peak-to-loudness ratio in dB (true peak − integrated loudness), null when not measurable. */
    val plrDb: Double?
        get() = if (truePeakDbtp.isFinite() && integratedLufs.isFinite()) truePeakDbtp - integratedLufs else null

    /** Headroom remaining before hitting the -1.0 dBTP safe ReplayGain ceiling (negative = above ceiling). */
    val headroomDb: Double?
        get() = if (truePeakDbtp.isFinite()) -1.0 - truePeakDbtp else null

    /** Resulting true peak in dBTP after applying [suggestedGainDb]. */
    val afterSuggestedGainDbtp: Double?
        get() = if (truePeakDbtp.isFinite() && suggestedGainDb != null) truePeakDbtp + suggestedGainDb else null

    /** Highest sample peak across all channels. */
    val overallPeak: Float
        get() = peak.maxOrNull() ?: 0f

    /** Official-style DR value: the rounded mean of the per channel values. */
    val dynamicRange: Int?
        get() = drPerChannel?.takeIf { it.isNotEmpty() }?.let { Math.round(it.average()).toInt() }

    enum class Verdict {
        /** Nothing suspicious found. */
        CLEAN,

        /** The file is a lossy format, so a high frequency cutoff is expected and fine. */
        LOSSY_FORMAT,

        /** A lossless container with a lossy-encoder style cutoff, likely a transcode. */
        LIKELY_TRANSCODE,

        /** A high sample rate file with nothing above ~22 kHz, likely upsampled. */
        LIKELY_UPSAMPLED,

        /** The track is digital silence, nothing to judge. */
        SILENT
    }

    // FloatArray properties don't play well with the generated data class equality,
    // but nothing compares results, so identity semantics are fine here.
    override fun equals(other: Any?): Boolean = this === other
    override fun hashCode(): Int = System.identityHashCode(this)
}
