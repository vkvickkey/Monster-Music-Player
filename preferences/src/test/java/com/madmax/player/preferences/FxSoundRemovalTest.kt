package com.madmax.player.preferences

import org.junit.Assert.assertEquals
import org.junit.Test

/** Start-up removal of the old FxSound preset layer's stored data. */
class FxSoundRemovalTest {

    @Test
    fun removesOnlyTheOldLayersKeys() {
        val stored = listOf(
                "effects_fx_on", "fxsound_default_applied", "fxsound_ambience_last", "fxsound_effects_12",
                "fxsound_60rs_saved", "fxsound_my_pc_saved",
                "effects_clarity_enabled", "effects_leveler_amount", "eq_reverb_mix", "theme")
        assertEquals(listOf("effects_fx_on", "fxsound_default_applied", "fxsound_ambience_last", "fxsound_effects_12"),
                EffectsPreferences.oldKeysToRemove(stored))
    }

    @Test
    fun nothingToDoOnACleanInstall() {
        assertEquals(emptyList<String>(), EffectsPreferences.oldKeysToRemove(listOf("effects_clarity_enabled", "theme")))
    }

    @Test
    fun everyEffectKeyIsAnEffectsSetting() {
        // Every effect key stays a setting the reset and the effects listener know about.
        assertEquals(true, EffectsPreferences.ALL_KEYS.all { it.startsWith("effects_") })
    }
}
