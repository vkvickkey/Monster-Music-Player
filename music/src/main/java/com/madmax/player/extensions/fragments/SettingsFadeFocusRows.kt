package com.madmax.player.extensions.fragments

import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.madmax.player.R
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.core.audioinfo.DvcStatusLines
import com.madmax.player.core.playback.BufferPolicy
import com.madmax.player.core.playback.MediaButtonLog
import java.text.DateFormat
import java.util.Date
import com.madmax.player.engine.usb.UsbDacManager
import com.madmax.player.engine.utils.BluetoothCodecReader
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.EqualizerPreferences
import com.madmax.player.preferences.PlaybackPreferences
import com.madmax.player.preferences.ScrobblePreferences
import com.madmax.player.preferences.VisualizerPreferences
import com.madmax.player.repository.database.instances.EqualizerDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.function.Supplier

/*
 * Settings rows for fades, audio focus and device volume control (DVC). The engine already
 * honoured all of these keys, but no screen could change them; only a settings import could.
 */

private fun switchRow(title: Int, summary: Int, get: () -> Boolean, set: (Boolean) -> Unit) = Preference(
        title = title,
        summary = summary,
        icon = -1,
        type = PreferenceType.SWITCH,
        onPreferenceAction = { view, _ -> set((view as MadMaxSwitch).isChecked) },
        valueProvider = Supplier { get() }
)

private val FADE_CHOICES = intArrayOf(0, 100, 250, 500, 750, 1000, 1500, 2000)

private fun BasePreferenceFragment.msLabel(ms: Int): String =
    if (ms == 0) getString(R.string.off) else getString(R.string.fade_ms_value, ms)

private fun BasePreferenceFragment.curveLabel(curve: Int): String = getString(when (curve) {
    PlaybackPreferences.CURVE_LINEAR -> R.string.fade_curve_linear
    PlaybackPreferences.CURVE_S_CURVE -> R.string.fade_curve_s
    else -> R.string.fade_curve_equal_power
})

private val CURVES = intArrayOf(PlaybackPreferences.CURVE_LINEAR, PlaybackPreferences.CURVE_EQUAL_POWER, PlaybackPreferences.CURVE_S_CURVE)

/** Fade in/out/seek lengths and the fade and crossfade curves. */
internal fun BasePreferenceFragment.fadeRows(): List<Preference> = listOf(
        Preference(type = PreferenceType.SUB_HEADER, title = R.string.fades),
        choicePopup(R.string.fade_in, R.string.fade_in_summary, FADE_CHOICES, { msLabel(it) },
                PlaybackPreferences::getFadeInDuration, PlaybackPreferences::setFadeInDuration),
        choicePopup(R.string.fade_out, R.string.fade_out_summary, FADE_CHOICES, { msLabel(it) },
                PlaybackPreferences::getFadeOutDuration, PlaybackPreferences::setFadeOutDuration),
        choicePopup(R.string.seek_fade, R.string.seek_fade_summary, FADE_CHOICES, { msLabel(it) },
                PlaybackPreferences::getSeekFadeDuration, PlaybackPreferences::setSeekFadeDuration),
        choicePopup(R.string.fade_curve, R.string.fade_curve_summary, CURVES, { curveLabel(it) },
                PlaybackPreferences::getFadeCurve, PlaybackPreferences::setFadeCurve),
        choicePopup(R.string.crossfade_curve, R.string.crossfade_curve_summary, CURVES, { curveLabel(it) },
                PlaybackPreferences::getCrossfadeCurve, PlaybackPreferences::setCrossfadeCurve)
)

