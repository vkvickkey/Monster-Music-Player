package com.madmax.player.core.audioinfo

import com.madmax.player.core.ffmpeg.FfmpegFormats
import com.madmax.player.core.openmpt.TrackerFormats
import com.madmax.player.core.playback.DecoderPolicy
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Text for the rows of the Audio Info screen. Pure functions so every row can be unit-tested
 * without a phone. Numbers always use a dot (Locale.US) so the rows read the same everywhere.
 */
object AudioInfoLabels {

    private const val DASH = "—"
    private const val FLAT_DB = 0.05f

    private fun fmt(pattern: String, vararg args: Any): String = String.format(Locale.US, pattern, *args)

    /** 44100 → `44.1 kHz`, 48000 → `48 kHz`. */
    fun khz(hz: Int): String {
        if (hz <= 0) return DASH
        val k = hz / 1000.0
        return if (hz % 1000 == 0) "${hz / 1000} kHz" else fmt("%.1f kHz", k)
    }

    /** 31 → `31`, 16000 → `16K`, 1250 → `1.2K`. */
    fun hzShort(hz: Float): String {
        if (hz < 1000f) return hz.roundToInt().toString()
        val k = hz / 1000f
        return if (abs(k - k.roundToInt()) < 0.001f) "${k.roundToInt()}K" else fmt("%.1fK", k)
    }

    /** `10 (31 - 16K, Q 1.50)`. */
    fun eqBands(count: Int, firstHz: Float, lastHz: Float, q: Float): String =
        "$count (${hzShort(firstHz)} - ${hzShort(lastHz)}, Q: ${fmt("%.2f", q)})"

    fun eqState(enabled: Boolean, presetName: String?): String = when {
        !enabled -> "Equ Off"
        presetName.isNullOrBlank() -> "Equ On"
        else -> presetName
    }

    /** `Limiter, Stereo Expand (40%), Balance (0%)`; balance is -1..1. */
    /** [sound]: the Effects tab's effects that are on, already labelled ("Clarity 40%"). */
    fun effects(limiter: Boolean, stereoWidthPercent: Int, balance: Float, sound: List<String> = emptyList()): String {
        val parts = sound.toMutableList()
        if (limiter) parts += "Limiter"
        if (stereoWidthPercent != 100) parts += "Stereo Expand ($stereoWidthPercent%)"
        parts += "Balance (${(balance * 100).roundToInt()}%)"
        return parts.joinToString(", ")
    }

    fun db(value: Float): String =
        if (abs(value) < FLAT_DB) "0.0 dB" else fmt("%+.1f dB", value)

    /**
     * Both shelves, one per line, like Poweramp's Tone block:
     * `Bass 90 Hz, Q: 0.80 (+3.0 dB)` / `Treble 10K, Q: 0.60 (flat)`.
     */
    fun tone(bassDb: Float, bassHz: Int, bassQ: Float, trebleDb: Float, trebleHz: Int, trebleQ: Float): String =
        shelf("Bass", bassDb, bassHz, bassQ) + "\n" + shelf("Treble", trebleDb, trebleHz, trebleQ)

    private fun shelf(name: String, db: Float, hz: Int, q: Float): String {
        val freq = if (hz >= 1000) hzShort(hz.toFloat()) else "$hz Hz"
        val gain = if (abs(db) < FLAT_DB) "flat" else db(db)
        return "$name $freq, Q: ${fmt("%.2f", q)} ($gain)"
    }

    fun crossfade(enabled: Boolean, durationMs: Long, manualSkip: Boolean): String {
        if (!enabled || durationMs <= 0) return "No fading"
        val secs = durationMs / 1000.0
        val text = if (durationMs % 1000 == 0L) "${durationMs / 1000} s" else fmt("%.1f s", secs)
        return "Crossfade $text" + if (manualSkip) ", manual skips too" else ""
    }

    /**
     * Who controls the volume, plus the phone's volume steps when known ([levels] > 0):
     * `No DVC, Volume levels (15)`. [dvc] is the setting; [untouched] means the audio passes
     * without any gain right now (bit-perfect integer output or DoP), so DVC isn't applied. On
     * the USB driver path DVC still applies, followed by the USB volume.
     */
    fun volumeControl(dvc: Boolean, bluetooth: Boolean, dvcOnBluetooth: Boolean, usbDirect: Boolean,
                      levels: Int = 0, untouched: Boolean = false): String {
        val who = when {
            !dvc -> if (usbDirect) return "USB DAC volume" else "No DVC"
            bluetooth && !dvcOnBluetooth -> "No DVC (Bluetooth absolute volume)"
            untouched -> return if (usbDirect) "USB DAC volume (DVC skipped: untouched output)" else "No DVC (untouched output)"
            usbDirect -> return "DVC, then USB volume"
            else -> "DVC"
        }
        return if (levels > 0) "$who, Volume levels ($levels)" else who
    }

