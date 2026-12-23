package com.madmax.player.manager

import android.content.Context
import androidx.core.content.edit
import com.madmax.player.core.library.Rating

/**
 * Star rating of each song, keyed by the song's stable hash (the same key as the play
 * statistics and track resume, so it survives a full rescan). Kept in its own small
 * preferences file; no rating means no entry.
 */
class RatingStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun get(hash: Long): Int = Rating.clamp(prefs.getInt(key(hash), Rating.NONE))

    fun set(hash: Long, stars: Int) {
        val value = Rating.clamp(stars)
        prefs.edit {
            if (value == Rating.NONE) remove(key(hash)) else putInt(key(hash), value)
        }
    }

    private fun key(hash: Long) = hash.toString()

    companion object {
        private const val FILE = "song_ratings"
    }
}
