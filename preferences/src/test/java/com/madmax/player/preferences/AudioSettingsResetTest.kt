package com.madmax.player.preferences

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AudioSettingsResetTest {

    private fun source(name: String): String {
        val rel = "src/main/java/com/madmax/player/preferences/$name"
        return listOf(File(rel), File("preferences/$rel")).first { it.isFile }.readText()
    }

    /** `const val NAME = "value"` pairs of a preferences file (keys and a few value constants). */
    private fun constants(name: String): Map<String, String> =
        Regex("""const val ([A-Z0-9_]+) = "([^"]*)"""").findAll(source(name))
            .associate { it.groupValues[1] to it.groupValues[2] }

    private fun handled(key: String) = key in AudioSettingsReset.KEYS || key in AudioSettingsReset.KEPT ||
            AudioSettingsReset.PREFIXES.any { key.startsWith(it) }

    @Test
    fun everyAudioKeyIsEitherResetOrKeptOnPurpose() {
        // Value constants ("track", "graphic") have no underscore; every stored key has one.
        val keys = (constants("AudioPreferences.kt") + constants("EqualizerPreferences.kt") +
                constants("EffectsPreferences.kt")).values.filter { '_' in it }
        val forgotten = keys.filterNot(::handled)
        assertTrue("Add these to AudioSettingsReset.KEYS or KEPT: $forgotten", forgotten.isEmpty())
    }

    @Test
    fun volumeAndFadeKeysAreHandled() {
        val playback = constants("PlaybackPreferences.kt").filterKeys {
            it.startsWith("DVC_") || it.startsWith("NO_DVC_") || it.contains("FADE")
        }.values
        assertTrue(playback.size >= 10)
        val forgotten = playback.filterNot(::handled)
        assertTrue("Add these to AudioSettingsReset.KEYS or KEPT: $forgotten", forgotten.isEmpty())
    }

    @Test
    fun audioInfoRefreshesForAudioKeysOnly() {
        for (k in listOf("bit_perfect", "eq_band_2", "effects_spatial_enabled", "usb_warmup_ms",
                "per_device_profiles", "output_profile_last_category")) {
            assertTrue(k, AudioSettingsReset.isAudioKey(k))
        }
        for (k in listOf(null, "theme_mode", "resume_on_headset", "library_sort")) {
            assertFalse(k.toString(), AudioSettingsReset.isAudioKey(k))
        }
    }

    @Test
    fun nothingIsBothResetAndKept() {
        assertTrue((AudioSettingsReset.KEYS intersect AudioSettingsReset.KEPT).isEmpty())
    }

    @Test
    fun onlyAudioKeysAreRemoved() {
        val stored = listOf("eq_band_3", "eq_graphic_gains_31", "effects_clarity_amount", "bit_perfect",
                "dvc_volume", "eq_enabled", "theme_mode", "resume_on_headset", "usb_warmup_ms",
                "output_profile_WIRED", "per_output_profiles", "is_usb_dac1")
        val removed = AudioSettingsReset.keysToRemove(stored)
        assertEquals(listOf("eq_band_3", "eq_graphic_gains_31", "effects_clarity_amount", "bit_perfect",
                "dvc_volume", "eq_enabled"), removed)
        assertFalse(removed.any { it.startsWith("output_profile") })
    }
}
