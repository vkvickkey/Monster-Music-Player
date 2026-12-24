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

    /** Effect settings the default would overwrite; if the user set any of them, it doesn't. */
    private val EFFECT_KEYS = listOf(
            EffectsPreferences.CLARITY_ENABLED, EffectsPreferences.CLARITY_AMOUNT,
            EffectsPreferences.SPATIAL_ENABLED, EffectsPreferences.SPATIAL_AMOUNT,
            EffectsPreferences.LEVELER_ENABLED, EffectsPreferences.LEVELER_AMOUNT,
            EffectsPreferences.BASS_ENHANCE_ENABLED, EffectsPreferences.BASS_ENHANCE_AMOUNT,
            EqualizerPreferences.REVERB_MIX
    )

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

    /** The user's "60 RS" FxSound preset, as MadMax settings. */
    fun sixtyRs(): FxSoundSound = FxSoundPreset.toSound(FxSoundPreset.parse(FxSoundPreset.SIXTY_RS_FAC)!!)

    /**
     * Once per install: makes "60 RS" the starting sound, unless the user already set any of
     * the effects (their choice wins). Its EQ is flat, so the EQ is left as it is.
     */
    fun applyDefaultOnce() {
        val prefs = SharedPreferences.getSharedPreferences()
        if (prefs.getBoolean(DEFAULT_APPLIED, false)) return
        prefs.edit { putBoolean(DEFAULT_APPLIED, true) }
        if (EFFECT_KEYS.any { prefs.contains(it) }) return
        applyEffects(sixtyRs())
    }

    /** True until the "60 RS" entry has been added to the saved presets once. */
    fun needsSixtyRsPreset(): Boolean = !SharedPreferences.getSharedPreferences().getBoolean(SIXTY_RS_SAVED, false)

    fun markSixtyRsPresetSaved() {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SIXTY_RS_SAVED, true) }
    }
}
