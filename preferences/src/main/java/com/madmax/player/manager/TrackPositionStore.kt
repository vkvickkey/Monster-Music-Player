package com.madmax.player.manager

import android.content.Context
import androidx.core.content.edit

/**
 * Last position of each long track, keyed by the track's stable hash (the same key as the
 * play statistics, so it survives a full rescan). Kept in its own small preferences file:
 * it is playback state, not a setting, so settings backups leave it out.
 *
 * At most [MAX_ENTRIES] tracks are kept; the oldest are dropped first.
 */
class TrackPositionStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private var writesSincePrune = 0

    fun get(hash: Long): Long? =
        prefs.getString(key(hash), null)?.substringBefore(':')?.toLongOrNull()

    fun put(hash: Long, positionMs: Long) {
        prefs.edit { putString(key(hash), "$positionMs:${System.currentTimeMillis()}") }
        if (++writesSincePrune >= PRUNE_EVERY) {
            writesSincePrune = 0
            prune()
        }
    }

    fun remove(hash: Long) {
        if (prefs.contains(key(hash))) prefs.edit { remove(key(hash)) }
    }

    fun clearAll() {
        prefs.edit { clear() }
    }

    private fun prune() {
        val all = prefs.all
        if (all.size <= MAX_ENTRIES) return
        val oldest = all.entries
            .sortedBy { (it.value as? String)?.substringAfter(':', "0")?.toLongOrNull() ?: 0L }
            .take(all.size - MAX_ENTRIES)
        prefs.edit { oldest.forEach { remove(it.key) } }
    }

    private fun key(hash: Long) = "h$hash"

    private companion object {
        const val FILE = "track_positions"
        const val MAX_ENTRIES = 2000
        const val PRUNE_EVERY = 50
    }
}