    /**
     * How the rate changes on the way out: MadMax's output rate, then Android's mixer when it
     * changes the rate (and is not bypassed), then the device.
     * `44.1 kHz → Android → 48 kHz → 44.1 kHz`.
     */
    fun rateChain(appRate: Int, mixerRate: Int, deviceRate: Int, bypassMixer: Boolean): String {
        val parts = mutableListOf(khz(appRate))
        var last = appRate
        if (!bypassMixer && mixerRate > 0 && mixerRate != appRate) {
            parts += "Android"
            parts += khz(mixerRate)
            last = mixerRate
        }
        if (deviceRate > 0 && deviceRate != last) parts += khz(deviceRate)
        return parts.joinToString(" → ")
    }

    fun bits(inBits: Int, outBits: Int): String =
        if (outBits <= 0 || outBits == inBits) "$inBits bit" else "$inBits bit → $outBits bit"

    /**
     * Human-readable channel layout label from channel count and optional Android/standard
     * channel bitmask (FL=0x1, FR=0x2, FC=0x4, LFE=0x8, BL=0x10, BR=0x20, SL=0x200, SR=0x400).
     */
    fun channelLayout(channelCount: Int, channelMask: Int = 0): String = when {
        channelCount <= 0 -> DASH
        channelCount == 1 -> "Mono"
        channelCount == 2 -> "Stereo"
        channelCount == 3 && (channelMask and 0x8) != 0 -> "2.1 (FL/FR/LFE)"
        channelCount == 3 -> "3.0 (FL/FR/FC)"
        channelCount == 4 && (channelMask and 0x8) != 0 -> "3.1 (FL/FR/FC/LFE)"
        channelCount == 4 -> "Quad (4.0)"
        channelCount == 5 -> "5.0 (FL/FR/FC/BL/BR)"
        channelCount == 6 -> "5.1 (FL/FR/FC/LFE/BL/BR)"
        channelCount == 7 -> "6.1 (FL/FR/FC/LFE/BC/SL/SR)"
        channelCount == 8 -> "7.1 (FL/FR/FC/LFE/BL/BR/SL/SR)"
        else -> "$channelCount Channels"
    }

    /**
     * Who decodes the file. Google's own codecs (`c2.android.*`, `OMX.google.*`) run in software;
     * other MediaCodec names belong to the phone or chip maker (hardware or their own software).
     */
    fun decoder(name: String): String {
        val n = name.trim()
        return when {
            n.isBlank() || n == "Unknown" -> DASH
            n.contains("pending", ignoreCase = true) ->
                if (n.contains("ffmpeg", ignoreCase = true)) "Waiting for the FFmpeg decoder"
                else "Waiting for the Android decoder"
            n.contains("ffmpeg", ignoreCase = true) -> ffmpegDecoder(n)
            n.startsWith("c2.android.") || n.startsWith("OMX.google.") -> "Android software decoder ($n)"
            // Could be hardware or the maker's own software codec; the name alone can't tell.
            n.startsWith("c2.") || n.startsWith("OMX.") -> "Phone maker's decoder ($n)"
            else -> n
        }
    }

    private val FFMPEG_NAME = Regex("""ffmpeg([^\s()-]*)-([A-Za-z0-9_]+)""")

    /** "MadMax built-in FFmpeg 6.0 decoder (flac)" from Media3's "ffmpeg6.0-flac"; plain when no codec. */
    private fun ffmpegDecoder(n: String): String {
        val m = FFMPEG_NAME.find(n) ?: return "MadMax built-in FFmpeg decoder"
        val version = m.groupValues[1].trim().takeIf { it.isNotEmpty() }?.let { " $it" } ?: ""
        return "MadMax built-in FFmpeg$version decoder (${m.groupValues[2]})"
    }

    /** "34.2 MB", "879 KB", "1.25 GB" (1024-based, like Android's file manager); null when unknown. */
    fun fileSize(bytes: Long): String? {
        if (bytes <= 0) return null
        val kb = bytes / 1024.0
        val mb = kb / 1024.0
        val gb = mb / 1024.0
        return when {
            gb >= 1.0 -> String.format(Locale.US, "%.2f GB", gb)
            mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
            else -> String.format(Locale.US, "%.0f KB", kb)
        }
    }

