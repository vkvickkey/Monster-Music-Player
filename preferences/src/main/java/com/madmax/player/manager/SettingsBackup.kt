package com.madmax.player.manager

import androidx.core.content.edit
import com.madmax.player.core.backup.SettingsBackupCodec

/**
 * Export and import of MadMax's settings (Poweramp: Settings > Misc > Export / Import).
 *
 * Only the normal settings file is included. The encrypted preferences (licence and trial
 * state) are never read, and keys that only make sense on this device are skipped both ways.
 */
object SettingsBackup {

    /** Device- or install-specific keys: folder access grants, detected outputs, timers. */
    private val EXCLUDED_KEYS = setOf(
            "saf_granted_tree_uris",
            "auto_configured_devices",
            "output_profile_last_category",
            "timer_position"
    )

    /** Licence/trial state, in case any of it ever lands in the normal settings file. */
    private val EXCLUDED_PREFIXES = listOf(
            "first_launch_",
            "is_full_version_",
            "last_verification_date_",
            "grace_launches_used_",
            // FxSound effects belong to preset rows in the EQ database (keyed by row id), which a
            // settings backup doesn't carry; on another phone the ids would point at other presets.
            "fxsound_"
    )

    fun isBackedUp(key: String): Boolean =
        key !in EXCLUDED_KEYS && EXCLUDED_PREFIXES.none { key.startsWith(it) }

    /** Returns the current settings as backup JSON. */
    fun export(): String {
        val all = SharedPreferences.getSharedPreferences().all
        return SettingsBackupCodec.encode(all.filterKeys(::isBackedUp))
    }

    class ImportResult(val applied: Int, val skipped: Int)

    /**
     * Applies the settings in [json] on top of the current ones (nothing is cleared).
     * A value whose type differs from the one already stored under that key is skipped,
     * because reading it back with the other type would crash the app.
     *
     * @throws SettingsBackupCodec.BackupFormatException if [json] is not a MadMax backup.
     */
    fun import(json: String): ImportResult {
        val values = SettingsBackupCodec.decode(json)
        val prefs = SharedPreferences.getSharedPreferences()
        val current = prefs.all
        var applied = 0
        var skipped = 0
        prefs.edit {
            for ((key, value) in values) {
                val existing = current[key]
                if (!isBackedUp(key) || (existing != null && !sameType(existing, value))) {
                    skipped++
                    continue
                }
                when (value) {
                    is Boolean -> putBoolean(key, value)
                    is Int -> putInt(key, value)
                    is Long -> putLong(key, value)
                    is Float -> putFloat(key, value)
                    is String -> putString(key, value)
                    is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
                    else -> {
                        skipped++
                        continue
                    }
                }
                applied++
            }
        }
        return ImportResult(applied, skipped)
    }

    private fun sameType(a: Any, b: Any): Boolean =
        (a is Set<*> && b is Set<*>) || a::class == b::class
}
