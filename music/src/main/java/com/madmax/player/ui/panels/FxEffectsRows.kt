package com.madmax.player.ui.panels

import android.view.View
import com.madmax.player.R
import com.madmax.player.decorations.seekbars.MadMaxSeekbar
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.models.SeekbarState
import com.madmax.player.preferences.EffectsPreferences
import com.madmax.player.preferences.EqualizerPreferences
import com.madmax.player.preferences.FxSoundPreferences
import java.util.Locale
import java.util.function.Supplier
import kotlin.math.roundToInt

/**
 * Rows of the Effects tab on the Equalizer page: the five FxSound-style effects, each an on/off
 * switch and an amount, in FxSound's order. MadMax's own DSP runs them (Clarity, Reverb, Spatial,
 * Volume Leveler, Bass Enhance); the player follows every change at once.
 */
object FxEffectsRows {

    /** [refresh] redraws all rows after a change that touches several of them. */
    fun build(refresh: () -> Unit): List<Preference> = listOf(
            // Master switch: off silences every effect at once; their settings stay for "on".
            switchRow(R.string.fx_master, R.string.fx_master_summary, R.drawable.ic_star_16dp,
                    EffectsPreferences::isFxOn, EffectsPreferences::setFxOn),
            Preference(type = PreferenceType.SUB_HEADER, title = R.string.fx_effects_header),
            switchRow(R.string.fx_fidelity, R.string.fx_fidelity_summary, R.drawable.ic_graphic_eq,
                    EffectsPreferences::isClarityEnabled, EffectsPreferences::setClarityEnabled),
            amountRow(R.drawable.ic_graphic_eq, EffectsPreferences::getClarityAmount, EffectsPreferences::setClarityAmount),
            switchRow(R.string.fx_ambience, R.string.fx_ambience_summary, R.drawable.ic_waves,
                    FxSoundPreferences::isAmbienceOn, FxSoundPreferences::setAmbienceOn),
            amountRow(R.drawable.ic_waves, { (EqualizerPreferences.getReverbMix() * 100f).roundToInt() },
                    { EqualizerPreferences.setReverbMix(it / 100f) }),
            switchRow(R.string.fx_surround, R.string.fx_surround_summary, R.drawable.ic_headset,
                    EffectsPreferences::isSpatialEnabled, EffectsPreferences::setSpatialEnabled),
            amountRow(R.drawable.ic_headset, EffectsPreferences::getSpatialAmount, EffectsPreferences::setSpatialAmount),
            switchRow(R.string.fx_dynamic_boost, R.string.fx_dynamic_boost_summary, R.drawable.ic_equalizer,
                    EffectsPreferences::isLevelerEnabled, EffectsPreferences::setLevelerEnabled),
            amountRow(R.drawable.ic_equalizer, EffectsPreferences::getLevelerAmount, EffectsPreferences::setLevelerAmount),
            switchRow(R.string.fx_bass_boost, R.string.fx_bass_boost_summary, R.drawable.ic_speaker,
                    EffectsPreferences::isBassEnhanceEnabled, EffectsPreferences::setBassEnhanceEnabled),
            amountRow(R.drawable.ic_speaker, EffectsPreferences::getBassEnhanceAmount, EffectsPreferences::setBassEnhanceAmount),
            Preference(type = PreferenceType.SUB_HEADER, title = R.string.presets),
            actionRow(R.string.fx_use_my_pc, R.string.fx_use_my_pc_summary, R.drawable.ic_star_16dp) {
                FxSoundPreferences.applySound(FxSoundPreferences.myPcGeneral())
                refresh()
            },
            actionRow(R.string.fx_use_60rs, R.string.fx_use_60rs_summary, R.drawable.ic_star_16dp) {
                FxSoundPreferences.applyEffects(FxSoundPreferences.sixtyRs())
                refresh()
            },
            actionRow(R.string.fx_all_off, R.string.fx_all_off_summary, R.drawable.ic_reset_16dp) {
                FxSoundPreferences.allOff()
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

    private fun amountRow(icon: Int, get: () -> Int, set: (Int) -> Unit) = Preference(
            title = R.string.fx_amount,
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

    private fun actionRow(title: Int, summary: Int, icon: Int, action: () -> Unit) = Preference(
            title = title,
            summary = summary,
            icon = icon,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { _: View, _ -> action() }
    )
}
