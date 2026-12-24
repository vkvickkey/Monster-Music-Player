package com.madmax.player.core.backup

/**
 * Which stored settings belong to a group of setting names, for "reset this category".
 * A name ending in "_" is a prefix (e.g. "eq_band_" covers "eq_band_0", "eq_band_1", …).
 */
object SettingsKeys {

    fun matches(key: String, names: Set<String>): Boolean =
        key in names || names.any { it.endsWith("_") && key.startsWith(it) }

    /** The [stored] keys to remove, sorted; [keep] protects device-specific ones. */
    fun toReset(stored: Collection<String>, names: Set<String>, keep: (String) -> Boolean): List<String> =
        stored.filter { matches(it, names) && !keep(it) }.sorted()
}
