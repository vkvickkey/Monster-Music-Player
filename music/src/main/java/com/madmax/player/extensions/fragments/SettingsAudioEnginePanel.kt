package com.madmax.player.extensions.fragments

import android.util.Log
import android.widget.TextView
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.madmax.player.engine.diagnostics.SignalTest
import com.madmax.player.R
import com.madmax.player.core.dsp.Dither
import com.madmax.player.core.dsp.Dynamics
import com.madmax.player.core.output.OutputBuffer
import com.madmax.player.core.output.OutputPcmFormat
import com.madmax.player.core.output.UsbQuirks
import com.madmax.player.core.playback.HeadsetButtonPolicy
import com.madmax.player.core.playback.TrackResumePolicy
import com.madmax.player.decorations.popups.PopupMenuItem
import com.madmax.player.decorations.popups.SharedScrollViewPopup
import com.madmax.player.decorations.seekbars.MadMaxSeekbar
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.dialogs.app.AudioPipelineDialog.Companion.showAudioPipeline
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.models.SeekbarState
import com.madmax.player.ui.preferences.sub.AudioSubPanel
import com.madmax.player.manager.TrackPositionStore
import com.madmax.player.engine.output.AudioAutoConfigurator
import com.madmax.player.engine.output.AudioCapabilityProbe
import com.madmax.player.engine.output.OutputBackendSupport
import com.madmax.player.engine.output.SampleRatePolicy
import com.madmax.player.engine.audio.NativeResampler
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.AudioSettingsReset
import com.madmax.player.preferences.EqualizerPreferences
import com.madmax.player.preferences.OutputProfilePreferences
import com.madmax.player.preferences.PlaybackPreferences
import java.util.Locale
import kotlin.math.roundToInt
import java.util.function.Supplier

/**
 * Rows of the Audio engine settings screen, shown by [BasePreferenceFragment.createEnginePanel].
 * Kept in its own file to keep BasePreferenceFragment small; as an extension it reaches the
 * fragment's protected helpers through the `panel…` bridges declared there.
 */
internal fun BasePreferenceFragment.buildEnginePanel(): List<Preference> = buildEngineSection(null)

/**
 * Runs [SignalTest] off the main thread (it takes a few seconds of native processing) and shows
 * what it measured. One run at a time.
 */
private fun BasePreferenceFragment.runSignalTest() {
    if (signalTestRunning) return
    signalTestRunning = true
    Toast.makeText(requireContext(), R.string.signal_test_running, Toast.LENGTH_SHORT).show()
    viewLifecycleOwner.lifecycleScope.launch {
        val text = try {
            withContext(Dispatchers.Default) { SignalTest.toText(SignalTest.runAll()) }
        } catch (e: Throwable) {
            Log.e("SignalTest", "Signal test failed", e)
            "MadMax signal test could not run: ${e.message}"
        } finally {
            signalTestRunning = false
        }
        Log.i("SignalTest", text)
        if (isAdded) showWarning(text)
    }
}

@Volatile
private var signalTestRunning = false

/**
 * Builds either the Poweramp-style top-level Audio menu (`section == "root"`),
 * one dedicated tap-in sub-screen (`"fade"`, `"rg"`, `"focus"`, `"tone"`, `"resampler"`,
 * `"dvc"`, `"output"`, `"decoder"`, `"visualizer"`, `"headset"`, `"playback"`),
 * or the complete flat list (`section == null`, used by Preference Search).
 */