    /** "4:12" or "1:02:03"; null when unknown. */
    fun duration(ms: Long): String? {
        if (ms <= 0) return null
        val total = ms / 1000
        val h = total / 3600
        val m = total % 3600 / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    private val LOSSLESS = setOf("FLAC", "ALAC", "WAV", "PCM", "AIFF", "AIFC", "APE", "TTA", "TAK", "DSD", "TRUEHD", "TRUE-HD")
    private val LOSSY = setOf("MP3", "AAC", "OGG", "VORBIS", "OPUS", "MPC", "AC3", "AC-3", "EAC3", "E-AC-3", "DTS", "AMR")

    /**
     * Lossless or lossy, from the codec (not the file name). Null when the codec alone can't
     * tell: WMA has both kinds under one name.
     */
    fun compression(codec: String): String? {
        val c = codec.trim().uppercase(Locale.US)
        return when {
            c in LOSSLESS -> "Lossless"
            c in LOSSY -> "Lossy"
            c == "WAVPACK" -> "Lossless or hybrid (WavPack)"
            c == "MODULE" -> "Rendered from the score (tracker module)"
            else -> null
        }
    }

    /** The ReplayGain values stored in the file's tags, as written there. */
    fun replayGainTags(trackGain: String?, albumGain: String?): String {
        val parts = listOfNotNull(
                trackGain?.trim()?.takeIf { it.isNotEmpty() }?.let { "Track $it" },
                albumGain?.trim()?.takeIf { it.isNotEmpty() }?.let { "Album $it" })
        return if (parts.isEmpty()) "None in the file" else parts.joinToString(" · ")
    }

    /** Underrun count from the output; -1 = the output can't report it. */
    fun underruns(count: Int): String = when {
        count < 0 -> NOT_REPORTED
        count == 0 -> "None"
        else -> count.toString()
    }

    /** Shown wherever Android or the device gives no value, instead of 0 or a guess. */
    const val NOT_REPORTED = "Not reported"

    /** Decoder settings, the same numbers as AudioPreferences and [DecoderPolicy]. */
    const val DECODER_ANDROID = DecoderPolicy.ANDROID
    const val DECODER_FFMPEG = DecoderPolicy.FFMPEG
    const val DECODER_AUTOMATIC = DecoderPolicy.AUTOMATIC

    private const val RAW = "audio/raw"

    /**
     * True for the formats MadMax's FFmpeg reader decodes while reading the file (APE, WMA, TAK,
     * WavPack, Musepack, TTA, DSD): Media3 then sees plain PCM, and only the container MIME type
     * still names the real format.
     */
    fun isFfmpegReader(sampleMime: String?, containerMime: String?): Boolean =
        sampleMime == RAW && containerMime != null && containerMime in FfmpegFormats.DEMUXER_MIME_TYPES

    /** True for a tracker module that libopenmpt renders into PCM while reading the file. */
    fun isTrackerModule(sampleMime: String?, containerMime: String?): Boolean =
        sampleMime == RAW && containerMime == TrackerFormats.MIME_TYPE

    /** The MIME type that names the codec the file really uses (see [isFfmpegReader]). */
    fun sourceCodecMime(sampleMime: String?, containerMime: String?): String? =
        if (isFfmpegReader(sampleMime, containerMime) || isTrackerModule(sampleMime, containerMime)) containerMime
        else sampleMime

    /** Files on the phone (MediaStore, SAF, file paths), as opposed to radio streams. */
    fun isLocalFile(uri: String): Boolean =
        uri.startsWith("content://") || uri.startsWith("file://") || uri.startsWith("/")

    /**
     * Why the running decoder was picked: the user's decoder setting, what Android can open, and
     * whether MadMax switched to FFmpeg after Android's decoder failed. Blank until known.
     */
    fun decoderReason(setting: Int, runningDecoder: String, fallbackActive: Boolean, ffmpegReader: Boolean = false,
                      trackerModule: Boolean = false): String {
        if (trackerModule) return "Tracker module: libopenmpt plays the score and renders it to PCM"
        if (ffmpegReader) return "FFmpeg decodes this format while reading the file"
        val d = runningDecoder.trim()
        if (d.isEmpty() || d == "Unknown" || d.contains("pending", ignoreCase = true)) return ""
        if (d.contains("PCM Bypass", ignoreCase = true)) return "Uncompressed PCM: no decoder needed"
        val ffmpeg = d.contains("ffmpeg", ignoreCase = true)
        if (fallbackActive && ffmpeg) return "Android's decoder failed on this file, so FFmpeg took over"
        return when (setting) {
            DECODER_ANDROID -> if (ffmpeg) "Android can't open this format, so FFmpeg is used"
            else "Your setting: Android decoders only"
            DECODER_FFMPEG -> if (ffmpeg) "Your setting: FFmpeg first"
            else "FFmpeg has no decoder for this format, so Android's is used"
            else -> if (ffmpeg) "Automatic: Android has no decoder for this format, so FFmpeg is used"
            else "Automatic: Android has a decoder for this format"
        }
    }

    /** Resampler types, the same numbers as AudioPreferences.RESAMPLER_TYPE_* and the native code. */
    const val RESAMPLER_BUILT_IN = 0
    const val RESAMPLER_SOX = 1
    const val RESAMPLER_SWR = 2

    /** The type that really runs: one missing from this build falls back to the built-in one. */
    fun effectiveResampler(chosen: Int, available: (Int) -> Boolean): Int =
        if (chosen in RESAMPLER_BUILT_IN..RESAMPLER_SWR && available(chosen)) chosen else RESAMPLER_BUILT_IN

    /** Resampler phase, the same numbers as AudioPreferences.RESAMPLER_PHASE_* and the native code. */
    const val RESAMPLER_PHASE_LINEAR = 0
    const val RESAMPLER_PHASE_INTERMEDIATE = 1
    const val RESAMPLER_PHASE_MINIMUM = 2

    /**
     * The resampler that runs: its engine and what the quality step really means for it.
     * SoX: one SoX recipe per step (16, 20, 28, 32-bit), plus its phase. Built-in: the stopband
     * depth (the filter length follows from it). SWR: its filter length in taps.
     */
    fun resampler(quality: Int, type: Int = RESAMPLER_BUILT_IN, phase: Int = RESAMPLER_PHASE_LINEAR): String {
        if (type == RESAMPLER_SOX) {
            val recipe = when {
                quality >= 128 -> "best (32-bit, double precision)"
                quality >= 64 -> "very high quality (28-bit)"
                quality >= 32 -> "high quality (20-bit)"
                else -> "fast (16-bit)"
            }
            val phaseText = when (phase) {
                RESAMPLER_PHASE_MINIMUM -> ", minimum phase"
                RESAMPLER_PHASE_INTERMEDIATE -> ", intermediate phase"
                else -> ""
            }
            return "SoX – $recipe$phaseText"
        }
        val step = when {
            quality >= 128 -> "very high quality"
            quality >= 64 -> "high quality"
            quality >= 32 -> "standard"
            else -> "fast"
        }
        if (type == RESAMPLER_SWR) return "FFmpeg SWR – $step ($quality taps)"
        val stopband = when {
            quality >= 128 -> 150
            quality >= 64 -> 120
            quality >= 32 -> 100
            else -> 80
        }
        return "Built-in sinc – $step ($stopband dB stopband)"
    }

    private fun engineName(type: Int): String = when (type) {
        RESAMPLER_SOX -> "SoX"
        RESAMPLER_SWR -> "FFmpeg SWR"
        else -> "Built-in sinc"
    }

    /**
     * When the chosen engine could not start (for example, rates it refuses) and the built-in one
     * runs instead, the sentence that says so; empty otherwise or when nothing runs ([actual] < 0).
     */
    fun resamplerFallback(chosen: Int, actual: Int): String =
        if (actual < 0 || actual == chosen) ""
        else "${engineName(chosen)} could not start for this rate; ${engineName(actual)} is used"

    /** `All Songs - 1 / 111`. */
    fun library(source: String, position: Int, total: Int): String =
        if (total <= 0 || position <= 0) source else "$source - $position / $total"

    /**
     * How the USB DAC's clock is followed, for Audio Info.
     *
     * @param feedback     An async feedback endpoint steers the packet sizes.
     * @param measuredHz   The DAC clock measured from feedback; 0 until the first report.
     * @param confirmedRate The rate the DAC reported after it was set; 0 when it doesn't answer.
     * @param openRate     The rate the stream was opened at.
     */
    fun usbClock(feedback: Boolean, measuredHz: Double, confirmedRate: Int, openRate: Int): String {
        val clock = when {
            feedback && measuredHz > 0 -> "async, DAC clock ${"%.1f".format(java.util.Locale.ROOT, measuredHz)} Hz"
            feedback -> "async, waiting for the DAC's first clock report"
            else -> "host-paced (no feedback endpoint)"
        }
        val rate = when {
            confirmedRate <= 0 -> "rate not read back"
            confirmedRate == openRate -> "rate confirmed by the DAC"
            else -> "DAC reports $confirmedRate Hz"
        }
        return "USB clock: $clock; $rate"
    }
}