/** How MadMax reacts when other apps take audio focus. */
internal fun BasePreferenceFragment.audioFocusRows(): List<Preference> = listOf(
        Preference(type = PreferenceType.SUB_HEADER, title = R.string.audio_focus),
        switchRow(R.string.ignore_audio_focus, R.string.ignore_audio_focus_summary,
                PlaybackPreferences::isIgnoreAudioFocusEnabled, PlaybackPreferences::setIgnoreAudioFocus),
        switchRow(R.string.pause_on_duck, R.string.pause_on_duck_summary,
                PlaybackPreferences::isPauseOnDuckEnabled, PlaybackPreferences::setPauseOnDuck),
        choicePopup(R.string.duck_level, R.string.duck_level_summary,
                (PlaybackPreferences.MIN_DUCK_LEVEL..PlaybackPreferences.MAX_DUCK_LEVEL step 10).toList().toIntArray(),
                { getString(R.string.percent_value, it) },
                PlaybackPreferences::getDuckLevel, PlaybackPreferences::setDuckLevel),
        switchRow(R.string.resume_after_call, R.string.resume_after_call_summary,
                PlaybackPreferences::isResumeAfterCallEnabled, PlaybackPreferences::setResumeAfterCall),
        switchRow(R.string.resume_after_transient_loss, R.string.resume_after_transient_loss_summary,
                PlaybackPreferences::isResumeAfterTransientLossEnabled, PlaybackPreferences::setResumeAfterTransientLoss)
)