internal fun BasePreferenceFragment.buildEngineSection(section: String?): List<Preference> {
    if (section == "root") {
        fun navRow(title: Int, summary: Int, icon: Int, target: String) = Preference(
                title = title,
                summary = summary,
                icon = icon,
                type = PreferenceType.PANEL,
                onPreferenceAction = { _, _ ->
                    openFragment(AudioSubPanel.newInstance(target), AudioSubPanel.tagFor(target))
                }
        )
        return listOf(
                Preference(
                        title = R.string.audio_info,
                        summary = R.string.pa_menu_audio_info_summary,
                        icon = R.drawable.ic_equalizer_16dp,
                        type = PreferenceType.NORMAL,
                        onPreferenceAction = { _, _ ->
                            childFragmentManager.showAudioPipeline()
                        }
                ),
                Preference(
                        title = R.string.signal_test,
                        summary = R.string.signal_test_summary,
                        icon = R.drawable.ic_waves,
                        type = PreferenceType.NORMAL,
                        onPreferenceAction = { _, _ -> runSignalTest() }
                ),
                Preference(
                        title = R.string.best_sound,
                        summary = R.string.best_sound_summary,
                        icon = R.drawable.ic_star_16dp,
                        type = PreferenceType.NORMAL,
                        onPreferenceAction = { _, _ ->
                            val result = com.madmax.player.utils.audio.BestSound.apply(requireContext())
                            panelRefreshPreferences()
                            showWarning(listOfNotNull(getString(R.string.best_sound_done), result?.reasons?.joinToString("\n"))
                                    .joinToString("\n"))
                        }
                ),
                navRow(R.string.crossfade, R.string.pa_menu_fade_summary, R.drawable.ic_join_right, AudioSubPanel.SECTION_FADE),
                navRow(R.string.replay_gain, R.string.pa_menu_rg_summary, R.drawable.ic_volume_up, AudioSubPanel.SECTION_RG),
                navRow(R.string.audio_focus, R.string.pa_menu_focus_summary, R.drawable.ic_volume_up, AudioSubPanel.SECTION_FOCUS),
                navRow(R.string.pa_section_eq_tone, R.string.pa_menu_tone_summary, R.drawable.ic_equalizer_16dp, AudioSubPanel.SECTION_TONE),
                navRow(R.string.resampler_quality, R.string.pa_menu_resampler_summary, R.drawable.ic_waves, AudioSubPanel.SECTION_RESAMPLER),
                navRow(R.string.dvc, R.string.pa_menu_dvc_summary, R.drawable.ic_volume_up, AudioSubPanel.SECTION_DVC),
                navRow(R.string.output, R.string.pa_menu_output_summary, R.drawable.ic_speaker, AudioSubPanel.SECTION_OUTPUT),
                navRow(R.string.decoder, R.string.pa_menu_decoder_summary, R.drawable.ic_memory, AudioSubPanel.SECTION_DECODER),
                navRow(R.string.visualizer, R.string.pa_menu_visualizer_summary, R.drawable.ic_graphic_eq, AudioSubPanel.SECTION_VISUALIZER),
                navRow(R.string.pa_section_headset_bt, R.string.pa_menu_headset_summary, R.drawable.ic_headset, AudioSubPanel.SECTION_HEADSET),
                navRow(R.string.pa_section_playback_tweaks, R.string.pa_menu_playback_summary, R.drawable.ic_settings, AudioSubPanel.SECTION_PLAYBACK)
        )
    }

    val preferences = mutableListOf<Preference>()

    val decoderHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.decoder)

    val currentDecoder = Preference(
            title = R.string.decoder,
            summary = R.string.audio_pipeline_summary,
            icon = R.drawable.ic_memory,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (AudioPreferences.getAudioDecoder()) {
                    AudioPreferences.LOCAL_DECODER -> getString(R.string.system_hardware)
                    AudioPreferences.FFMPEG -> getString(R.string.ffmpeg)
                    else -> getString(R.string.automatic)
                }
            },
            onPreferenceAction = { view, callback ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.automatic, summary = getString(R.string.decoder_automatic_desc)),
                                PopupMenuItem(title = R.string.system_hardware),
                                PopupMenuItem(title = R.string.ffmpeg)
                        ),
                        onMenuItemClick = {
                            when (it) {
                                R.string.automatic -> {
                                    AudioPreferences.setAudioDecoder(AudioPreferences.AUTOMATIC_DECODER)
                                    (view as TextView).text = getString(R.string.automatic)
                                }
                                R.string.system_hardware -> {
                                    AudioPreferences.setAudioDecoder(AudioPreferences.LOCAL_DECODER)
                                    (view as TextView).text = getString(R.string.system_hardware)
                                }
                                R.string.ffmpeg -> {
                                    AudioPreferences.setAudioDecoder(AudioPreferences.FFMPEG)
                                    (view as TextView).text = getString(R.string.ffmpeg)
                                }
                            }
                        },
                        onDismiss = {

                        }
                ).show()
            }
    )

    val fallbackToSWToggle = Preference(
            title = R.string.fallback_to_software_decoder,
            summary = R.string.fallback_to_software_decoder_summary,
            icon = R.drawable.ic_warning_12dp,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AudioPreferences.setFallbackToSoftwareDecoder((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isFallbackToSoftwareDecoderEnabled()
            }
    )

    val outputHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.output)

    /**
     * Popup that lets the user choose which low-level audio API writes the final PCM
     * to the hardware. OpenSL ES Output is the safe default; AAudio, generic Oboe and
     * AudioTrack are available for device testing and comparison.
     */
    val sinkPopup = Preference(
            title = R.string.output_sink,
            summary = R.string.output_sink_summary,
            icon = R.drawable.ic_speaker,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (AudioPreferences.getOutputSink()) {
                    AudioPreferences.SINK_AAUDIO -> getString(R.string.aaudio_enabled)
                    AudioPreferences.SINK_OBOE -> getString(R.string.oboe)
                    AudioPreferences.SINK_OPENSL -> getString(R.string.opensl_es)
                    else -> getString(R.string.audiotrack)
                }
            },
            onPreferenceAction = { view, _ ->
                val supported = OutputBackendSupport.supportedSinks()
                val choices = listOf(
                        AudioPreferences.SINK_OPENSL to (R.string.opensl_es to R.string.opensl_es_desc),
                        AudioPreferences.SINK_AAUDIO to (R.string.aaudio_enabled to R.string.aaudio_desc),
                        AudioPreferences.SINK_OBOE to (R.string.oboe to R.string.oboe_desc),
                        AudioPreferences.SINK_AUDIO_TRACK to (R.string.audiotrack to R.string.audiotrack_desc)
                ).filter { (sink, _) -> sink in supported }
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = choices.map { (_, labels) ->
                            PopupMenuItem(title = labels.first, summary = getString(labels.second))
                        },
                        onMenuItemClick = { itemResId ->
                            choices.firstOrNull { (_, labels) -> labels.first == itemResId }?.let { (sink, labels) ->
                                AudioPreferences.setOutputSink(sink)
                                (view as TextView).text = getString(labels.first)
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val outputBufferPopup = choicePopup(
            R.string.output_buffer, R.string.output_buffer_summary, OutputBuffer.PRESETS_MS,
            {
                when (it) {
                    OutputBuffer.LOW_LATENCY_MS -> getString(R.string.output_buffer_ms_low_latency, it)
                    OutputBuffer.NORMAL_MS -> getString(R.string.output_buffer_ms_recommended, it)
                    else -> getString(R.string.output_buffer_ms, it)
                }
            },
            AudioPreferences::getOutputBufferMs, AudioPreferences::setOutputBufferMs)

    val outputPcmFormatPopup = choicePopup(
            R.string.output_pcm_format, R.string.output_pcm_format_summary, OutputPcmFormat.CHOICES,
            {
                getString(when (it) {
                    OutputPcmFormat.INT16 -> R.string.output_pcm_format_16
                    OutputPcmFormat.INT24 -> R.string.output_pcm_format_24
                    OutputPcmFormat.INT32 -> R.string.output_pcm_format_32
                    else -> R.string.output_pcm_format_float
                })
            },
            AudioPreferences::getOutputPcmFormat, AudioPreferences::setOutputPcmFormat)

    val usbDacControl = Preference(
            title = R.string.usb_dac,
            summary = R.string.usb_dac_experimental_summary,
            icon = R.drawable.ic_usb,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AudioPreferences.setUsbDac((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isUsbDacEnabled()
            }
    )

    val hiresToggle = Preference(
            title = R.string.high_resolution_output,
            summary = R.string.high_resolution_output_summary,
            icon = R.drawable.ic_hires_12dp,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AudioPreferences.setHiresOutput((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isHiresOutputEnabled()
            }
    )

    /**
     * Output sample rate: Follow Track (default) or one fixed rate. The engine's
     * SampleRatePolicy still checks the rate against what the device reports.
     */
    val sampleRateChoices = intArrayOf(
            AudioPreferences.OUTPUT_SAMPLE_RATE_FOLLOW_TRACK,
            44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)

    fun sampleRateLabel(rate: Int): String =
        if (rate == AudioPreferences.OUTPUT_SAMPLE_RATE_FOLLOW_TRACK) getString(R.string.follow_track)
        else AudioCapabilityProbe.formatRate(rate)

    val outputSampleRatePopup = Preference(
            title = R.string.output_sample_rate,
            summary = R.string.output_sample_rate_summary,
            icon = R.drawable.ic_hires_12dp,
            type = PreferenceType.POPUP,
            valueProvider = { sampleRateLabel(AudioPreferences.getOutputSampleRate()) },
            onPreferenceAction = { view, _ ->
                // Only rates this output reports (all of them when it reports none), plus the one
                // already chosen, so a rate the device can't open isn't offered.
                val offered = SampleRatePolicy.offeredRates(sampleRateChoices,
                        AudioCapabilityProbe.currentOutput(requireContext())?.sampleRates ?: IntArray(0),
                        AudioPreferences.getOutputSampleRate())
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = offered.map { PopupMenuItem(title = sampleRateLabel(it)) },
                        onMenuItemClick = { index ->
                            offered.getOrNull(index)?.let { rate ->
                                AudioPreferences.setOutputSampleRate(rate)
                                (view as TextView).text = sampleRateLabel(rate)
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val baseRateToggle = Preference(
            title = R.string.base_rate_scaling,
            summary = R.string.base_rate_scaling_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setPreferBaseRate((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isPreferBaseRateEnabled()
            }
    )

    val sampleRateHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.sample_rate_and_bit_perfect)

    val autoConfigureAction = Preference(
            title = R.string.auto_configure_audio,
            summary = R.string.auto_configure_audio_summary,
            icon = R.drawable.ic_hires_12dp,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { _, _ ->
                val result = AudioAutoConfigurator.applyForCurrentOutput(requireContext())
                if (result == null) {
                    showWarning(R.string.auto_configure_failed)
                } else {
                    panelRefreshPreferences()
                    showWarning(result.reasons.joinToString("\n"))
                }
            }
    )

    val autoConfigureNewOutputsToggle = Preference(
            title = R.string.auto_configure_new_outputs,
            summary = R.string.auto_configure_new_outputs_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setAutoConfigureOutputs((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isAutoConfigureOutputsEnabled()
            }
    )

    val allowedRatePresets = listOf(
            R.string.allowed_rates_all to SampleRatePolicy.ALL_RATES_MASK,
            R.string.allowed_rates_up_to_384 to SampleRatePolicy.maskOf(
                    44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000),
            R.string.allowed_rates_up_to_192 to SampleRatePolicy.maskOf(
                    44_100, 48_000, 88_200, 96_000, 176_400, 192_000),
            R.string.allowed_rates_up_to_96 to SampleRatePolicy.maskOf(44_100, 48_000, 88_200, 96_000),
            R.string.allowed_rates_base_only to SampleRatePolicy.maskOf(44_100, 48_000)
    )

    fun allowedRatesLabel(mask: Int): String =
        getString(allowedRatePresets.firstOrNull { it.second == mask }?.first ?: R.string.allowed_rates_custom)

    val allowedRatesPopup = Preference(
            title = R.string.allowed_sample_rates,
            summary = R.string.allowed_sample_rates_summary,
            icon = -1,
            type = PreferenceType.POPUP,
            valueProvider = { allowedRatesLabel(AudioPreferences.getAllowedSampleRates()) },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = allowedRatePresets.map { PopupMenuItem(title = getString(it.first)) },
                        onMenuItemClick = { index ->
                            allowedRatePresets.getOrNull(index)?.let { (_, mask) ->
                                AudioPreferences.setAllowedSampleRates(mask)
                                (view as TextView).text = allowedRatesLabel(mask)
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val gaplessRateSwitchToggle = Preference(
            title = R.string.gapless_rate_switch,
            summary = R.string.gapless_rate_switch_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setGaplessRateSwitch((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isGaplessRateSwitchEnabled()
            }
    )

    val usbBitDepthChoices = intArrayOf(AudioPreferences.USB_BIT_DEPTH_AUTO, 16, 24, 32)

    fun usbBitDepthLabel(bits: Int): String =
        if (bits == AudioPreferences.USB_BIT_DEPTH_AUTO) getString(R.string.usb_bit_depth_auto)
        else getString(R.string.bit_depth_value, bits)

    val usbBitDepthPopup = Preference(
            title = R.string.usb_bit_depth,
            summary = R.string.usb_bit_depth_summary,
            icon = -1,
            type = PreferenceType.POPUP,
            valueProvider = { usbBitDepthLabel(AudioPreferences.getUsbBitDepth()) },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = usbBitDepthChoices.map { PopupMenuItem(title = usbBitDepthLabel(it)) },
                        onMenuItemClick = { index ->
                            usbBitDepthChoices.getOrNull(index)?.let { bits ->
                                AudioPreferences.setUsbBitDepth(bits)
                                (view as TextView).text = usbBitDepthLabel(bits)
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val bitPerfectToggle = Preference(
            title = R.string.bit_perfect,
            summary = R.string.bit_perfect_summary,
            icon = R.drawable.ic_usb,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setBitPerfect((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isBitPerfectEnabled()
            }
    )

    val crossfadeHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.crossfade)

    val crossfadeToggle = Preference(
            title = R.string.crossfade,
            summary = R.string.crossfade_summary,
            icon = R.drawable.ic_join_right,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AudioPreferences.setCrossfadeEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isCrossfadeEnabled()
            }
    )

    val crossfadeManualSkipToggle = Preference(
            title = R.string.crossfade_manual_skips,
            summary = R.string.crossfade_manual_skips_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AudioPreferences.setCrossfadeManualSkip((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isCrossfadeManualSkipEnabled()
            }
    )

    val crossfadeDurationSlider = Preference(
            title = R.string.crossfade_duration,
            summary = R.string.crossfade_duration_summary,
            icon = R.drawable.ic_timelapse,
            type = PreferenceType.SLIDER,
            valueProvider = {
                Log.d(TAG, AudioPreferences.getCrossfadeDuration().toString())
                SeekbarState(
                        position = AudioPreferences.getCrossfadeDuration().toFloat(),
                        max = 10000F,
                        min = 1000F,
                        stepSize = 500F,
                        default = AudioPreferences.DEFAULT_CROSSFADE_DURATION.toFloat(),
                        leftLabel = false,
                        rightLabel = true,
                        rightLabelProvider = { progress, _, _ ->
                            String.format(Locale.getDefault(), "%.1f s", progress / 1000f)
                        },
                )
            },
            onPreferenceAction = { view, _ ->
                AudioPreferences.setCrossfadeDuration((view as MadMaxSeekbar).getProgress().toLong())
            }
    )

    val visualizerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.visualizer)

    val fftResolutionPopup = Preference(
            title = R.string.fft_resolution,
            summary = R.string.fft_resolution_summary,
            icon = R.drawable.ic_graphic_eq,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (AudioPreferences.getFftResolution()) {
                    AudioPreferences.FFT_RESOLUTION_VERY_LOW -> getString(R.string.fft_resolution_very_low)
                    AudioPreferences.FFT_RESOLUTION_LOW -> getString(R.string.fft_resolution_low)
                    AudioPreferences.FFT_RESOLUTION_HIGH -> getString(R.string.fft_resolution_high)
                    AudioPreferences.FFT_RESOLUTION_ULTRA -> getString(R.string.fft_resolution_ultra)
                    else -> getString(R.string.fft_resolution_normal)
                }
            },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.fft_resolution_very_low),
                                PopupMenuItem(title = R.string.fft_resolution_low),
                                PopupMenuItem(title = R.string.fft_resolution_normal),
                                PopupMenuItem(title = R.string.fft_resolution_high),
                                PopupMenuItem(title = R.string.fft_resolution_ultra)
                        ),
                        onMenuItemClick = {
                            when (it) {
                                R.string.fft_resolution_very_low -> {
                                    AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_VERY_LOW)
                                    (view as TextView).text = getString(R.string.fft_resolution_very_low)
                                }
                                R.string.fft_resolution_low -> {
                                    AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_LOW)
                                    (view as TextView).text = getString(R.string.fft_resolution_low)
                                }
                                R.string.fft_resolution_high -> {
                                    AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_HIGH)
                                    (view as TextView).text = getString(R.string.fft_resolution_high)
                                }
                                R.string.fft_resolution_ultra -> {
                                    AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_ULTRA)
                                    (view as TextView).text = getString(R.string.fft_resolution_ultra)
                                }
                                else -> {
                                    AudioPreferences.setFftResolution(AudioPreferences.FFT_RESOLUTION_NORMAL)
                                    (view as TextView).text = getString(R.string.fft_resolution_normal)
                                }
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val audioQualityHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.audio_quality)

    // Resampler engines like Poweramp's: SoX and FFmpeg SWR, plus MadMax's own sinc. A type this
    // build lacks (SWR needs FFmpeg's libswresample) isn't offered.
    val resamplerTypes = listOf(
            AudioPreferences.RESAMPLER_TYPE_SOX to R.string.resampler_engine_sox,
            AudioPreferences.RESAMPLER_TYPE_SWR to R.string.resampler_engine_swr,
            AudioPreferences.RESAMPLER_TYPE_BUILT_IN to R.string.resampler_engine_built_in
    ).filter { NativeResampler.isTypeAvailable(it.first) }

    fun resamplerTypeLabel(): Int {
        val type = NativeResampler.effectiveType(AudioPreferences.getResamplerType())
        return resamplerTypes.firstOrNull { it.first == type }?.second ?: R.string.resampler_engine_built_in
    }

    val resamplerTypePopup = Preference(
            title = R.string.resampler_engine,
            summary = R.string.resampler_engine_summary,
            icon = R.drawable.ic_swap,
            type = PreferenceType.POPUP,
            valueProvider = { getString(resamplerTypeLabel()) },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = resamplerTypes.map { PopupMenuItem(title = it.second) },
                        onMenuItemClick = { title ->
                            val type = resamplerTypes.firstOrNull { it.second == title }?.first
                                    ?: AudioPreferences.RESAMPLER_TYPE_BUILT_IN
                            AudioPreferences.setResamplerType(type)
                            (view as TextView).text = getString(resamplerTypeLabel())
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val resamplerQualityPopup = Preference(
            title = R.string.resampler_quality,
            summary = R.string.resampler_quality_summary,
            icon = R.drawable.ic_memory,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (AudioPreferences.getResamplerQuality()) {
                    AudioPreferences.RESAMPLER_QUALITY_FAST -> getString(R.string.resampler_quality_fast)
                    AudioPreferences.RESAMPLER_QUALITY_HIGH -> getString(R.string.resampler_quality_high)
                    AudioPreferences.RESAMPLER_QUALITY_ULTRA -> getString(R.string.resampler_quality_ultra)
                    else -> getString(R.string.resampler_quality_standard)
                }
            },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.resampler_quality_fast),
                                PopupMenuItem(title = R.string.resampler_quality_standard),
                                PopupMenuItem(title = R.string.resampler_quality_high),
                                PopupMenuItem(title = R.string.resampler_quality_ultra)
                        ),
                        onMenuItemClick = {
                            val quality = when (it) {
                                R.string.resampler_quality_fast -> AudioPreferences.RESAMPLER_QUALITY_FAST
                                R.string.resampler_quality_high -> AudioPreferences.RESAMPLER_QUALITY_HIGH
                                R.string.resampler_quality_ultra -> AudioPreferences.RESAMPLER_QUALITY_ULTRA
                                else -> AudioPreferences.RESAMPLER_QUALITY_STANDARD
                            }
                            AudioPreferences.setResamplerQuality(quality)
                            (view as TextView).text = getString(it)
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val resamplerPhases = listOf(
            AudioPreferences.RESAMPLER_PHASE_LINEAR to R.string.resampler_phase_linear,
            AudioPreferences.RESAMPLER_PHASE_INTERMEDIATE to R.string.resampler_phase_intermediate,
            AudioPreferences.RESAMPLER_PHASE_MINIMUM to R.string.resampler_phase_minimum)

    fun resamplerPhaseLabel(): Int =
        resamplerPhases.firstOrNull { it.first == AudioPreferences.getResamplerPhase() }?.second
                ?: R.string.resampler_phase_linear

    // SoX only: the summary says so, and Audio Info names the phase only when SoX runs.
    val resamplerPhasePopup = Preference(
            title = R.string.resampler_phase,
            summary = R.string.resampler_phase_summary,
            icon = -1,
            type = PreferenceType.POPUP,
            valueProvider = { getString(resamplerPhaseLabel()) },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = resamplerPhases.map { PopupMenuItem(title = it.second) },
                        onMenuItemClick = { title ->
                            val phase = resamplerPhases.firstOrNull { it.second == title }?.first
                                    ?: AudioPreferences.RESAMPLER_PHASE_LINEAR
                            AudioPreferences.setResamplerPhase(phase)
                            (view as TextView).text = getString(resamplerPhaseLabel())
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val cutoffChoices = listOf(0.80f, 0.85f, 0.90f, 0.93f, 0.95f, 0.97f, 0.99f)
    fun cutoffLabel(value: Float): String = String.format(Locale.US, "%d%%", (value * 100f).roundToInt())

    val resamplerCutoffPopup = Preference(
            title = R.string.resampler_cutoff,
            summary = R.string.resampler_cutoff_summary,
            icon = R.drawable.ic_graphic_eq,
            type = PreferenceType.POPUP,
            valueProvider = {
                cutoffLabel(AudioPreferences.getResamplerCutoff())
            },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = cutoffChoices.map { PopupMenuItem(title = cutoffLabel(it)) },
                        onMenuItemClick = { index ->
                            // Items are labels, so the callback receives the item's position.
                            val value = cutoffChoices.getOrNull(index) ?: AudioPreferences.DEFAULT_RESAMPLER_CUTOFF
                            AudioPreferences.setResamplerCutoff(value)
                            (view as TextView).text = cutoffLabel(value)
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val ditherToggle = Preference(
            title = R.string.dither,
            summary = R.string.dither_summary,
            icon = R.drawable.ic_tonality,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setDither((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isDitherEnabled()
            }
    )

    val dsdOutputPopup = choicePopup(
            R.string.dsd_output, R.string.dsd_output_summary,
            intArrayOf(AudioPreferences.DSD_OUTPUT_PCM, AudioPreferences.DSD_OUTPUT_DOP, AudioPreferences.DSD_OUTPUT_NATIVE),
            {
                getString(when (it) {
                    AudioPreferences.DSD_OUTPUT_DOP -> R.string.dsd_output_dop
                    AudioPreferences.DSD_OUTPUT_NATIVE -> R.string.dsd_output_native
                    else -> R.string.dsd_output_pcm
                })
            },
            AudioPreferences::getDsdOutputMode, AudioPreferences::setDsdOutputMode)

    val dsdPcmRatePopup = choicePopup(
            R.string.dsd_pcm_rate, R.string.dsd_pcm_rate_summary, AudioPreferences.DSD_PCM_RATES,
            { getString(R.string.dsd_pcm_rate_value, it / 1000f) },
            AudioPreferences::getDsdPcmRate, AudioPreferences::setDsdPcmRate)

    val dsdRemasterPopup = choicePopup(
            R.string.dsd_remastering, R.string.dsd_remastering_summary, AudioPreferences.DSD_REMASTER_CHOICES,
            {
                getString(when (it) {
                    176_400 -> R.string.dsd_remastering_dsd64
                    352_800 -> R.string.dsd_remastering_dsd128
                    else -> R.string.off
                })
            },
            AudioPreferences::getDsdRemasterRate, AudioPreferences::setDsdRemasterRate)

    val ditherTypePopup = choicePopup(
            R.string.dither_type, R.string.dither_type_summary, Dither.TYPES,
            {
                getString(when (it) {
                    Dither.TYPE_RECTANGULAR -> R.string.dither_rectangular
                    Dither.TYPE_TRIANGULAR_HIGH_PASS -> R.string.dither_triangular_high_pass
                    Dither.TYPE_SHAPED_LIPSHITZ -> R.string.dither_shaped_lipshitz
                    Dither.TYPE_SHAPED_F_WEIGHTED -> R.string.dither_shaped_f_weighted
                    Dither.TYPE_SHAPED_E_WEIGHTED -> R.string.dither_shaped_e_weighted
                    Dither.TYPE_SHAPED_SHIBATA -> R.string.dither_shaped_shibata
                    Dither.TYPE_SHAPED_SHIBATA_LOW -> R.string.dither_shaped_shibata_low
                    Dither.TYPE_SHAPED_SHIBATA_HIGH -> R.string.dither_shaped_shibata_high
                    else -> R.string.dither_triangular
                })
            },
            AudioPreferences::getDitherType, AudioPreferences::setDitherType)

    val dspBypassToggle = Preference(
            title = R.string.dsp_bypass,
            summary = R.string.dsp_bypass_summary,
            icon = R.drawable.ic_skip,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setDspBypassed((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isDspBypassed()
            }
    )

    val float64Toggle = Preference(
            title = R.string.dsp_float64,
            summary = R.string.dsp_float64_summary,
            icon = R.drawable.ic_hires_12dp,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setDspFloat64((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isDspFloat64()
            }
    )

    val limiterToggle = Preference(
            title = R.string.output_limiter,
            summary = R.string.output_limiter_auto_summary,
            icon = R.drawable.ic_volume_up,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setOutputLimiter((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isOutputLimiterEnabled()
            }
    )

    val limiterCeilingPopup = choicePopup(
            R.string.limiter_ceiling, R.string.limiter_ceiling_summary, Dynamics.LIMITER_CEILINGS_TENTHS_DB,
            { Dynamics.tenthsDbLabel(it) },
            AudioPreferences::getLimiterCeilingTenthsDb, AudioPreferences::setLimiterCeilingTenthsDb)

    val limiterReleasePopup = choicePopup(
            R.string.limiter_release, R.string.limiter_release_summary, Dynamics.LIMITER_RELEASES_MS,
            { getString(R.string.output_buffer_ms, it) },
            AudioPreferences::getLimiterReleaseMs, AudioPreferences::setLimiterReleaseMs)

    val channelSwapToggle = Preference(
            title = R.string.channel_swap,
            summary = R.string.channel_swap_summary,
            icon = R.drawable.ic_headset,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setChannelSwap((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isChannelSwapEnabled()
            }
    )

    val compressorToggle = Preference(
            title = R.string.compressor,
            summary = R.string.compressor_summary,
            icon = R.drawable.ic_volume_up,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                EqualizerPreferences.setNightModeEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                EqualizerPreferences.isNightModeEnabled()
            }
    )

    fun compressorRows() = listOf(
            choicePopup(R.string.compressor_threshold, R.string.compressor_threshold_summary,
                    Dynamics.COMP_THRESHOLDS_DB, { Dynamics.tenthsDbLabel(it * 10) },
                    AudioPreferences::getCompThresholdDb, AudioPreferences::setCompThresholdDb),
            choicePopup(R.string.compressor_ratio, R.string.compressor_ratio_summary,
                    Dynamics.COMP_RATIOS_TENTHS, { Dynamics.ratioLabel(it) },
                    AudioPreferences::getCompRatioTenths, AudioPreferences::setCompRatioTenths),
            choicePopup(R.string.compressor_attack, R.string.compressor_attack_summary,
                    Dynamics.COMP_ATTACKS_MS, { getString(R.string.output_buffer_ms, it) },
                    AudioPreferences::getCompAttackMs, AudioPreferences::setCompAttackMs),
            choicePopup(R.string.compressor_release, R.string.compressor_release_summary,
                    Dynamics.COMP_RELEASES_MS, { getString(R.string.output_buffer_ms, it) },
                    AudioPreferences::getCompReleaseMs, AudioPreferences::setCompReleaseMs),
            choicePopup(R.string.compressor_makeup, R.string.compressor_makeup_summary,
                    Dynamics.COMP_MAKEUPS_TENTHS_DB, { Dynamics.tenthsDbLabel(it) },
                    AudioPreferences::getCompMakeupTenthsDb, AudioPreferences::setCompMakeupTenthsDb))

    val crossfeedToggle = Preference(
            title = R.string.crossfeed,
            summary = R.string.crossfeed_summary,
            icon = R.drawable.ic_headset,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setCrossfeed((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isCrossfeedEnabled()
            }
    )

    val monoToggle = Preference(
            title = R.string.mono_output,
            summary = R.string.mono_output_summary,
            icon = R.drawable.ic_headset,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                AudioPreferences.setMonoOutput((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isMonoOutputEnabled()
            }
    )

    val perOutputProfilesToggle = Preference(
            title = R.string.per_output_profiles,
            summary = R.string.per_output_profiles_summary,
            icon = R.drawable.ic_speaker,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                OutputProfilePreferences.setPerOutputProfilesEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                OutputProfilePreferences.isPerOutputProfilesEnabled()
            }
    )

    // 0 shows how many outputs have saved settings; 1..4 forget one output; 5 forgets all.
    val perOutputCategoryNames = intArrayOf(R.string.output_speaker, R.string.output_wired,
            R.string.output_bluetooth, R.string.output_usb_dac)
    val perOutputForgetPopup = choicePopup(
            R.string.per_output_saved, R.string.per_output_saved_summary, intArrayOf(0, 1, 2, 3, 4, 5),
            {
                when (it) {
                    0 -> {
                        val saved = OutputProfilePreferences.savedCategories()
                        if (saved.isEmpty()) getString(R.string.per_output_none)
                        else saved.joinToString(", ") { c ->
                            getString(perOutputCategoryNames[OutputProfilePreferences.CATEGORIES.indexOf(c)])
                        }
                    }
                    5 -> getString(R.string.per_output_forget_all)
                    else -> getString(R.string.per_output_forget_one, getString(perOutputCategoryNames[it - 1]))
                }
            },
            { 0 },
            {
                when (it) {
                    5 -> OutputProfilePreferences.forgetAllProfiles()
                    in 1..4 -> OutputProfilePreferences.forgetProfile(OutputProfilePreferences.CATEGORIES[it - 1])
                }
            })

    val perDeviceProfilesToggle = toggleRow(R.string.per_device_profiles, R.string.per_device_profiles_summary,
            OutputProfilePreferences::isPerDeviceProfilesEnabled, OutputProfilePreferences::setPerDeviceProfilesEnabled)

    // 0 lists the devices with their own settings; 1..n forget one; n + 1 forgets them all.
    val savedDevices = OutputProfilePreferences.savedDevices()
    val perDeviceForgetPopup = choicePopup(
            R.string.per_device_saved, R.string.per_device_saved_summary,
            IntArray(if (savedDevices.isEmpty()) 1 else savedDevices.size + 2) { it },
            {
                when (it) {
                    0 -> if (savedDevices.isEmpty()) getString(R.string.per_output_none)
                         else savedDevices.joinToString(", ") { d -> d.second }
                    savedDevices.size + 1 -> getString(R.string.per_device_forget_all)
                    else -> getString(R.string.per_output_forget_one, savedDevices[it - 1].second)
                }
            },
            { 0 },
            {
                when (it) {
                    0 -> Unit
                    savedDevices.size + 1 -> savedDevices.forEach { d -> OutputProfilePreferences.forgetProfile(d.first) }
                    else -> OutputProfilePreferences.forgetProfile(savedDevices[it - 1].first)
                }
                if (it != 0) panelRefreshPreferences()
            })

    val resetAudioSettings = Preference(
            title = R.string.reset_audio_settings,
            summary = R.string.reset_audio_settings_summary,
            icon = -1,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { _, _ ->
                panelSureDialog {
                    if (it) {
                        val changed = AudioSettingsReset.reset()
                        showWarning(getString(R.string.reset_audio_settings_done, changed))
                        panelRefreshPreferences()
                    }
                }
            }
    )

    val playbackHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.playback)

    val resumeOnHeadsetToggle = Preference(
            title = R.string.resume_on_headset,
            summary = R.string.resume_on_headset_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                PlaybackPreferences.setResumeOnHeadset((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier { PlaybackPreferences.isResumeOnHeadsetEnabled() }
    )

    val resumeOnBluetoothToggle = Preference(
            title = R.string.resume_on_bluetooth,
            summary = R.string.resume_on_bluetooth_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                PlaybackPreferences.setResumeOnBluetooth((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier { PlaybackPreferences.isResumeOnBluetoothEnabled() }
    )

    val pauseOnUsbConnectionToggle = Preference(
            title = R.string.pause_on_usb_connection,
            summary = R.string.pause_on_usb_connection_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                PlaybackPreferences.setPauseOnUsbConnection((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier { PlaybackPreferences.isPauseOnUsbConnectionEnabled() }
    )

    val stereoDownmixing = Preference(
            title = R.string.force_stereo_downmixing,
            summary = R.string.force_stereo_downmixing_summary,
            icon = R.drawable.ic_headset,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AudioPreferences.setIsStereoDownmixForced((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isStereoDownmixForced()
            }
    )

    val gaplessToggle = Preference(
            title = R.string.gapless_playback,
            summary = R.string.gapless_playback_summary,
            icon = R.drawable.ic_join,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AudioPreferences.setGaplessPlayback((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isGaplessPlaybackEnabled()
            }
    )

    val skipSilenceToggle = Preference(
            title = R.string.skip_silence,
            summary = R.string.skip_silence_summary,
            icon = R.drawable.ic_skip,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AudioPreferences.setSkipSilence((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AudioPreferences.isSkipSilenceEnabled()
            }
    )

    /** How quiet counts as silence for skip silence (dBFS). */
    val skipSilenceThreshold = Preference(
            title = R.string.skip_silence_threshold,
            summary = R.string.skip_silence_threshold_summary,
            icon = R.drawable.ic_skip,
            type = PreferenceType.SLIDER,
            valueProvider = {
                SeekbarState(
                        position = AudioPreferences.getSkipSilenceThresholdDb(),
                        max = -40F,
                        min = -80F,
                        stepSize = 5F,
                        default = AudioPreferences.DEFAULT_SKIP_SILENCE_THRESHOLD_DB,
                        rightLabel = true,
                        rightLabelProvider = { v, _, _ -> String.format(Locale.US, "%.0f dB", v) })
            },
            onPreferenceAction = { view, _ ->
                AudioPreferences.setSkipSilenceThresholdDb((view as MadMaxSeekbar).getProgress())
            }
    )

    val replayGainHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.replay_gain)

    /**
     * Master switch for tag-based ReplayGain. When turned on, the player reads the
     * REPLAYGAIN_TRACK_GAIN or REPLAYGAIN_ALBUM_GAIN tag from each file and applies
     * the encoded gain automatically every time a new track starts. The manual preamp
     * knob on the equalizer screen still works on top of this.
     */
    val autoReplayGainToggle = Preference(
            title = R.string.auto_replay_gain,
            summary = R.string.auto_replay_gain_summary,
            icon = R.drawable.ic_volume_up,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                EqualizerPreferences.setAutoReplayGainEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                EqualizerPreferences.isAutoReplayGainEnabled()
            }
    )

    /**
     * Selects which embedded tag to read when auto ReplayGain is active.
     * Track mode is the safer default for shuffle playlists because each
     * song was analyzed independently. Album mode keeps the loudness relationship
     * between tracks intact when you listen to a full album in order.
     */
    val replayGainMode = Preference(
            title = R.string.replay_gain_mode,
            summary = R.string.replay_gain_mode_summary,
            icon = -1,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (EqualizerPreferences.getReplayGainMode()) {
                    EqualizerPreferences.REPLAY_GAIN_MODE_ALBUM -> getString(R.string.replay_gain_album)
                    else -> getString(R.string.replay_gain_track)
                }
            },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.replay_gain_track, summary = getString(R.string.replay_gain_track_summary)),
                                PopupMenuItem(title = R.string.replay_gain_album, summary = getString(R.string.replay_gain_album_summary))
                        ),
                        onMenuItemClick = {
                            when (it) {
                                R.string.replay_gain_track -> {
                                    EqualizerPreferences.setReplayGainMode(EqualizerPreferences.REPLAY_GAIN_MODE_TRACK)
                                    (view as TextView).text = getString(R.string.replay_gain_track)
                                }
                                R.string.replay_gain_album -> {
                                    EqualizerPreferences.setReplayGainMode(EqualizerPreferences.REPLAY_GAIN_MODE_ALBUM)
                                    (view as TextView).text = getString(R.string.replay_gain_album)
                                }
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    /** dB value label shared by the ReplayGain sliders. */
    val dbLabel: (Float, Float, Float) -> String = { progress, _, _ ->
        String.format(Locale.getDefault(), "%+.1f dB", progress)
    }

    val replayGainPreamp = Preference(
            title = R.string.replay_gain_preamp,
            summary = R.string.replay_gain_preamp_summary,
            icon = R.drawable.ic_graphic_eq,
            type = PreferenceType.SLIDER,
            valueProvider = {
                SeekbarState(
                        position = EqualizerPreferences.getReplayGainPreamp(),
                        max = 15F,
                        min = -15F,
                        stepSize = 0.5F,
                        default = 0F,
                        rightLabel = true,
                        rightLabelProvider = dbLabel)
            },
            onPreferenceAction = { view, _ ->
                EqualizerPreferences.setReplayGainPreamp((view as MadMaxSeekbar).getProgress())
            }
    )

    val replayGainUntagged = Preference(
            title = R.string.replay_gain_untagged,
            summary = R.string.replay_gain_untagged_summary,
            icon = -1,
            type = PreferenceType.SLIDER,
            valueProvider = {
                SeekbarState(
                        position = EqualizerPreferences.getReplayGainUntagged(),
                        max = 15F,
                        min = -15F,
                        stepSize = 0.5F,
                        default = 0F,
                        rightLabel = true,
                        rightLabelProvider = dbLabel)
            },
            onPreferenceAction = { view, _ ->
                EqualizerPreferences.setReplayGainUntagged((view as MadMaxSeekbar).getProgress())
            }
    )

    val replayGainPeakProtection = Preference(
            title = R.string.replay_gain_peak_protection,
            summary = R.string.replay_gain_peak_protection_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                EqualizerPreferences.setReplayGainPeakProtection((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                EqualizerPreferences.isReplayGainPeakProtectionEnabled()
            }
    )

    // Tone: where the bass and treble controls act (Poweramp: Tone frequency settings).
    val toneHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.tone)

    fun toneFrequencyLabel(hz: Int): String =
        if (hz < 1000) getString(R.string.tone_frequency_hz, hz)
        else getString(R.string.tone_frequency_khz, String.format(Locale.getDefault(), "%.0f", hz / 1000f))

    fun tonePopup(title: Int, summary: Int, choices: IntArray, current: () -> Int, save: (Int) -> Unit) = Preference(
            title = title,
            summary = summary,
            icon = -1,
            type = PreferenceType.POPUP,
            valueProvider = { toneFrequencyLabel(current()) },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = choices.map { PopupMenuItem(title = toneFrequencyLabel(it)) },
                        onMenuItemClick = { index ->
                            choices.getOrNull(index)?.let { hz ->
                                save(hz)
                                (view as TextView).text = toneFrequencyLabel(hz)
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val bassFrequencyPopup = tonePopup(R.string.bass_frequency, R.string.bass_frequency_summary,
            EqualizerPreferences.BASS_FREQ_CHOICES, EqualizerPreferences::getBassFreqHz, EqualizerPreferences::setBassFreqHz)
    val trebleFrequencyPopup = tonePopup(R.string.treble_frequency, R.string.treble_frequency_summary,
            EqualizerPreferences.TREBLE_FREQ_CHOICES, EqualizerPreferences::getTrebleFreqHz, EqualizerPreferences::setTrebleFreqHz)

    // Headset button actions (Poweramp: Headset buttons).
    fun headsetActionLabel(action: Int): String = getString(when (action) {
        HeadsetButtonPolicy.ACTION_PLAY_PAUSE -> R.string.headset_action_play_pause
        HeadsetButtonPolicy.ACTION_NEXT -> R.string.headset_action_next
        HeadsetButtonPolicy.ACTION_PREVIOUS -> R.string.headset_action_previous
        HeadsetButtonPolicy.ACTION_SEEK_FORWARD -> R.string.headset_action_seek_forward
        HeadsetButtonPolicy.ACTION_SEEK_BACK -> R.string.headset_action_seek_back
        else -> R.string.headset_action_nothing
    })

    val headsetButtonsHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.headset_buttons)

    val headsetButtonActionsToggle = Preference(
            title = R.string.headset_button_actions,
            summary = R.string.headset_button_actions_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                PlaybackPreferences.setHeadsetButtonActionsEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier { PlaybackPreferences.isHeadsetButtonActionsEnabled() }
    )

    val headsetDoublePressPopup = choicePopup(
            R.string.headset_double_press, R.string.headset_double_press_summary, HeadsetButtonPolicy.ACTIONS, ::headsetActionLabel,
            PlaybackPreferences::getHeadsetDoublePressAction, PlaybackPreferences::setHeadsetDoublePressAction)

    val headsetTriplePressPopup = choicePopup(
            R.string.headset_triple_press, R.string.headset_triple_press_summary, HeadsetButtonPolicy.ACTIONS, ::headsetActionLabel,
            PlaybackPreferences::getHeadsetTriplePressAction, PlaybackPreferences::setHeadsetTriplePressAction)

    val headsetLongPressPopup = choicePopup(
            R.string.headset_long_press, R.string.headset_long_press_summary, HeadsetButtonPolicy.ACTIONS, ::headsetActionLabel,
            PlaybackPreferences::getHeadsetLongPressAction, PlaybackPreferences::setHeadsetLongPressAction)

    val headsetPressWindowPopup = choicePopup(
            R.string.headset_press_window, R.string.headset_press_window_summary, HeadsetButtonPolicy.PRESS_WINDOW_CHOICES,
            { getString(R.string.headset_press_window_ms, it) },
            PlaybackPreferences::getHeadsetPressWindowMs, PlaybackPreferences::setHeadsetPressWindowMs)

    // Per-track resume (Poweramp: Restore track position).
    val rememberTrackPositionPopup = choicePopup(
            R.string.remember_track_position, R.string.remember_track_position_summary,
            TrackResumePolicy.MIN_MINUTES_CHOICES,
            { if (it <= 0) getString(R.string.remember_track_position_off) else getString(R.string.remember_track_position_minutes, it) },
            PlaybackPreferences::getTrackResumeMinMinutes, PlaybackPreferences::setTrackResumeMinMinutes)

    val resumeRewindPopup = choicePopup(
            R.string.resume_rewind, R.string.resume_rewind_summary,
            TrackResumePolicy.REWIND_SECONDS_CHOICES,
            { if (it <= 0) getString(R.string.resume_rewind_none) else getString(R.string.resume_rewind_seconds, it) },
            PlaybackPreferences::getTrackResumeRewindSeconds, PlaybackPreferences::setTrackResumeRewindSeconds)

    val clearTrackPositions = Preference(
            title = R.string.clear_track_positions,
            summary = R.string.clear_track_positions_summary,
            icon = -1,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { _, _ ->
                panelSureDialog {
                    if (it) {
                        TrackPositionStore(requireContext()).clearAll()
                        showWarning(R.string.done)
                    }
                }
            }
    )

    fun addIf(match: String, block: () -> Unit) {
        if (section == null || section == match) block()
    }

    addIf(AudioSubPanel.SECTION_DECODER) {
        if (section == null) preferences.add(decoderHeader)
        preferences.add(currentDecoder)
        preferences.add(fallbackToSWToggle)
    }
    addIf(AudioSubPanel.SECTION_OUTPUT) {
        if (section == null) preferences.add(outputHeader)
        preferences.add(sinkPopup)
        preferences.add(outputBufferPopup)
        preferences.add(outputPcmFormatPopup)
        // MadMax's own USB DAC driver: shown in every build (was debug-only), labelled experimental.
        preferences.add(usbDacControl)
        preferences.add(usbBitDepthPopup)
        preferences.add(choicePopup(R.string.usb_volume_mode, R.string.usb_volume_mode_summary, UsbQuirks.VOLUME_MODES,
                {
                    getString(when (it) {
                        UsbQuirks.VOLUME_SOFTWARE -> R.string.usb_volume_software
                        UsbQuirks.VOLUME_FIXED -> R.string.usb_volume_fixed
                        else -> R.string.usb_volume_hardware
                    })
                },
                AudioPreferences::getUsbVolumeMode, AudioPreferences::setUsbVolumeMode))
        preferences.add(choicePopup(R.string.usb_warmup, R.string.usb_warmup_summary, UsbQuirks.WARMUP_CHOICES_MS,
                { if (it == 0) getString(R.string.off) else getString(R.string.usb_warmup_value, it) },
                AudioPreferences::getUsbWarmupMs, AudioPreferences::setUsbWarmupMs))
        preferences.add(choicePopup(R.string.usb_idle_release, R.string.usb_idle_release_summary, UsbQuirks.IDLE_RELEASE_CHOICES_S,
                { if (it == 0) getString(R.string.usb_idle_release_never) else getString(R.string.usb_idle_release_value, it) },
                AudioPreferences::getUsbIdleReleaseSeconds, AudioPreferences::setUsbIdleReleaseSeconds))
        preferences.add(toggleRow(R.string.usb_full_speed, R.string.usb_full_speed_summary,
                AudioPreferences::isUsbFullSpeedCompat, AudioPreferences::setUsbFullSpeedCompat))
        preferences.add(toggleRow(R.string.usb_reset_volume, R.string.usb_reset_volume_summary,
                AudioPreferences::isUsbResetVolumeOnRelease, AudioPreferences::setUsbResetVolumeOnRelease))
        preferences.add(dsdOutputPopup)
        preferences.add(dsdPcmRatePopup)
        preferences.add(dsdRemasterPopup)
        preferences.add(hiresToggle)
        preferences.add(sampleRateHeader)
        preferences.add(autoConfigureAction)
        preferences.add(autoConfigureNewOutputsToggle)
        preferences.add(outputSampleRatePopup)
        preferences.add(allowedRatesPopup)
        preferences.add(baseRateToggle)
        preferences.add(gaplessRateSwitchToggle)
        // Shown on every version: the platform bit-perfect mixer needs Android 14+, but MadMax's
        // USB driver (and DoP over it) is bit-perfect on any version.
        preferences.add(bitPerfectToggle)
        preferences.add(dspBypassToggle)
        preferences.addAll(outputExtraToggles())
        preferences.add(perOutputProfilesToggle)
        preferences.add(perOutputForgetPopup)
        preferences.add(perDeviceProfilesToggle)
        preferences.add(perDeviceForgetPopup)
        preferences.add(resetAudioSettings)
    }
    addIf(AudioSubPanel.SECTION_RESAMPLER) {
        if (section == null) preferences.add(audioQualityHeader)
        preferences.add(resamplerTypePopup)
        preferences.add(resamplerQualityPopup)
        preferences.add(resamplerPhasePopup)
        preferences.add(resamplerCutoffPopup)
        preferences.add(ditherToggle)
        preferences.add(ditherTypePopup)
        preferences.add(Preference(
                title = R.string.pa_restore_defaults,
                summary = R.string.pa_restore_resampler_summary,
                icon = -1,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { _, _ ->
                    AudioPreferences.setResamplerType(AudioPreferences.RESAMPLER_TYPE_SOX)
                    AudioPreferences.setResamplerQuality(AudioPreferences.RESAMPLER_QUALITY_HIGH)
                    AudioPreferences.setResamplerPhase(AudioPreferences.RESAMPLER_PHASE_LINEAR)
                    AudioPreferences.setResamplerCutoff(AudioPreferences.DEFAULT_RESAMPLER_CUTOFF)
                    AudioPreferences.setDither(true)
                    AudioPreferences.setDitherType(Dither.TYPE_TRIANGULAR)
                    panelRefreshPreferences()
                    Toast.makeText(requireContext(), R.string.pa_defaults_restored, Toast.LENGTH_SHORT).show()
                }
        ))
    }
    addIf(AudioSubPanel.SECTION_TONE) {
        preferences.add(dspBypassToggle)
        preferences.add(float64Toggle)
        preferences.add(limiterToggle)
        preferences.add(limiterCeilingPopup)
        preferences.add(limiterReleasePopup)
        preferences.add(compressorToggle)
        preferences.addAll(compressorRows())
        preferences.add(crossfeedToggle)
        preferences.add(monoToggle)
        preferences.add(channelSwapToggle)
        if (section == null) preferences.add(toneHeader)
        preferences.add(bassFrequencyPopup)
        preferences.add(trebleFrequencyPopup)
        preferences.addAll(toneQRows())
        preferences.addAll(equalizerExtraRows())
    }
    addIf(AudioSubPanel.SECTION_FADE) {
        if (section == null) preferences.add(crossfadeHeader)
        preferences.add(gaplessToggle)
        preferences.add(skipSilenceToggle)
        preferences.add(skipSilenceThreshold)
        preferences.addAll(playbackTimingRows())
        preferences.add(crossfadeToggle)
        preferences.add(crossfadeDurationSlider)
        preferences.add(crossfadeManualSkipToggle)
        preferences.add(manualCrossfadeRow())
        preferences.addAll(fadeRows())
    }
    addIf(AudioSubPanel.SECTION_VISUALIZER) {
        if (section == null) preferences.add(visualizerHeader)
        preferences.add(fftResolutionPopup)
        preferences.add(visualizerDelayRow())
    }
    addIf(AudioSubPanel.SECTION_PLAYBACK) {
        if (section == null) preferences.add(playbackHeader)
        preferences.add(stereoDownmixing)
        preferences.add(rememberTrackPositionPopup)
        preferences.add(resumeRewindPopup)
        preferences.add(clearTrackPositions)
        preferences.addAll(resumeRows())
        preferences.addAll(scrobbleRows())
        preferences.addAll(streamRows())
        preferences.addAll(notificationRows())
    }
    addIf(AudioSubPanel.SECTION_FOCUS) {
        preferences.addAll(audioFocusRows())
    }
    addIf(AudioSubPanel.SECTION_DVC) {
        preferences.addAll(dvcRows())
    }
    addIf(AudioSubPanel.SECTION_HEADSET) {
        preferences.add(resumeOnHeadsetToggle)
        preferences.add(resumeOnBluetoothToggle)
        preferences.add(pauseOnUsbConnectionToggle)
        preferences.add(headsetButtonsHeader)
        preferences.add(headsetButtonActionsToggle)
        preferences.add(headsetDoublePressPopup)
        preferences.add(headsetTriplePressPopup)
        preferences.add(headsetLongPressPopup)
        preferences.add(headsetPressWindowPopup)
        preferences.addAll(headsetExtraRows())
    }
    addIf(AudioSubPanel.SECTION_RG) {
        if (section == null) preferences.add(replayGainHeader)
        preferences.add(autoReplayGainToggle)
        preferences.add(replayGainMode)
        preferences.add(replayGainPreamp)
        preferences.add(replayGainUntagged)
        preferences.add(replayGainPeakProtection)
    }

    return preferences
}

private const val TAG = "BasePreferenceFragment"
