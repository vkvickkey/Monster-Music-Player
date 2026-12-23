package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.core.playback.AlbumShuffle
import com.madmax.player.core.playback.ShuffleRandomness
import com.madmax.player.manager.SharedPreferences

object ShufflePreferences {

    const val SHUFFLE = "shuffle"
    const val NO_RESHUFFLE = "no_reshuffle"

    // --------------------------------------------------------------------------------------------- //

    fun isShuffleEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SHUFFLE, false)
    }

    fun setShuffleEnabled(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(SHUFFLE, value)
        }
    }

    fun toggleShuffle() {
        setShuffleEnabled(!isShuffleEnabled())
    }

    // --------------------------------------------------------------------------------------------- //

    fun isNoReshuffleEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(NO_RESHUFFLE, false)
    }

    fun setNoReshuffleEnabled(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(NO_RESHUFFLE, value)
        }
    }

    // --------------------------------------------------------------------------------------------- //

    /** Int, one of AlbumShuffle.MODE_SONGS (default) or AlbumShuffle.MODE_ALBUMS. */
    const val SHUFFLE_MODE = "shuffle_mode"

    fun getShuffleMode(): Int {
        val mode = SharedPreferences.getSharedPreferences().getInt(SHUFFLE_MODE, AlbumShuffle.MODE_SONGS)
        return if (mode in AlbumShuffle.MODES) mode else AlbumShuffle.MODE_SONGS
    }

    fun setShuffleMode(mode: Int) {
        val valid = if (mode in AlbumShuffle.MODES) mode else AlbumShuffle.MODE_SONGS
        SharedPreferences.getSharedPreferences().edit {
            putInt(SHUFFLE_MODE, valid)
        }
    }

    fun isAlbumShuffle(): Boolean = getShuffleMode() == AlbumShuffle.MODE_ALBUMS

    /** 0 = spread each artist out (default), 100 = plain random. See ShuffleRandomness. */
    const val SHUFFLE_RANDOMNESS = "shuffle_randomness"

    fun getShuffleRandomness(): Int {
        return SharedPreferences.getSharedPreferences()
            .getInt(SHUFFLE_RANDOMNESS, ShuffleRandomness.DEFAULT)
            .coerceIn(ShuffleRandomness.MIN, ShuffleRandomness.MAX)
    }

    fun setShuffleRandomness(value: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(SHUFFLE_RANDOMNESS, value.coerceIn(ShuffleRandomness.MIN, ShuffleRandomness.MAX))
        }
    }
}
