package com.madmax.player.viewmodels.dialogs

import android.app.Application
import android.media.AudioFormat
import android.util.Log
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.madmax.player.R
import com.madmax.player.adapters.dialogs.AdapterAudioInformation.Data
import com.madmax.player.analysis.AudioAnalysisResult
import com.madmax.player.analysis.AudioAnalyzer
import com.madmax.player.repository.models.Audio
import com.madmax.player.shared.utils.TimeUtils.toDynamicTimeString
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10

/**
 * Runs [AudioAnalyzer] on a single song and exposes the progress and the formatted
 * result to the [com.madmax.player.dialogs.app.AudioAnalysis] dialog.
 *
 * The analysis lives in [viewModelScope], so it survives configuration changes and is
 * cancelled (stopping the decoder) as soon as the dialog goes away for good.
 */
@HiltViewModel(assistedFactory = AudioAnalysisViewModel.Factory::class)
class AudioAnalysisViewModel @AssistedInject constructor(
        application: Application,
        @Assisted private val audio: Audio
) : AndroidViewModel(application) {

    sealed interface State {
        /** Decoding is underway, [percent] is in 0..100. */
        data class Progress(val percent: Int) : State

        /** Analysis finished, [rows] are ready for [com.madmax.player.adapters.dialogs.AdapterAudioInformation]. */
        data class Done(val result: AudioAnalysisResult, val rows: List<Data>) : State

        /** Analysis could not be completed, [message] is user facing. */
        data class Failed(val message: String) : State
    }

    private val _state = MutableStateFlow<State>(State.Progress(0))
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        analyze()
    }

    private fun analyze() {
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val result = AudioAnalyzer.analyze(getApplication(), audio.uri.toUri()) { progress ->
                    _state.value = State.Progress((progress * 100).toInt())
                }

                _state.value = State.Done(result, buildRows(result))
            } catch (e: CancellationException) {
                throw e
            } catch (e: AudioAnalyzer.AnalysisException) {
                Log.e(TAG, "Analysis failed for ${audio.uri}", e)
                _state.value = State.Failed(getString(
                        when (e.reason) {
                            AudioAnalyzer.Reason.NO_AUDIO_TRACK -> R.string.analysis_error_no_track
                            AudioAnalyzer.Reason.UNSUPPORTED_FORMAT -> R.string.analysis_error_unsupported
                            AudioAnalyzer.Reason.DECODE_ERROR -> R.string.analysis_error_failed
                        }))
            } catch (e: Exception) {
                Log.e(TAG, "Analysis failed for ${audio.uri}", e)
                _state.value = State.Failed(getString(R.string.analysis_error_failed))
            }
        }
    }

    private fun buildRows(result: AudioAnalysisResult): List<Data> {
        val channels = channelLabels(result.channelCount)

        return buildList {
            add(data(R.string.analysis_verdict, verdictText(result), fullSpan = true))

            add(data(R.string.mime_type, result.mime))
            add(data(R.string.duration, (result.durationUs / 1000L).toDynamicTimeString()))
            add(data(R.string.sample_rate, "${result.sampleRate} Hz"))
            add(data(R.string.channels, com.madmax.player.core.audioinfo.AudioInfoLabels.channelLayout(result.channelCount)))
            add(data(R.string.bit_depth, if (audio.bitPerSample > 0) "${audio.bitPerSample}-bit" else "–"))
            add(data(R.string.analysis_decoded_as, decodedAsText(result.decodedEncoding)))
            // Padded depth: e.g. 16-bit audio stored in a 24-bit file ("16 of 24 bits").
            add(data(R.string.analysis_used_bits, when {
                result.usedBits == null -> getString(R.string.analysis_used_bits_float)
                audio.bitPerSample > 0 && result.usedBits < audio.bitPerSample ->
                    getString(R.string.analysis_used_bits_padded, result.usedBits, audio.bitPerSample)
                audio.bitPerSample > 0 ->
                    getString(R.string.analysis_used_bits_of, result.usedBits, audio.bitPerSample)
                else -> "${result.usedBits}-bit"
            }))

            result.deepBassRelDb?.let { rel ->
                val absStr = result.deepBassDb?.let { " (${formatDb(it, "dBFS")})" }.orEmpty()
                add(data(R.string.analysis_band_deep_bass, formatDb(rel, "dB") + absStr))
            }
            result.bassRelDb?.let { rel ->
                val absStr = result.bassDb?.let { " (${formatDb(it, "dBFS")})" }.orEmpty()
                add(data(R.string.analysis_band_bass, formatDb(rel, "dB") + absStr))
            }
            result.midRelDb?.let { rel ->
                val absStr = result.midDb?.let { " (${formatDb(it, "dBFS")})" }.orEmpty()
                add(data(R.string.analysis_band_mid, formatDb(rel, "dB") + absStr))
            }
            result.trebleRelDb?.let { rel ->
                val absStr = result.trebleDb?.let { " (${formatDb(it, "dBFS")})" }.orEmpty()
                add(data(R.string.analysis_band_treble, formatDb(rel, "dB") + absStr))
            }
            result.subsonicRelDb?.let { rel ->
                val absStr = result.subsonicDb?.let { " (${formatDb(it, "dBFS")})" }.orEmpty()
                add(data(R.string.analysis_band_subsonic, formatDb(rel, "dB") + absStr))
            }

            add(data(R.string.analysis_dynamic_range, result.dynamicRange?.let { "DR$it" }
                ?: getString(R.string.analysis_dr_too_short)))
            add(data(R.string.analysis_crest_factor, formatDb(ratioToDb(result.overallPeak, result.overallRms), "dB")))
            result.noiseFloorDb?.let {
                add(data(R.string.analysis_noise_floor, formatDb(it, "dBFS")))
            }

            add(data(R.string.analysis_clipped_samples, formatClipping(result), fullSpan = true))
            add(data(R.string.analysis_bandwidth, bandwidthText(result)))

            val peakAllSuffix = result.peakTimeMs?.let { " at ${formatTimestampMs(it)}" }.orEmpty()
            add(data(R.string.analysis_sample_peak, perChannel(channels, result.peak) { formatDb(toDb(it), "dBFS") }
                    + "\n" + "All".padEnd(PAD) + formatDb(toDb(result.overallPeak), "dBFS") + peakAllSuffix, fullSpan = true))

            add(data(R.string.analysis_rms_level, perChannel(channels, result.rms) { formatDb(toDb(it), "dBFS") }
                    + "\n" + "All".padEnd(PAD) + formatDb(toDb(result.overallRms), "dBFS"), fullSpan = true))

            result.drPerChannel?.takeIf { it.isNotEmpty() }?.let { drArr ->
                add(data(R.string.analysis_per_channel_dr, drArr.indices.joinToString("\n") { c ->
                    val crest = ratioToDb(result.peak[c], result.rms[c])
                    "${channels[c].padEnd(PAD)}DR${Math.round(drArr[c])} · crest ${formatDb(crest, "dB")}"
                }, fullSpan = true))
            }

            add(data(R.string.analysis_dc_offset, perChannel(channels, result.dcOffset) {
                String.format(Locale.getDefault(), "%+.4f %%", it * 100f)
            }, fullSpan = true))

            // EBU R128 / BS.1770 loudness
            add(data(R.string.analysis_integrated_loudness, formatDb(result.integratedLufs.toFloat(), "LUFS")))
            add(data(R.string.analysis_loudness_range, String.format(Locale.getDefault(), "%.1f LU", result.loudnessRangeLu)))
            add(data(R.string.analysis_max_momentary, formatDb(result.maxMomentaryLufs.toFloat(), "LUFS")))
            add(data(R.string.analysis_max_short_term, formatDb(result.maxShortTermLufs.toFloat(), "LUFS")))
            add(data(R.string.analysis_true_peak, formatDb(result.truePeakDbtp.toFloat(), "dBTP")))
            add(data(R.string.analysis_plr, result.plrDb?.let { formatDb(it.toFloat(), "dB") } ?: "–"))
            add(data(R.string.analysis_suggested_gain, result.suggestedGainDb?.let {
                String.format(Locale.getDefault(), "%+.2f dB", it)
            } ?: "–"))
            result.headroomDb?.let {
                add(data(R.string.analysis_headroom, formatDb(it.toFloat(), "dB")))
            }
            result.afterSuggestedGainDbtp?.let {
                add(data(R.string.analysis_after_suggested_gain, formatDb(it.toFloat(), "dBTP")))
            }

            // Stereo image and silence
            if (result.channelCount >= 2) {
                add(data(R.string.analysis_correlation, result.correlation?.let {
                    String.format(Locale.getDefault(), "%+.3f", it)
                } ?: "–"))
                add(data(R.string.analysis_side_mid, result.sideToMidDb?.let { formatDb(it.toFloat(), "dB") } ?: "–"))
                if (result.identicalChannels) {
                    add(data(R.string.analysis_stereo_note, getString(R.string.analysis_identical_channels), fullSpan = true))
                } else if (result.reversedPolarity) {
                    add(data(R.string.analysis_stereo_note, getString(R.string.analysis_reversed_polarity), fullSpan = true))
                }
            }
            add(data(R.string.analysis_leading_silence, String.format(Locale.getDefault(), "%.2f s", result.leadingSilenceMs / 1000.0)))
            add(data(R.string.analysis_trailing_silence, String.format(Locale.getDefault(), "%.2f s", result.trailingSilenceMs / 1000.0)))
            result.likelyUpsampledFromHz?.let {
                add(data(R.string.analysis_upsampled_from, formatHz(it.toFloat()), fullSpan = true))
            }
        }
    }

    private fun verdictText(result: AudioAnalysisResult): String {
        return when (result.verdict) {
            AudioAnalysisResult.Verdict.CLEAN -> getString(R.string.analysis_verdict_clean)
            AudioAnalysisResult.Verdict.LOSSY_FORMAT -> getString(R.string.analysis_verdict_lossy_format)
            AudioAnalysisResult.Verdict.LIKELY_TRANSCODE ->
                getString(R.string.analysis_verdict_transcode, formatHz(result.bandwidthHz))
            AudioAnalysisResult.Verdict.LIKELY_UPSAMPLED ->
                getString(R.string.analysis_verdict_upsampled, formatHz(result.bandwidthHz))
            AudioAnalysisResult.Verdict.SILENT -> getString(R.string.analysis_verdict_silent)
        }
    }

    private fun bandwidthText(result: AudioAnalysisResult): String {
        val hz = formatHz(result.bandwidthHz)
        return if (result.sharpCutoff) getString(R.string.analysis_sharp_cutoff, hz) else hz
    }

    private fun decodedAsText(encoding: Int): String {
        return when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> getString(R.string.analysis_bit_depth_float)
            AudioFormat.ENCODING_PCM_8BIT -> getString(R.string.analysis_bit_depth_integer, 8)
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> getString(R.string.analysis_bit_depth_integer, 24)
            AudioFormat.ENCODING_PCM_32BIT -> getString(R.string.analysis_bit_depth_integer, 32)
            else -> getString(R.string.analysis_bit_depth_integer, 16)
        }
    }

    /**
     * Builds a multi-line "label  value" block, one line per channel, in the same
     * padded style the audio information dialog uses for replay gain.
     */
    private inline fun perChannel(labels: List<String>, values: FloatArray, crossinline format: (Float) -> String): String {
        return values.indices.joinToString("\n") { labels[it].padEnd(PAD) + format(values[it]) }
    }

    private fun channelLabels(count: Int): List<String> {
        return when (count) {
            1 -> listOf("Mono")
            2 -> listOf("Left", "Right")
            else -> List(count) { "Ch ${it + 1}" }
        }
    }

    private fun toDb(linear: Float): Float {
        return if (linear > 0f) (20.0 * log10(linear.toDouble())).toFloat() else Float.NEGATIVE_INFINITY
    }

    private fun ratioToDb(numerator: Float, denominator: Float): Float {
        return if (numerator > 0f && denominator > 0f) toDb(numerator / denominator) else Float.NEGATIVE_INFINITY
    }

    private fun formatDb(db: Float, unit: String): String {
        if (db.isInfinite()) return "-∞ $unit"
        // Avoid printing "-0.00 dBFS" when a full-scale peak rounds to zero.
        val clean = if (abs(db) < 0.005f) 0f else db
        return String.format(Locale.getDefault(), "%.2f %s", clean, unit)
    }

    private fun formatTimestampMs(ms: Long): String {
        val totalTenths = (ms / 100L).coerceAtLeast(0L)
        val tenths = totalTenths % 10L
        val totalSec = totalTenths / 10L
        val sec = totalSec % 60L
        val min = totalSec / 60L
        return String.format(Locale.US, "%d:%02d.%d", min, sec, tenths)
    }

    private fun formatClipping(result: AudioAnalysisResult): String {
        if (result.clipEvents == 0L || result.clippedSamples == 0L) {
            return "0 events, 0 samples"
        }
        val first = result.firstClipMs?.let { "first at ${formatTimestampMs(it)}" }.orEmpty()
        val longest = if (result.longestClipRun > 0) {
            val at = result.longestClipMs?.let { " at ${formatTimestampMs(it)}" }.orEmpty()
            "longest ${result.longestClipRun} samples$at"
        } else ""
        val details = listOf(first, longest).filter { it.isNotEmpty() }.joinToString(", ")
        return "${result.clipEvents} events, ${result.clippedSamples} samples" +
                if (details.isNotEmpty()) "\n$details" else ""
    }

    private fun formatHz(hz: Float): String {
        return if (abs(hz) >= 1000f) {
            String.format(Locale.getDefault(), "%.1f kHz", hz / 1000f)
        } else {
            String.format(Locale.getDefault(), "%.0f Hz", hz)
        }
    }

    private fun getString(resId: Int, vararg args: Any): String {
        return getApplication<Application>().getString(resId, *args)
    }

    private fun data(type: Int, value: String, fullSpan: Boolean = false) =
        Data(type = type, value = value, isFullSpan = fullSpan)

    @AssistedFactory
    interface Factory {
        fun create(audio: Audio): AudioAnalysisViewModel
    }

    companion object {
        private const val TAG = "AudioAnalysisViewModel"
        private const val PAD = 8
    }
}
