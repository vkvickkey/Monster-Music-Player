package com.madmax.player.core.eq

/**
 * Pure serialization and lookup helpers for per-track equalizer preset assignments
 * (`songHash -> presetId`). Stored as compact newline-separated `hash=id` pairs so it
 * requires no database migration and can be unit-tested on the JVM.
 */
object TrackEqBindings {

    /** Hard cap so preferences can never grow unboundedly. */
    const val MAX_ENTRIES = 2000

    /** Parses stored `hash=id` lines into a mutable map, ignoring malformed entries. */
    fun parse(raw: String?): LinkedHashMap<String, Long> {
        val result = LinkedHashMap<String, Long>()
        if (raw.isNullOrBlank()) return result
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val eq = trimmed.lastIndexOf('=')
            if (eq <= 0 || eq >= trimmed.lastIndex) continue
            val hash = trimmed.substring(0, eq).trim()
            val id = trimmed.substring(eq + 1).trim().toLongOrNull() ?: continue
            if (hash.isNotEmpty() && id > 0L) {
                result[hash] = id
            }
        }
        return result
    }

    /** Serializes [bindings] into a deterministic newline-separated `hash=id` string. */
    fun serialize(bindings: Map<String, Long>): String {
        if (bindings.isEmpty()) return ""
        return bindings.entries
            .asSequence()
            .filter { it.key.isNotBlank() && it.value > 0L }
            .map { "${it.key.trim()}=${it.value}" }
            .joinToString("\n")
    }

    /** Returns an updated map with [songHash] mapped to [presetId] (evicting oldest if full). */
    fun withBinding(raw: String?, songHash: String, presetId: Long): String {
        val key = songHash.trim()
        if (key.isEmpty() || presetId <= 0L) return raw.orEmpty()
        val map = parse(raw)
        map.remove(key) // move to end as most recently updated
        while (map.size >= MAX_ENTRIES) {
            val oldest = map.entries.iterator().next().key
            map.remove(oldest)
        }
        map[key] = presetId
        return serialize(map)
    }

    /** Returns an updated map with [songHash] removed. */
    fun withoutBinding(raw: String?, songHash: String): String {
        val key = songHash.trim()
        if (key.isEmpty()) return raw.orEmpty()
        val map = parse(raw)
        if (map.remove(key) == null) return raw.orEmpty()
        return serialize(map)
    }

    /** Returns the bound preset ID for [songHash], or [fallbackPresetId] when unassigned. */
    fun resolvePresetId(raw: String?, songHash: String?, fallbackPresetId: Long = -1L): Long {
        if (songHash.isNullOrBlank()) return fallbackPresetId
        return parse(raw)[songHash.trim()] ?: fallbackPresetId
    }
}