/** Device volume control: MadMax's own volume steps instead of the system volume. */
internal fun BasePreferenceFragment.dvcRows(): List<Preference> {
    val btInfo = runCatching { BluetoothCodecReader.readCodec(requireContext()) }.getOrNull()
    val btCodecSummary = if (btInfo != null) {
        buildString {
            append(btInfo.codec)
            if (btInfo.sampleRateHz > 0) append(" ${btInfo.sampleRateHz / 1000f} kHz")
            if (btInfo.bitsPerSample > 0) append(" ${btInfo.bitsPerSample}-bit")
        }
    } else ""
    val resolvedSink = com.madmax.player.engine.output.OutputBackendSupport.resolve(AudioPreferences.getOutputSink())
    val outputLabel = when (resolvedSink) {
        AudioPreferences.SINK_AAUDIO -> "AAudio Output"
        AudioPreferences.SINK_OBOE -> "Oboe Output"
        AudioPreferences.SINK_AUDIO_TRACK -> "AudioTrack Output"
        else -> "OpenSL ES Output"
    }
    val headroomChoice = PlaybackPreferences.getNoDvcHeadroomChoiceX10()
    val isBitPerfect = AudioPreferences.isBitPerfectEnabled()
    val untouchedOutput = isBitPerfect && resolvedSink == AudioPreferences.SINK_AUDIO_TRACK && !UsbDacManager.isActive
    val statusText = DvcStatusLines.format(DvcStatusLines.Input(
            dvcEnabled = PlaybackPreferences.isDvcEnabled(),
            dvcBluetoothEnabled = PlaybackPreferences.isDvcBluetoothEnabled(),
            bluetoothConnected = btInfo != null,
            bluetoothCodecSummary = btCodecSummary,
            usbDacActive = UsbDacManager.isActive,
            outputLabel = outputLabel,
            untouchedOutput = untouchedOutput,
            noDvcHeadroomDb = if (headroomChoice > 0) -headroomChoice / 10f else 0f,
            noDvcHeadroomAuto = headroomChoice == PlaybackPreferences.NO_DVC_HEADROOM_AUTO_X10,
            noDvcHeadroomBypass = PlaybackPreferences.isNoDvcHeadroomBypass()
    ))
    return listOf(
        Preference(type = PreferenceType.SUB_HEADER, title = R.string.dvc),
        Preference(
                title = R.string.dvc_enabled,
                summary = R.string.dvc_enabled_summary,
                icon = -1,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    PlaybackPreferences.setDvcEnabled((view as MadMaxSwitch).isChecked)
                    panelRefreshPreferences()
                },
                valueProvider = Supplier { PlaybackPreferences.isDvcEnabled() }
        ),
        Preference(
                title = R.string.dvc_per_output_status,
                summary = statusText,
                icon = -1,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { _, _ -> panelRefreshPreferences() }
        ),
        Preference(
                title = R.string.dvc_bluetooth,
                summary = R.string.dvc_bluetooth_summary,
                icon = -1,
                type = PreferenceType.SWITCH,
                onPreferenceAction = { view, _ ->
                    PlaybackPreferences.setDvcBluetooth((view as MadMaxSwitch).isChecked)
                    panelRefreshPreferences()
                },
                valueProvider = Supplier { PlaybackPreferences.isDvcBluetoothEnabled() }
        ),
        switchRow(R.string.dvc_smooth_eq, R.string.dvc_smooth_eq_summary,
                PlaybackPreferences::isDvcSmoothEq, PlaybackPreferences::setDvcSmoothEq),
        switchRow(R.string.dvc_compensate_volume, R.string.dvc_compensate_volume_summary,
                PlaybackPreferences::isDvcCompensateVolume, PlaybackPreferences::setDvcCompensateVolume),
        choicePopup(R.string.dvc_max_boost, R.string.dvc_max_boost_summary,
                IntArray(PlaybackPreferences.MAX_DVC_BOOST_DB.toInt() + 1) { it },
                { if (it == 0) getString(R.string.off) else getString(R.string.db_plus_value, it) },
                { PlaybackPreferences.getDvcMaxBoostDb().toInt() },
                { PlaybackPreferences.setDvcMaxBoostDb(it.toFloat()) }),
        choicePopup(R.string.dvc_key_step, R.string.dvc_key_step_summary, PlaybackPreferences.DVC_KEY_STEP_CHOICES,
                { getString(R.string.dvc_key_step_value, it) },
                PlaybackPreferences::getDvcKeyStep, PlaybackPreferences::setDvcKeyStep),
        choicePopup(R.string.no_dvc_headroom_gain, R.string.no_dvc_headroom_gain_summary,
                PlaybackPreferences.NO_DVC_HEADROOM_CHOICES_X10,
                {
                    when (it) {
                        0 -> getString(R.string.off)
                        PlaybackPreferences.NO_DVC_HEADROOM_AUTO_X10 -> getString(R.string.no_dvc_headroom_auto)
                        else -> getString(R.string.no_dvc_headroom_value, it / 10f)
                    }
                },
                PlaybackPreferences::getNoDvcHeadroomChoiceX10,
                PlaybackPreferences::setNoDvcHeadroomChoiceX10),
        switchRow(R.string.no_headroom_gain, R.string.no_headroom_gain_summary,
                PlaybackPreferences::isNoDvcHeadroomBypass, PlaybackPreferences::setNoDvcHeadroomBypass),
        Preference(
                title = R.string.bt_disable_absvol_title,
                summary = R.string.bt_disable_absvol_summary,
                icon = -1,
                type = PreferenceType.NORMAL,
                valueProvider = Supplier {
                    val info = runCatching { BluetoothCodecReader.readCodec(requireContext()) }.getOrNull()
                    if (info != null) {
                        buildString {
                            append(info.codec)
                            if (info.sampleRateHz > 0) append(" ${info.sampleRateHz / 1000f} kHz")
                            if (info.bitsPerSample > 0) append(" ${info.bitsPerSample}-bit")
                        }
                    } else {
                        getString(R.string.bt_codec_disconnected)
                    }
                },
                onPreferenceAction = { _, _ ->
                    val intent = android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                    try {
                        startActivity(intent)
                    } catch (e: android.content.ActivityNotFoundException) {
                        Toast.makeText(requireContext(), R.string.dev_options_missing, Toast.LENGTH_SHORT).show()
                    }
                }
        ),
        Preference(
                title = R.string.pa_restore_defaults,
                summary = R.string.pa_restore_dvc_summary,
                icon = -1,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { _, _ ->
                    PlaybackPreferences.setDvcEnabled(false)
                    PlaybackPreferences.setDvcBluetooth(false)
                    PlaybackPreferences.setDvcSmoothEq(true)
                    PlaybackPreferences.setDvcCompensateVolume(false)
                    PlaybackPreferences.setDvcMaxBoostDb(0f)
                    PlaybackPreferences.setDvcKeyStep(5)
                    PlaybackPreferences.setNoDvcHeadroomAuto(false)
                    PlaybackPreferences.setNoDvcHeadroomDb(PlaybackPreferences.DEFAULT_NO_DVC_HEADROOM_DB)
                    PlaybackPreferences.setNoDvcHeadroomBypass(false)
                    panelRefreshPreferences()
                    Toast.makeText(requireContext(), R.string.pa_defaults_restored, Toast.LENGTH_SHORT).show()
                }
        )
    )
}

private val VIZ_DELAY_CHOICES = intArrayOf(-200, -100, -50, 0, 50, 100, 150, 200, 300, 400, 500)

