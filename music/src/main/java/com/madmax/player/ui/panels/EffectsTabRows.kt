package com.madmax.player.ui.panels

import android.view.View
import com.madmax.player.R
import com.madmax.player.core.dsp.MusicalBalance
import com.madmax.player.decorations.seekbars.MadMaxSeekbar
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.models.SeekbarState
import com.madmax.player.preferences.EffectsPreferences
import com.madmax.player.preferences.EqualizerPreferences
import java.util.Locale
import java.util.function.Supplier
import kotlin.math.roundToInt

/**
 * Rows of the Effects tab on the Equalizer page: MadMax's five sound effects, each an on/off
 * switch and an amount. MadMax's own DSP runs them (Clarity, Reverb, Spatial Audio, Volume
 * Leveler, Bass Enhance); the player follows every change at once.
 */
object EffectsTabRows {

    /** [refresh] redraws all rows after a change that touches several of them. */
    fun build(refresh: () -> Unit): List<Preference> = listOf(
            Preference(type = PreferenceType.SUB_HEADER, title = R.string.mb_header),
            balanceRow(R.string.mb_beat, R.string.mb_beat_summary, R.drawable.ic_waves,
                    EffectsPreferences::getMusicalBeatDb, EffectsPreferences::setMusicalBeatDb),
            balanceRow(R.string.mb_bass, R.string.mb_bass_summary, R.drawable.ic_speaker,
                    EffectsPreferences::getMusicalBassDb, EffectsPreferences::setMusicalBassDb),
            balanceRow(R.string.mb_harmony, R.string.mb_harmony_summary, R.drawable.ic_graphic_eq,
                    EffectsPreferences::getMusicalHarmonyDb, EffectsPreferences::setMusicalHarmonyDb),
            balanceRow(R.string.mb_melody, R.string.mb_melody_summary, R.drawable.ic_headset,
                    EffectsPreferences::getMusicalMelodyDb, EffectsPreferences::setMusicalMelodyDb),
            actionRow(R.string.mb_reset, R.string.mb_reset_summary, R.drawable.ic_reset_16dp) {
                EffectsPreferences.resetMusicalBalance()
                refresh()
            },
            Preference(type = PreferenceType.SUB_HEADER, title = R.string.fx_effects_header),
            switchRow(R.string.clarity, R.string.clarity_summary, R.drawable.ic_graphic_eq,
                    EffectsPreferences::isClarityEnabled, EffectsPreferences::setClarityEnabled),
            amountRow(R.drawable.ic_graphic_eq, EffectsPreferences::getClarityAmount, EffectsPreferences::setClarityAmount),
            switchRow(R.string.reverb, R.string.fx_reverb_summary, R.drawable.ic_waves,
                    EffectsPreferences::isReverbOn, EffectsPreferences::setReverbOn),
            amountRow(R.drawable.ic_waves, { (EqualizerPreferences.getReverbMix() * 100f).roundToInt() },
                    { EqualizerPreferences.setReverbMix(it / 100f) }),
            switchRow(R.string.spatial_audio, R.string.spatial_audio_summary, R.drawable.ic_headset,
                    EffectsPreferences::isSpatialEnabled, EffectsPreferences::setSpatialEnabled),
            amountRow(R.drawable.ic_headset, EffectsPreferences::getSpatialAmount, EffectsPreferences::setSpatialAmount),
            switchRow(R.string.volume_leveler, R.string.volume_leveler_summary, R.drawable.ic_equalizer,
                    EffectsPreferences::isLevelerEnabled, EffectsPreferences::setLevelerEnabled),
            amountRow(R.drawable.ic_equalizer, EffectsPreferences::getLevelerAmount, EffectsPreferences::setLevelerAmount),
            switchRow(R.string.bass_enhance, R.string.bass_enhance_summary, R.drawable.ic_speaker,
                    EffectsPreferences::isBassEnhanceEnabled, EffectsPreferences::setBassEnhanceEnabled),
            amountRow(R.drawable.ic_speaker, EffectsPreferences::getBassEnhanceAmount, EffectsPreferences::setBassEnhanceAmount),
            switchRow(R.string.loudness_compensation, R.string.loudness_compensation_summary, R.drawable.ic_volume_up,
                    EffectsPreferences::isLoudnessEnabled, EffectsPreferences::setLoudnessEnabled),
            amountRow(R.drawable.ic_volume_up, EffectsPreferences::getLoudnessLevel, EffectsPreferences::setLoudnessLevel,
                    titleRes = R.string.loudness_listening_level),
            actionRow(R.string.fx_all_off, R.string.fx_all_off_summary, R.drawable.ic_reset_16dp) {
                EffectsPreferences.allOff()
                refresh()
            }
    )

    private fun switchRow(title: Int, summary: Int, icon: Int, get: () -> Boolean, set: (Boolean) -> Unit) = Preference(
            title = title,
            summary = summary,
            icon = icon,
            type = PreferenceType.SWITCH,
            valueProvider = Supplier { get() },
            onPreferenceAction = { view: View, _ -> set((view as MadMaxSwitch).isChecked) }
    )

    private fun amountRow(icon: Int, get: () -> Int, set: (Int) -> Unit, titleRes: Int = R.string.fx_amount) = Preference(
            title = titleRes,
            summary = "",
            icon = icon,
            type = PreferenceType.SLIDER,
            valueProvider = Supplier {
                SeekbarState(
                        position = get().toFloat(),
                        max = 100f,
                        min = 0f,
                        default = 50f,
                        rightLabel = true,
                        rightLabelProvider = { progress, _, _ -> String.format(Locale.getDefault(), "%d %%", progress.roundToInt()) }
                )
            },
            onPreferenceAction = { view: View, _ -> set((view as MadMaxSeekbar).getProgress().roundToInt()) }
    )

    private fun balanceRow(title: Int, summary: Int, icon: Int, get: () -> Int, set: (Int) -> Unit) = Preference(
            title = title,
            summary = summary,
            icon = icon,
            type = PreferenceType.SLIDER,
            valueProvider = Supplier {
                SeekbarState(
                        position = get().toFloat(),
                        max = MusicalBalance.MAX_DB.toFloat(),
                        min = MusicalBalance.MIN_DB.toFloat(),
                        default = MusicalBalance.DEFAULT_DB.toFloat(),
                        rightLabel = true,
                        rightLabelProvider = { progress, _, _ -> MusicalBalance.formatDb(progress.roundToInt()) }
                )
            },
            onPreferenceAction = { view: View, _ -> set((view as MadMaxSeekbar).getProgress().roundToInt()) }
    )

    private fun actionRow(title: Int, summary: Int, icon: Int, action: () -> Unit) = Preference(
            title = title,
            summary = summary,
            icon = icon,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { _: View, _ -> action() }
    )
}
