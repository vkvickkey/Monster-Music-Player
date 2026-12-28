package com.madmax.player.dialogs.app

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.madmax.player.R
import com.madmax.player.core.audioinfo.AudioInfoLabels
import com.madmax.player.core.audioinfo.LiveLevels
import com.madmax.player.core.audioinfo.MeterBallistics
import com.madmax.player.databinding.DialogAudioStateSnapshotBinding
import com.madmax.player.decorations.popups.SharedDialogPopup
import com.madmax.player.decorations.typeface.TypeFaceTextView
import com.madmax.player.dialogs.app.audioinfo.AudioInfoStages
import com.madmax.player.dialogs.app.audioinfo.LevelMeterView
import com.madmax.player.dialogs.app.audioinfo.Stage
import com.madmax.player.dialogs.app.audioinfo.StageArrowView
import com.madmax.player.dialogs.app.audioinfo.StageIcon
import com.madmax.player.dialogs.app.audioinfo.Target
import com.madmax.player.engine.managers.AudioPipelineManager
import com.madmax.player.engine.model.AudioPipelineSnapshot
import com.madmax.player.engine.output.AudioCapabilityProbe
import com.madmax.player.extensions.dialogs.MediaBottomDialogFragment
import com.madmax.player.extensions.fragments.ScopedFragment
import com.madmax.player.theme.managers.ThemeManager
import com.madmax.player.ui.panels.Equalizer
import com.madmax.player.ui.preferences.main.AudioEngine
import com.madmax.player.ui.preferences.sub.AudioSubPanel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Centered morph-dialog that displays a real-time [AudioPipelineSnapshot] for the
 * currently playing audio track.
 *
 * Extends [SharedDialogPopup] so the full [androidx.lifecycle.Lifecycle] and
 * [lifecycleScope] are available for collecting [AudioPipelineManager.snapshotFlow]
 * without requiring a Fragment or a bottom sheet.
 *
 * The dialog observes [AudioPipelineManager.snapshotFlow] and re-binds its views
 * whenever the service pushes an updated snapshot — e.g., on track change, decoder
 * initialization, output-device change, or the 3-second periodic pulse.
 *
 * Each pipeline stage is presented in order:
 *  1. Track Info (format, bit depth, sample rate, bitrate, channels)
 *  2. Decoder (active codec name)
 *  3. Resampler (input rate, output rate, quality)
 *  4. DSP (PCM format, sample rate, EQ preset, stereo expand, buffers, latency)
 *  5. Output Device (device name, bit depth in/out, hardware sample rate)
 *
 * @author Hamza417
 */
class AudioPipelineDialog : MediaBottomDialogFragment() {

    private lateinit var binding: DialogAudioStateSnapshotBinding