internal fun BasePreferenceFragment.outputExtraToggles(): List<Preference> = listOf(
        visualizerDelayRow(),
        switchRow(R.string.no_headroom_gain, R.string.no_headroom_gain_summary,
                PlaybackPreferences::isNoDvcHeadroomBypass, PlaybackPreferences::setNoDvcHeadroomBypass),
        switchRow(R.string.pause_on_duck, R.string.pause_on_duck_summary,
                PlaybackPreferences::isPauseOnDuckEnabled, PlaybackPreferences::setPauseOnDuck)
)

/** Visualizer sync delay (saved per output when Per-Output Profiles is enabled). */
internal fun BasePreferenceFragment.visualizerDelayRow(): Preference = choicePopup(
        R.string.viz_delay_setting, R.string.viz_delay_setting_summary, VIZ_DELAY_CHOICES,
        { getString(R.string.viz_delay_value, it) },
        VisualizerPreferences::getLatencyOffsetMs, VisualizerPreferences::setLatencyOffsetMs)

/** Length of crossfades on manual skips, shown under the crossfade switches. */
internal fun BasePreferenceFragment.manualCrossfadeRow(): Preference = choicePopup(
        R.string.crossfade_manual_length, R.string.crossfade_manual_length_summary,
        AudioPreferences.MANUAL_CROSSFADE_CHOICES.map { it.toInt() }.toIntArray(),
        { if (it == 0) getString(R.string.crossfade_same_as_auto) else getString(R.string.fade_ms_value, it) },
        { AudioPreferences.getManualCrossfadeDuration().toInt() },
        { AudioPreferences.setManualCrossfadeDuration(it.toLong()) })

/** Silence between tracks and the decode-ahead buffer. */
internal fun BasePreferenceFragment.playbackTimingRows(): List<Preference> = listOf(
        choicePopup(R.string.track_gap, R.string.track_gap_summary, AudioPreferences.TRACK_GAP_CHOICES,
                { if (it == 0) getString(R.string.track_gap_none) else getString(R.string.fade_ms_value, it) },
                AudioPreferences::getTrackGapMs, AudioPreferences::setTrackGapMs),
        choicePopup(R.string.decode_buffer, R.string.decode_buffer_summary, BufferPolicy.CHOICES,
                { if (it == 0) getString(R.string.automatic) else getString(R.string.seconds_value, it) },
                AudioPreferences::getDecodeBufferSeconds, AudioPreferences::setDecodeBufferSeconds)
)

/** Q of the bass and treble shelves, shown under their frequency settings. */
internal fun BasePreferenceFragment.toneQRows(): List<Preference> {
    val label: (Int) -> String = {
        if (it == EqualizerPreferences.DEFAULT_SHELF_Q_X100) getString(R.string.shelf_q_default)
        else getString(R.string.shelf_q_value, it / 100f)
    }
    return listOf(
            choicePopup(R.string.bass_q, R.string.shelf_q_summary, EqualizerPreferences.SHELF_Q_CHOICES, label,
                    EqualizerPreferences::getBassQX100, EqualizerPreferences::setBassQX100),
            choicePopup(R.string.treble_q, R.string.shelf_q_summary, EqualizerPreferences.SHELF_Q_CHOICES, label,
                    EqualizerPreferences::getTrebleQX100, EqualizerPreferences::setTrebleQX100)
    )
}

