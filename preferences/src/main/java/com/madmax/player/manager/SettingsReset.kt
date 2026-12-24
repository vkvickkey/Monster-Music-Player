package com.madmax.player.manager

import androidx.core.content.edit
import com.madmax.player.core.backup.SettingsKeys
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.EffectsPreferences
import com.madmax.player.preferences.EqualizerPreferences
import com.madmax.player.preferences.PlaybackPreferences
import java.lang.reflect.Modifier

/**
 * Settings > About > Reset settings: puts one category back to its defaults by removing its
 * stored values (the app then reads each default). The setting names are the string constants
 * of each category's preferences object; music/proguard-rules.pro keeps them in release builds.
 * Device-specific values (see [SettingsBackup]) and the saved system volume are kept.
 */
object SettingsReset {

    const val CATEGORY_AUDIO = 0
    const val CATEGORY_EQUALIZER = 1
    const val CATEGORY_PLAYBACK = 2

    val CATEGORIES = intArrayOf(CATEGORY_AUDIO, CATEGORY_EQUALIZER, CATEGORY_PLAYBACK)

    /**
     * Kept on reset: the system volume DVC restores when it is turned off, and the one-time
     * decoder migration flag (removing it would run the migration again).
     */
    private val KEPT = setOf(PlaybackPreferences.DVC_SAVED_SYSTEM_VOLUME, "decoder_auto_migrated")

    private fun objectsFor(category: Int): List<Class<*>> = when (category) {
        CATEGORY_AUDIO -> listOf(AudioPreferences::class.java)
        CATEGORY_EQUALIZER -> listOf(EqualizerPreferences::class.java, EffectsPreferences::class.java)
        CATEGORY_PLAYBACK -> listOf(PlaybackPreferences::class.java)
        else -> emptyList()
    }

    /** Every setting name (and name prefix ending in "_") of [category]. */
    fun names(category: Int): Set<String> = objectsFor(category).flatMap { cls ->
        cls.declaredFields
            .filter { Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .mapNotNull {
                it.isAccessible = true
                it.get(null) as? String
            }
    }.toSet()

    /** The stored keys a reset of [category] would remove. */
    fun keysToReset(category: Int, stored: Collection<String>): List<String> =
        SettingsKeys.toReset(stored, names(category)) { it in KEPT || !SettingsBackup.isBackedUp(it) }

    /** Resets [category]; returns how many stored settings were removed. */
    fun reset(category: Int): Int {
        val prefs = SharedPreferences.getSharedPreferences()
        val keys = keysToReset(category, prefs.all.keys)
        prefs.edit { keys.forEach { remove(it) } }
        // The engine rebuilds its resampler when this counter changes (the setters bump it;
        // removing the keys doesn't).
        if (category == CATEGORY_AUDIO && keys.any { it.startsWith("resampler_") }) {
            AudioPreferences.onResamplerSettingsReplaced()
        }
        return keys.size
    }
}