    /** Asks for BLUETOOTH_CONNECT so the service can read the active codec (Android 12+). */
    private val bluetoothPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) AudioPipelineManager.requestRefresh()
    }

    companion object {
        private const val TAG = "AudioPipelineDialog"
        private const val LINK_MIN_HEIGHT_DP = 36

        fun newInstance(): AudioPipelineDialog {
            val args = Bundle()
            val fragment = AudioPipelineDialog()
            fragment.arguments = args
            return fragment
        }

        fun FragmentManager.showAudioPipeline() {
            newInstance().show(this, TAG)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        binding = DialogAudioStateSnapshotBinding.inflate(LayoutInflater.from(context), null, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Immediately show whatever the service last pushed so the dialog never
        // opens blank when a snapshot is already available.
        AudioPipelineManager.snapshotFlow.value?.let {
            bindSnapshot(it)
        }

        // Ask the service to push a fresh snapshot right now. This is needed when
        // the dialog opens between periodic pulses, or when the player is paused.
        AudioPipelineManager.requestRefresh()

        startLiveMeter()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                AudioPipelineManager.snapshotFlow
                    .filterNotNull()
                    .collect { snapshot ->
                        Log.d(TAG, "Received new snapshot: $snapshot")
                        bindSnapshot(snapshot)
                    }
            }
        }
    }

    /**
     * Populates every consolidated [com.madmax.player.decorations.typeface.TypeFaceTextView]
     * in the layout with the data from [snapshot].
     *
     * Every field is rendered as a [Spanned] string produced by [createSpannedString]:
     * the label part uses the theme primary text color and the value part uses the
     * secondary text color. All labels are loaded from string resources; dynamic numeric
     * or compound values are formatted via string-resource format strings so the display
     * text never contains hard-coded English literals.
     *
     * @param snapshot The latest fully-populated pipeline snapshot from [AudioPipelineManager].
     */
    private fun bindSnapshot(snapshot: AudioPipelineSnapshot) {
        val b = binding

        // Track Info
        b.valueFormat.text = createSpannedString(
                getString(R.string.format),
                snapshot.trackFormat.ifBlank { "—" })

        b.valueBitDepth.text = createSpannedString(
                getString(R.string.bit_depth),
                if (snapshot.bitDepth > 0) getString(R.string.format_bit_depth, snapshot.bitDepth) else "—")

        b.valueSampleRate.text = createSpannedString(
                getString(R.string.sample_rate),
                if (snapshot.sampleRateHz > 0) getString(R.string.format_hz, snapshot.sampleRateHz) else "—")

        b.valueBitrate.text = createSpannedString(
                getString(R.string.bitrate),
                if (snapshot.bitrateKbps > 0) getString(R.string.format_kbps, snapshot.bitrateKbps) else "—")

        b.valueChannels.text = createSpannedString(
                getString(R.string.channels),
                when (snapshot.channels) {
                    0 -> "—"
                    1 -> getString(R.string.channel_mono)
                    2 -> getString(R.string.channel_stereo)
                    else -> com.madmax.player.core.audioinfo.AudioInfoLabels.channelLayout(snapshot.channels)
                })

        // Decoder
        b.valueDecoderName.text = snapshot.decoderName.ifBlank { "—" }

        // Resampler — Build a detailed chain if multiple resampling stages exist
        val swResampling = snapshot.inputSampleRate > 0 && snapshot.inputSampleRate != snapshot.outputSampleRate
        val hwResampling = snapshot.outputSampleRate > 0 && snapshot.outputSampleRate != snapshot.deviceSampleRate

        val ioRateValue = when {
            swResampling && hwResampling -> {
                val inStr = getString(R.string.format_hz, snapshot.inputSampleRate)
                val midStr = getString(R.string.format_hz, snapshot.outputSampleRate)
                val outStr = getString(R.string.format_hz, snapshot.deviceSampleRate)
                "$inStr ➔ $midStr (MadMax) ➔ $outStr (HAL)"
            }
            swResampling -> {
                val inStr = getString(R.string.format_hz, snapshot.inputSampleRate)
                val outStr = getString(R.string.format_hz, snapshot.outputSampleRate)
                "$inStr ➔ $outStr (MadMax Resampler)"
            }
            hwResampling -> {
                val inStr = getString(R.string.format_hz, snapshot.outputSampleRate)
                val outStr = getString(R.string.format_hz, snapshot.deviceSampleRate)
                "$inStr ➔ $outStr (Android HAL)"
            }
            else -> {
                if (snapshot.inputSampleRate > 0) {
                    getString(R.string.format_hz, snapshot.inputSampleRate) + " (Bit-Perfect)"
                } else "—"
            }
        }

        b.valueResamplerRates.text = createSpannedString(
                getString(R.string.io_rate),
                ioRateValue
        )

        b.valueResamplerType.text = createSpannedString(
                getString(R.string.resampler_type),
                snapshot.resamplerType)

        b.valueResamplerCutoff.text = createSpannedString(
                getString(R.string.resampler_cutoff),
                if (snapshot.resamplerCutoffHz > 0 && snapshot.inputSampleRate > 0) {
                    // Calculate percentage relative to the track's original Nyquist frequency
                    val originalNyquist = snapshot.inputSampleRate / 2
                    val cutOffPercent: Int = (snapshot.resamplerCutoffHz * 100 / originalNyquist).coerceAtMost(100)
                    getString(R.string.format_hz_cutoff, snapshot.resamplerCutoffHz, cutOffPercent)
                } else {
                    "— (Full Bandwidth)"
                })

        b.valueResamplerQuality.text = createSpannedString(
                getString(R.string.quality),
                snapshot.resamplerQuality)

        // DSP
        b.valueDspFormat.text = createSpannedString(
                getString(R.string.pcm_format),
                snapshot.dspFormat.ifBlank { "—" })

        b.valueDspSampleRate.text = createSpannedString(
                getString(R.string.sample_rate),
                if (snapshot.dspSampleRate > 0) getString(R.string.format_hz, snapshot.dspSampleRate) else "—")

        b.valueEqPreset.text = createSpannedString(
                getString(R.string.eq_preset),
                snapshot.activeEqName ?: getString(R.string.disabled))

        b.valueStereoExpand.text = createSpannedString(
                getString(R.string.stereo_expand),
                getString(R.string.format_percent, snapshot.stereoExpandPercent))

        b.valueRgTrackGain.text = createSpannedString(
                getString(R.string.rg_track_gain),
                snapshot.replayGainTrackGain?.let {
                    if (it.contains("dB", ignoreCase = true)) it else "$it dB"
                } ?: "—")

        b.valueRgTrackPeak.text = createSpannedString(
                getString(R.string.rg_track_peak),
                snapshot.replayGainTrackPeak ?: "—")

        b.valueRgAlbumGain.text = createSpannedString(
                getString(R.string.rg_album_gain),
                snapshot.replayGainAlbumGain?.let {
                    if (it.contains("dB", ignoreCase = true)) it else "$it dB"
                } ?: "—")

        b.valueRgAlbumPeak.text = createSpannedString(
                getString(R.string.rg_album_peak),
                snapshot.replayGainAlbumPeak ?: "—")

        b.valueAppliedRg.text = createSpannedString(
                getString(R.string.applied_rg),
                if (snapshot.appliedReplayGainDb != 0f) getString(R.string.format_db, snapshot.appliedReplayGainDb) else "—")

        b.valueBuffers.text = createSpannedString(
                getString(R.string.buffers),
                snapshot.buffers.ifBlank { "—" })

        b.valueLatency.text = createSpannedString(
                getString(R.string.latency),
                getString(R.string.format_approx_ms, snapshot.latencyMs))

        b.valueVizLatency.text = createSpannedString(
                getString(R.string.visualizer_latency),
                getString(R.string.format_approx_ms, snapshot.visualizerLatencyMs))

        b.valueAudioOutputMode.text = createSpannedString(
                getString(R.string.audio_output_mode),
                snapshot.audioOutputMode.ifBlank { "—" })

        // Output Device — bit depths are merged into one value using a format string
        b.valueDeviceName.text = createSpannedString(
                getString(R.string.device_name),
                snapshot.deviceName.ifBlank { "—" })

        b.valueDeviceBitDepth.text = createSpannedString(
                getString(R.string.bit_depth),
                getString(R.string.format_bit_depth_io, snapshot.deviceBitDepthIn, snapshot.deviceBitDepthOut))

        b.valueDeviceSampleRate.text = createSpannedString(
                getString(R.string.sample_rate),
                if (snapshot.deviceSampleRate > 0) getString(R.string.format_hz, snapshot.deviceSampleRate) else "—")

        // Output connection — Bluetooth codec when readable. On Android 12+ reading it needs
        // BLUETOOTH_CONNECT, so offer a tap-to-grant hint while it is missing.
        val needsBluetoothPermission = snapshot.outputConnection.startsWith("Bluetooth")
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && requireContext().checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        val connection = snapshot.outputConnection.ifBlank { "—" }
        b.valueOutputConnection.text = createSpannedString(
                getString(R.string.output_connection),
                if (needsBluetoothPermission) {
                    "$connection (${getString(R.string.bluetooth_codec_permission_hint)})"
                } else {
                    connection
                })
        if (needsBluetoothPermission) {
            b.valueOutputConnection.setOnClickListener {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                }
            }
        } else {
            b.valueOutputConnection.setOnClickListener(null)
        }

        // Whole chain on one line, and a rule-of-thumb fidelity score with its deductions.
        b.valueChainSummary.visibility = if (snapshot.chainSummary.isBlank()) View.GONE else View.VISIBLE
        b.valueChainSummary.text = createSpannedString(getString(R.string.processing_chain), snapshot.chainSummary)

        b.valueFidelityScore.visibility = if (snapshot.fidelityScore < 0) View.GONE else View.VISIBLE
        b.valueFidelityScore.text = createSpannedString(
                getString(R.string.fidelity_score),
                buildString {
                    append("${snapshot.fidelityScore}/100 · ${snapshot.fidelityGrade}")
                    if (snapshot.fidelityReasons.isNotBlank()) append("\n").append(snapshot.fidelityReasons)
                })

        // Output policy: which rate the output was opened at and why, and bit-perfect state.
        b.valueOutputRateDecision.text = createSpannedString(
                getString(R.string.output_rate_decision),
                snapshot.outputRateDecision.ifBlank { "—" })

        b.valueBitPerfect.visibility = if (snapshot.bitPerfectStatus.isBlank()) View.GONE else View.VISIBLE
        b.valueBitPerfect.text = createSpannedString(
                getString(R.string.bit_perfect),
                snapshot.bitPerfectStatus)

        bindAudioInfoRows(snapshot)
        renderStages(snapshot)
        bindDetectionLog()

        // Measured levels from the native DSP since the last refresh (peak, headroom, clipping).
        b.valueSignalLevels.text = createSpannedString(
                getString(R.string.signal_levels),
                snapshot.signalMeters.ifBlank { "—" })
    }

    /**
     * The Poweramp-style rows: EQ, tone, preamp, volume control, crossfade, flags, rate chain,
     * DSP score. Rows that name a setting are underlined links that open that setting.
     */
    private fun bindAudioInfoRows(s: AudioPipelineSnapshot) {
        val b = binding

        b.audioSettings.setOnClickListener {
            if (parentFragment is AudioEngine) dismiss() else openFromInfo(AudioEngine.newInstance(), AudioEngine.TAG)
        }
        b.audioCopy.setOnClickListener { copyAll(s) }

        plainRow(b.valueLibrary, R.string.ai_library, s.libraryLabel)
        linkRow(b.valueGapless, R.string.ai_gapless,
                getString(if (s.gapless) R.string.ai_gapless_on else R.string.ai_gapless_off)) {
            openSection(AudioSubPanel.SECTION_FADE)
        }

        b.valueDecoderName.setOnClickListener { openSection(AudioSubPanel.SECTION_DECODER) }
        linkRow(b.valueResamplerType, getString(R.string.resampler_type), valueOf(b.valueResamplerType)) {
            openSection(AudioSubPanel.SECTION_RESAMPLER)
        }

        // Equalizer block: mode, bands, on/off (or preset), effects. All open the equalizer.
        linkRow(b.valueEqMode, R.string.ai_eq_mode, s.eqMode) { openEqualizer() }
        linkRow(b.valueEqBands, R.string.ai_eq_bands, s.eqBandsLabel) { openEqualizer() }
        linkRow(b.valueEqPreset, getString(R.string.eq_preset), s.eqStateLabel) { openEqualizer() }
        linkRow(b.valueEffects, R.string.ai_effects, s.effectsLabel) { openEqualizer() }
        b.valueStereoExpand.visibility = if (s.effectsLabel.isBlank()) View.VISIBLE else View.GONE
        linkRow(b.valueTone, R.string.ai_tone, s.toneLabel) { openSection(AudioSubPanel.SECTION_TONE) }
        linkRow(b.valuePreamp, R.string.ai_preamp, s.preampLabel) { openEqualizer() }
        linkRow(b.valueRgPreamp, R.string.ai_rg_preamp, s.rgPreampLabel) { openSection(AudioSubPanel.SECTION_RG) }
        linkRow(b.valueVolumeControl, R.string.ai_volume_control, s.volumeControlLabel) {
            openSection(AudioSubPanel.SECTION_DVC)
        }
        linkRow(b.valueCrossfade, R.string.ai_crossfade, s.crossfadeLabel) { openSection(AudioSubPanel.SECTION_FADE) }

        // Buffers say whether they were measured by the output or are only an estimate.
        val how = getString(if (s.buffersMeasured) R.string.ai_measured else R.string.ai_estimate)
        linkRow(b.valueBuffers, getString(R.string.buffers), "${s.buffers} ($how)") {
            openSection(AudioSubPanel.SECTION_OUTPUT)
        }
        plainRow(b.valueOutputLatency, R.string.ai_output_latency,
                if (s.outputLatencyMs > 0) getString(R.string.ai_format_ms, s.outputLatencyMs) else "")
        linkRow(b.valueVizLatency, R.string.ai_viz_delay, getString(R.string.ai_format_ms, s.vizDelayMs)) {
            openSection(AudioSubPanel.SECTION_VISUALIZER)
        }

        // Output and device.
        linkRow(b.valueAudioOutputMode, getString(R.string.audio_output_mode), valueOf(b.valueAudioOutputMode)) {
            openSection(AudioSubPanel.SECTION_OUTPUT)
        }
        plainRow(b.valueOutputFlags, R.string.ai_output_flags, s.outputFlags)
        plainRow(b.valuePreset, R.string.ai_preset, s.presetLabel)
        linkRow(b.valueDeviceName, getString(R.string.device_name), valueOf(b.valueDeviceName)) {
            openSection(AudioSubPanel.SECTION_OUTPUT)
        }
        plainRow(b.valueRateChain, R.string.ai_rate_chain, s.rateChain)
        plainRow(b.valueDspScore, R.string.ai_dsp_score,
                if (s.dspScore >= 0) getString(R.string.ai_dsp_score_value, s.dspScore) else "")
    }

    /** The value part of a row already bound as "label: value". */
    private fun valueOf(view: TextView): String = view.text.toString().substringAfter(": ", "")

    /** "label: value", hidden when [value] is blank. */
    private fun plainRow(view: TextView, @StringRes label: Int, value: String) {
        view.visibility = if (value.isBlank()) View.GONE else View.VISIBLE
        view.text = createSpannedString(getString(label), value)
    }

    private fun linkRow(view: TextView, @StringRes label: Int, value: String, onTap: () -> Unit) =
        linkRow(view, getString(label), value, onTap)

    /**
     * "label: value" with the value underlined in the accent colour, a ripple and a taller
     * touch area; tapping closes Audio Info and runs [onTap]. Hidden when [value] is blank.
     */
    private fun linkRow(view: TextView, label: String, value: String, onTap: () -> Unit) {
        view.visibility = if (value.isBlank()) View.GONE else View.VISIBLE
        val text = SpannableString(createSpannedString(label, value))
        val start = label.length + 2
        if (start < text.length) {
            text.setSpan(ForegroundColorSpan(ThemeManager.accent.primaryAccentColor), start, text.length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.setSpan(UnderlineSpan(), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        view.text = text
        view.minHeight = (LINK_MIN_HEIGHT_DP * resources.displayMetrics.density).toInt()
        view.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        if (view.background == null) {
            val tv = TypedValue()
            requireContext().theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            view.setBackgroundResource(tv.resourceId)
        }
        view.setOnClickListener { onTap() }
    }

    private fun openSection(section: String) =
        openFromInfo(AudioSubPanel.newInstance(section), AudioSubPanel.tagFor(section))

    private fun openEqualizer() {
        if (parentFragment is Equalizer) dismiss() else openFromInfo(Equalizer.newInstance(), Equalizer.TAG)
    }

    /** Closes Audio Info and opens [fragment] on the screen it was opened from. */
    private fun openFromInfo(fragment: ScopedFragment, tag: String) {
        val host = parentFragment as? ScopedFragment
        dismiss()
        host?.openFragment(fragment, tag)
    }

    /** Whether the full technical list under the stages is shown. Kept across refreshes. */
    private var detailsShown = false

    /** The stages last drawn, so a refresh with nothing new doesn't rebuild the views. */
    private var drawnStages: List<Stage>? = null

    /**
     * Live L/R output level, about 20 times a second while the dialog is on screen. Reads the
     * peaks the DSP publishes (LiveLevels); paused or bypassed playback reads as silence.
     */
    private fun startLiveMeter() {
        val meter = LevelMeterView(requireContext()).apply {
            barColor = ThemeManager.accent.primaryAccentColor
            textColor = ThemeManager.theme.textViewTheme.secondaryTextColor
            contentDescription = getString(R.string.ai_live_level)
        }
        binding.liveMeterContainer.addView(meter)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val left = MeterBallistics()
                val right = MeterBallistics()
                var last = SystemClock.uptimeMillis()
                while (isActive) {
                    delay(50)
                    val now = SystemClock.uptimeMillis()
                    val dt = (now - last).toFloat()
                    last = now
                    meter.setLevels(left.update(LiveLevels.toDb(LiveLevels.left()), dt),
                            right.update(LiveLevels.toDb(LiveLevels.right()), dt))
                }
            }
        }
    }

    /**
     * Draws the Poweramp-style stages (icon + arrow on the left, title and lines on the right),
     * the big Fidelity and DSP numbers, and the toggle for the full technical list.
     */
    private fun renderStages(s: AudioPipelineSnapshot) {
        val b = binding
        b.scoreFidelity.text = if (s.fidelityScore >= 0) s.fidelityScore.toString() else "—"
        b.scoreDsp.text = if (s.dspScore >= 0) s.dspScore.toString() else "—"
        bindDetailsToggle()

        val stages = AudioInfoStages.build(s)
        if (stages == drawnStages) return
        drawnStages = stages
        val box = b.stagesContainer
        box.removeAllViews()
        stages.forEachIndexed { i, stage -> box.addView(stageView(stage, last = i == stages.lastIndex)) }
    }

    private fun bindDetailsToggle() {
        val b = binding
        val root = b.scrollView.getChildAt(0) as ViewGroup
        val from = root.indexOfChild(b.detailsToggle) + 1
        for (i in from until root.childCount) {
            root.getChildAt(i).visibility = if (detailsShown) View.VISIBLE else View.GONE
        }
        b.detailsToggle.text = getString(if (detailsShown) R.string.ai_hide_details else R.string.ai_show_details)
        b.detailsToggle.setOnClickListener {
            detailsShown = !detailsShown
            bindDetailsToggle()
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun stageView(stage: Stage, last: Boolean): View {
        val ctx = requireContext()
        val accent = ThemeManager.accent.primaryAccentColor
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(6), 0, 0)
        }
        val left = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }
        left.addView(ImageView(ctx).apply {
            setImageResource(iconFor(stage.icon))
            imageTintList = ColorStateList.valueOf(accent)
            contentDescription = stage.title
        }, LinearLayout.LayoutParams(dp(22), dp(22)).apply { topMargin = dp(2) })
        if (!last) {
            left.addView(StageArrowView(ctx).apply { color = ThemeManager.theme.textViewTheme.secondaryTextColor },
                    LinearLayout.LayoutParams(dp(12), 0, 1f))
        }
        row.addView(left, LinearLayout.LayoutParams(dp(32), LinearLayout.LayoutParams.MATCH_PARENT))

        val right = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        right.addView(textLine(stage.title, stage.titleTarget, size = 17f, bold = true,
                mode = TypeFaceTextView.HEADER))
        stage.groups.forEach { g ->
            g.heading?.let {
                right.addView(textLine(it, Target.NONE, size = 12f, bold = true, mode = TypeFaceTextView.TERTIARY)
                    .apply { setPadding(0, dp(6), 0, 0) })
            }
            g.lines.forEach { right.addView(textLine(it.text, it.target, size = 14f, bold = false,
                    mode = TypeFaceTextView.SECONDARY)) }
        }
        right.setPadding(0, 0, 0, dp(10))
        row.addView(right, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            .apply { marginStart = dp(12) })
        return row
    }

    /** One line of text; a line with a [target] is underlined in the accent colour and opens it. */
    private fun textLine(text: String, target: Target, size: Float, bold: Boolean, mode: Int): TextView {
        return TypeFaceTextView(requireContext()).apply {
            fontStyle = if (bold) TypeFaceTextView.BOLD else TypeFaceTextView.REGULAR
            textSize = size
            if (target == Target.NONE) {
                setTextColorMode(mode)
                this.text = text
            } else {
                setTextColorMode(TypeFaceTextView.ACCENT)
                this.text = SpannableString(text).apply {
                    setSpan(UnderlineSpan(), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                minHeight = dp(LINK_MIN_HEIGHT_DP)
                gravity = Gravity.CENTER_VERTICAL or Gravity.START
                val tv = TypedValue()
                requireContext().theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                setBackgroundResource(tv.resourceId)
                setOnClickListener { open(target) }
            }
        }
    }

    private fun open(target: Target) = when (target) {
        Target.NONE -> Unit
        Target.EQUALIZER -> openEqualizer()
        Target.FADE -> openSection(AudioSubPanel.SECTION_FADE)
        Target.RG -> openSection(AudioSubPanel.SECTION_RG)
        Target.TONE -> openSection(AudioSubPanel.SECTION_TONE)
        Target.RESAMPLER -> openSection(AudioSubPanel.SECTION_RESAMPLER)
        Target.DVC -> openSection(AudioSubPanel.SECTION_DVC)
        Target.OUTPUT -> openSection(AudioSubPanel.SECTION_OUTPUT)
        Target.DECODER -> openSection(AudioSubPanel.SECTION_DECODER)
        Target.VISUALIZER -> openSection(AudioSubPanel.SECTION_VISUALIZER)
        Target.APPLY_BEST -> applyBestSound()
    }

    /** "Tap here to apply best sound" in the Best sound step. */
    private fun applyBestSound() {
        com.madmax.player.utils.audio.BestSound.apply(requireContext())
        Toast.makeText(requireContext(), R.string.best_sound_done, Toast.LENGTH_SHORT).show()
        AudioPipelineManager.snapshotFlow.value?.let { s ->
            bindSnapshot(s.copy(bestSound = com.madmax.player.core.audioinfo.BestSoundCheck.State(
                    decoder = com.madmax.player.preferences.AudioPreferences.getAudioDecoder(),
                    resamplerType = com.madmax.player.preferences.AudioPreferences.getResamplerType(),
                    resamplerQuality = com.madmax.player.preferences.AudioPreferences.getResamplerQuality(),
                    dither = com.madmax.player.preferences.AudioPreferences.isDitherEnabled(),
                    limiter = com.madmax.player.preferences.AudioPreferences.isOutputLimiterEnabled())))
        }
    }

    /** Puts every stage, plus the two scores, on the clipboard as plain text. */
    private fun copyAll(s: AudioPipelineSnapshot) {
        val text = buildString {
            append(AudioInfoStages.toText(AudioInfoStages.build(s)))
            append('\n').append(getString(R.string.ai_fidelity)).append(": ")
                .append(if (s.fidelityScore >= 0) "${s.fidelityScore}/100" else AudioInfoLabels.NOT_REPORTED)
            append('\n').append(getString(R.string.ai_dsp)).append(": ")
                .append(if (s.dspScore >= 0) "${s.dspScore}/100" else AudioInfoLabels.NOT_REPORTED)
            append('\n')
        }
        val clipboard = requireContext().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.ai_title), text))
        // Android 13+ shows its own "Copied" bubble.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(requireContext(), R.string.ai_copied, Toast.LENGTH_SHORT).show()
        }
    }

    @DrawableRes
    private fun iconFor(icon: StageIcon): Int = when (icon) {
        StageIcon.FILE -> R.drawable.ic_file_info
        StageIcon.LIBRARY -> R.drawable.ic_library
        StageIcon.TRACK -> R.drawable.ic_audio_file
        StageIcon.DECODER -> R.drawable.ic_memory
        StageIcon.FFMPEG -> R.drawable.ic_decoder_ffmpeg
        StageIcon.BEST -> R.drawable.ic_star_16dp
        StageIcon.RESAMPLER -> R.drawable.ic_swap
        StageIcon.DSP -> R.drawable.ic_graphic_eq
        StageIcon.VOLUME -> R.drawable.ic_volume_up
        StageIcon.OUTPUT -> R.drawable.ic_waves
        StageIcon.SPEAKER -> R.drawable.ic_speaker
        StageIcon.WIRED -> R.drawable.ic_headset
        StageIcon.BLUETOOTH -> R.drawable.ic_bluetooth_16dp
        StageIcon.USB -> R.drawable.ic_usb
    }

    /** Whether the Output Detection Log row is expanded. Kept across snapshot refreshes. */
    private var detectionLogExpanded = false

    /**
     * Collapsed: a "tap to view" row. Expanded: the full [AudioCapabilityProbe.detectionLog],
     * re-read on every refresh so connecting or removing a device shows up live.
     */
    private fun bindDetectionLog() {
        val row = binding.valueDetectionLog
        val value = if (detectionLogExpanded) {
            "\n" + AudioCapabilityProbe.detectionLog(requireContext()).trimEnd()
        } else {
            getString(R.string.tap_to_view)
        }
        row.text = createSpannedString(getString(R.string.output_detection_log), value)
        row.setOnClickListener {
            detectionLogExpanded = !detectionLogExpanded
            bindDetectionLog()
        }
    }

    /**
     * Builds a two-tone [Spanned] string in the form `"label: value"`.
     *
     * The label (including the `": "` separator) is colored with the theme's primary
     * text color so it reads as a subtle heading. The value is colored with the
     * secondary text color to visually distinguish it from the label.
     *
     * Colors are read from [ThemeManager.theme] at call time so they always reflect
     * the currently active theme without requiring any caching.
     *
     * @param label The descriptor shown before the colon (e.g., `"Sample Rate"`).
     * @param value The dynamic value shown after the colon (e.g., `"44100 Hz"`).
     * @return A fully-spanned [Spanned] ready to assign to any [android.widget.TextView].
     */
    private fun createSpannedString(label: String, value: String): Spanned {
        val separator = ": "
        val full = "$label$separator$value"
        val spannable = SpannableString(full)
        val valueStart = label.length + separator.length

        val primaryColor = ThemeManager.theme.textViewTheme.primaryTextColor
        val secondaryColor = ThemeManager.theme.textViewTheme.secondaryTextColor

        spannable.setSpan(
                ForegroundColorSpan(primaryColor),
                0, valueStart,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

        spannable.setSpan(
                ForegroundColorSpan(secondaryColor),
                valueStart, full.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)

        return spannable
    }
}