/** Resume On App Start, Pause On Screen Off and Wait For Storage. */
internal fun BasePreferenceFragment.resumeRows(): List<Preference> = listOf(
        switchRow(R.string.resume_on_start, R.string.resume_on_start_summary,
                PlaybackPreferences::isResumeOnStartEnabled, PlaybackPreferences::setResumeOnStart),
        switchRow(R.string.pause_on_screen_off, R.string.pause_on_screen_off_summary,
                PlaybackPreferences::isPauseOnScreenOffEnabled, PlaybackPreferences::setPauseOnScreenOff),
        switchRow(R.string.resume_on_mount, R.string.resume_on_mount_summary,
                PlaybackPreferences::isResumeOnMountEnabled, PlaybackPreferences::setResumeOnMount),
        switchRow(R.string.pause_at_zero_volume, R.string.pause_at_zero_volume_summary,
                PlaybackPreferences::isPauseAtZeroVolumeEnabled, PlaybackPreferences::setPauseAtZeroVolume),
        switchRow(R.string.allow_system_effects, R.string.allow_system_effects_summary,
                AudioPreferences::isSystemEffectsAllowed, AudioPreferences::setSystemEffectsAllowed),
        Preference(
                title = R.string.system_equalizer,
                summary = R.string.system_equalizer_summary,
                icon = -1,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { _, _ ->
                    // Opens the device's own effects panel (MusicFX or the maker's) on MadMax's
                    // AudioTrack session, so its changes apply to MadMax.
                    if (!AudioPreferences.isSystemEffectsAllowed()) {
                        Toast.makeText(requireContext(), R.string.system_effects_turn_on_first, Toast.LENGTH_LONG).show()
                    }
                    if (!com.madmax.player.engine.effects.SystemEffectsBridge.openPanel(requireContext())) {
                        Toast.makeText(requireContext(), R.string.system_equalizer_missing, Toast.LENGTH_SHORT).show()
                    }
                }
        )
)

