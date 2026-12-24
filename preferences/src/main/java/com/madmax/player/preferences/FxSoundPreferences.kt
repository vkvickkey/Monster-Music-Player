package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.core.eq.FxSoundPreset
import com.madmax.player.core.eq.FxSoundSound
import com.madmax.player.manager.SharedPreferences

/**
 * FxSound presets in MadMax: the effect part of each imported FxSound preset (the EQ part is
 * a normal saved EQ preset), and the one-time switch to the user's "60 RS" sound as default.
 *
 * Not part of the Settings reset categories: these belong to saved presets, like the presets
 * themselves.
 */
object FxSoundPreferences {

    /** Prefix; the saved preset's id follows. Value: [FxSoundSound.encodeEffects]. */
    private const val EFFECTS_PREFIX = "fxsound_effects_"
    private const val DEFAULT_APPLIED = "fxsound_default_applied"
    private const val SIXTY_RS_SAVED = "fxsound_60rs_saved"
    private const val AMBIENCE_LAST = "fxsound_ambience_last"

    fun setEffectsFor(presetId: Long, sound: FxSoundSound) {
        SharedPreferences.getSharedPreferences().edit { putString(EFFECTS_PREFIX + presetId, sound.encodeEffects()) }
    }

    /** The FxSound effects saved with preset [presetId], or null for an ordinary EQ preset. */
    fun getEffectsFor(presetId: Long): FxSoundSound? =
        FxSoundSound.decodeEffects(SharedPreferences.getSharedPreferences().getString(EFFECTS_PREFIX + presetId, null))

    fun removeEffectsFor(presetId: Long) {
        SharedPreferences.getSharedPreferences().edit { remove(EFFECTS_PREFIX + presetId) }
    }

    /** Writes the effect part of [sound] (clarity, spatial, reverb, leveler, bass); the engine follows. */
    fun applyEffects(sound: FxSoundSound) {
        EffectsPreferences.setClarityAmount(sound.clarityAmount)
        EffectsPreferences.setClarityEnabled(sound.clarityOn)
        EffectsPreferences.setSpatialAmount(sound.spatialAmount)
        EffectsPreferences.setSpatialEnabled(sound.spatialOn)
        EqualizerPreferences.setReverbMix(sound.reverbMix)
        EffectsPreferences.setLevelerAmount(sound.levelerAmount)
        EffectsPreferences.setLevelerEnabled(sound.levelerOn)
        EffectsPreferences.setBassEnhanceAmount(sound.bassAmount)
        EffectsPreferences.setBassEnhanceEnabled(sound.bassOn)
    }

    /** Turns every effect off (Ambience to 0), leaving the EQ as it is. */
    fun allOff() {
        EffectsPreferences.setClarityEnabled(false)
        EffectsPreferences.setSpatialEnabled(false)
        setAmbienceOn(false)
        EffectsPreferences.setLevelerEnabled(false)
        EffectsPreferences.setBassEnhanceEnabled(false)
    }

    /** Ambience is the reverb mix; "on" brings back the last level used (25 % the first time). */
    fun isAmbienceOn(): Boolean = EqualizerPreferences.getReverbMix() > 0f

    fun setAmbienceOn(on: Boolean) {
        val prefs = SharedPreferences.getSharedPreferences()
        val mix = EqualizerPreferences.getReverbMix()
        if (on) {
            if (mix <= 0f) EqualizerPreferences.setReverbMix(prefs.getFloat(AMBIENCE_LAST, FxSoundPreset.REVERB_AT_FULL_AMBIENCE).coerceIn(0.01f, 1f))
        } else if (mix > 0f) {
            prefs.edit { putFloat(AMBIENCE_LAST, mix) }
            EqualizerPreferences.setReverbMix(0f)
        }
    }

    /** The user's "60 RS" FxSound preset, as MadMax settings. */
    fun sixtyRs(): FxSoundSound = FxSoundPreset.toSound(FxSoundPreset.parse(FxSoundPreset.SIXTY_RS_FAC)!!)

    /**
     * Once, on a fresh install only: makes "60 RS" the starting sound unless an effect or reverb
     * setting is already stored (see [FxSoundPreset.shouldApplyDefault]). Its EQ is flat, so the
     * EQ is left as it is. On an app update nothing changes; "FxSound 60 RS" is in the presets.
     */
    fun applyDefaultOnce(freshInstall: Boolean) {
        val prefs = SharedPreferences.getSharedPreferences()
        val applied = prefs.getBoolean(DEFAULT_APPLIED, false)
        if (applied) return
        val apply = FxSoundPreset.shouldApplyDefault(false, freshInstall, prefs.all.keys)
        prefs.edit { putBoolean(DEFAULT_APPLIED, true) }
        if (apply) applyEffects(sixtyRs())
    }

    /** True until the "60 RS" entry has been added to the saved presets once. */
    fun needsSixtyRsPreset(): Boolean = !SharedPreferences.getSharedPreferences().getBoolean(SIXTY_RS_SAVED, false)

    fun markSixtyRsPresetSaved() {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SIXTY_RS_SAVED, true) }
    }
}
