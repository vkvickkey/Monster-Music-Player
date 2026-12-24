package com.madmax.player.manager

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsResetTest {

    @Test
    fun namesComeFromEachCategorysPreferences() {
        val audio = SettingsReset.names(SettingsReset.CATEGORY_AUDIO)
        assertTrue("output_sink" in audio)
        assertTrue("channel_swap" in audio)
        assertTrue("decoder_auto_migrated" in audio) // private constants are found too
        assertFalse("eq_enabled" in audio)

        val eq = SettingsReset.names(SettingsReset.CATEGORY_EQUALIZER)
        assertTrue("eq_band_" in eq)
        assertTrue("effects_spatial_enabled" in eq)

        assertTrue("fade_curve" in SettingsReset.names(SettingsReset.CATEGORY_PLAYBACK))
    }

    @Test
    fun deviceSpecificAndOneTimeKeysSurviveAReset() {
        val stored = listOf("output_sink", "auto_configured_devices", "decoder_auto_migrated", "theme")
        assertEquals(listOf("output_sink"), SettingsReset.keysToReset(SettingsReset.CATEGORY_AUDIO, stored))

        val playback = listOf("fade_curve", "dvc_saved_system_volume", "dvc_volume")
        assertEquals(listOf("dvc_volume", "fade_curve"), SettingsReset.keysToReset(SettingsReset.CATEGORY_PLAYBACK, playback))

        val eq = listOf("eq_band_0", "eq_band_9", "eq_preamp_db", "output_sink")
        assertEquals(listOf("eq_band_0", "eq_band_9", "eq_preamp_db"), SettingsReset.keysToReset(SettingsReset.CATEGORY_EQUALIZER, eq))
    }
}