/** EQ labels, auto-save preset and resetting the factory presets. */
internal fun BasePreferenceFragment.equalizerExtraRows(): List<Preference> = listOf(
        switchRow(R.string.eq_show_labels, R.string.eq_show_labels_summary,
                EqualizerPreferences::isEqLabelsShown, EqualizerPreferences::setEqLabelsShown),
        switchRow(R.string.eq_auto_save_preset, R.string.eq_auto_save_preset_summary,
                EqualizerPreferences::isAutoSavePresetEnabled, EqualizerPreferences::setAutoSavePreset),
        Preference(
                title = R.string.reverb_preset,
                summary = com.madmax.player.core.dsp.ReverbPresets.match(
                        EqualizerPreferences.getReverbMix(),
                        EqualizerPreferences.getReverbDecay(),
                        EqualizerPreferences.getReverbDamp(),
                        EqualizerPreferences.getReverbSize()
                )?.name ?: getString(R.string.reverb_preset_custom),
                icon = -1,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { _, _ ->
                    val presets = com.madmax.player.core.dsp.ReverbPresets.ALL
                    val labels = presets.map { it.name }.toTypedArray()
                    val current = com.madmax.player.core.dsp.ReverbPresets.match(
                            EqualizerPreferences.getReverbMix(),
                            EqualizerPreferences.getReverbDecay(),
                            EqualizerPreferences.getReverbDamp(),
                            EqualizerPreferences.getReverbSize()
                    )
                    val checked = if (current == null) -1 else presets.indexOfFirst { it.id == current.id }
                    android.app.AlertDialog.Builder(requireContext())
                        .setTitle(R.string.reverb_preset)
                        .setSingleChoiceItems(labels, checked) { dialog, which ->
                            val chosen = presets[which]
                            EqualizerPreferences.setReverbMix(chosen.mix)
                            EqualizerPreferences.setReverbDecay(chosen.decay)
                            EqualizerPreferences.setReverbDamp(chosen.damp)
                            EqualizerPreferences.setReverbSize(chosen.size)
                            panelRefreshPreferences()
                            dialog.dismiss()
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
        ),
        Preference(
                title = R.string.eq_per_track_preset,
                summary = R.string.eq_per_track_preset_summary,
                icon = -1,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { _, _ ->
                    val song = com.madmax.player.engine.managers.MediaPlaybackManager.getCurrentSong()
                    if (song == null) {
                        Toast.makeText(requireContext(), R.string.eq_per_track_no_song, Toast.LENGTH_SHORT).show()
                    } else {
                        val appContext = requireContext().applicationContext
                        val songHash = song.hash.toString()
                        val songTitle = song.title?.takeIf { it.isNotBlank() } ?: song.name.orEmpty()
                        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                            val presets = EqualizerDatabase.getInstance(appContext).equalizerPresetDao().getAllPresets()
                            val currentId = EqualizerPreferences.getTrackEqPresetId(songHash)
                            withContext(Dispatchers.Main) {
                                val labels = Array(presets.size + 1) { i ->
                                    if (i == 0) getString(R.string.eq_per_track_none) else presets[i - 1].name
                                }
                                val checked = if (currentId <= 0L) 0 else presets.indexOfFirst { it.id == currentId } + 1
                                android.app.AlertDialog.Builder(requireContext())
                                    .setTitle(songTitle)
                                    .setSingleChoiceItems(labels, checked) { dialog, which ->
                                        if (which == 0) {
                                            EqualizerPreferences.clearTrackEqPresetId(songHash)
                                            Toast.makeText(appContext, getString(R.string.eq_per_track_cleared, songTitle), Toast.LENGTH_SHORT).show()
                                        } else {
                                            val chosen = presets[which - 1]
                                            EqualizerPreferences.setTrackEqPresetId(songHash, chosen.id)
                                            if (chosen.isPEQ()) {
                                                com.madmax.player.engine.managers.EqualizerManager.applyTransientPeq(chosen.getPeqBands(), chosen.preampDb)
                                            } else {
                                                com.madmax.player.engine.managers.EqualizerManager.applyTransientGraphic(chosen.getBandGains(), chosen.preampDb)
                                            }
                                            Toast.makeText(appContext, getString(R.string.eq_per_track_saved, chosen.name, songTitle), Toast.LENGTH_SHORT).show()
                                        }
                                        dialog.dismiss()
                                    }
                                    .setNegativeButton(android.R.string.cancel, null)
                                    .show()
                            }
                        }
                    }
                }
        ),
        Preference(
                title = R.string.eq_reset_built_in_presets,
                summary = R.string.eq_reset_built_in_presets_summary,
                icon = -1,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { _, _ ->
                    val appContext = requireContext().applicationContext
                    viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                        val dao = EqualizerDatabase.getInstance(appContext).equalizerPresetDao()
                        dao.deleteBuiltInPresets()
                        dao.insertPresets(EqualizerDatabase.builtInPresets())
                        withContext(Dispatchers.Main) {
                            Toast.makeText(appContext, R.string.eq_reset_built_in_presets_done, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
        )
)

/** Extra headset button options and the recent-press log. */
internal fun BasePreferenceFragment.headsetExtraRows(): List<Preference> = listOf(
        choicePopup(R.string.headset_bt_grace, R.string.headset_bt_grace_summary, PlaybackPreferences.HEADSET_BT_GRACE_CHOICES,
                { if (it == 0) getString(R.string.off) else getString(R.string.fade_ms_value, it) },
                PlaybackPreferences::getHeadsetBtGraceMs, PlaybackPreferences::setHeadsetBtGraceMs),
        switchRow(R.string.headset_ignore_repeats, R.string.headset_ignore_repeats_summary,
                PlaybackPreferences::isHeadsetIgnoreRepeats, PlaybackPreferences::setHeadsetIgnoreRepeats),
        switchRow(R.string.headset_vibrate, R.string.headset_vibrate_summary,
                PlaybackPreferences::isHeadsetVibrate, PlaybackPreferences::setHeadsetVibrate),
        Preference(
                title = R.string.headset_recent_presses,
                summary = R.string.headset_recent_presses_summary,
                icon = -1,
                type = PreferenceType.NORMAL,
                onPreferenceAction = { _, _ ->
                    val format = DateFormat.getTimeInstance(DateFormat.MEDIUM)
                    val text = MediaButtonLog.recent().joinToString("\n") {
                        "${format.format(Date(it.timeMs))}  ${it.key}  ${it.result}"
                    }.ifEmpty { getString(R.string.headset_recent_presses_empty) }
                    android.app.AlertDialog.Builder(requireContext())
                        .setTitle(R.string.headset_recent_presses)
                        .setMessage(text)
                        .setPositiveButton(android.R.string.ok, null)
                        .show()
                }
        )
)

/** Scrobbling broadcasts for apps such as Simple Last.fm Scrobbler or Pano Scrobbler. */
internal fun BasePreferenceFragment.scrobbleRows(): List<Preference> = listOf(
        Preference(type = PreferenceType.SUB_HEADER, title = R.string.scrobbling),
        switchRow(R.string.scrobble_broadcast, R.string.scrobble_broadcast_summary,
                ScrobblePreferences::isScrobbleBroadcastEnabled, ScrobblePreferences::setScrobbleBroadcast)
)
