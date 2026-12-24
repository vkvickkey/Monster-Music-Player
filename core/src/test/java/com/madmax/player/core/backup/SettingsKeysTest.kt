package com.madmax.player.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsKeysTest {

    private val names = setOf("eq_enabled", "eq_band_", "eq_preamp_db", "graphic")

    @Test
    fun exactNamesAndPrefixesMatch() {
        assertTrue(SettingsKeys.matches("eq_enabled", names))
        assertTrue(SettingsKeys.matches("eq_band_3", names))
        assertFalse(SettingsKeys.matches("eq_enabled_x", names))
        assertFalse(SettingsKeys.matches("output_sink", names))
    }

    @Test
    fun onlyStoredMatchingKeysThatAreNotKeptAreReset() {
        val stored = listOf("eq_enabled", "eq_band_0", "eq_band_1", "theme", "eq_preamp_db")
        assertEquals(listOf("eq_band_0", "eq_band_1", "eq_enabled"),
                SettingsKeys.toReset(stored, names) { it == "eq_preamp_db" })
    }
}
