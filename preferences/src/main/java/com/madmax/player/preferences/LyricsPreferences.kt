package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.manager.SharedPreferences

object LyricsPreferences {

    const val LRC_ALIGNMENT = "lyrics_lrc_alignment"
    const val LRC_TEXT_SIZE = "lyrics_lrc_text_size"
    const val AUTO_DOWNLOAD_LYRICS = "lyrics_auto_download"
    const val ALBUM_ART_BACKGROUND = "lyrics_album_art_background"
    /** LRCLIB-compatible server for lyrics downloads; empty = lrclib.net. */
    const val LYRICS_SERVER = "lyrics_server"
    /** Download lyrics automatically only on unmetered networks (Wi-Fi). */
    const val LYRICS_WIFI_ONLY = "lyrics_wifi_only"

    fun getLyricsServer(): String =
        SharedPreferences.getSharedPreferences().getString(LYRICS_SERVER, "").orEmpty()

    fun setLyricsServer(url: String) {
        SharedPreferences.getSharedPreferences().edit { putString(LYRICS_SERVER, url) }
    }

    fun isLyricsWifiOnly(): Boolean =
        SharedPreferences.getSharedPreferences().getBoolean(LYRICS_WIFI_ONLY, false)

    fun setLyricsWifiOnly(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(LYRICS_WIFI_ONLY, enabled) }
    }

    const val LEFT = 0
    const val CENTER = 1
    const val RIGHT = 2


    fun setLrcAlignment(value: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(LRC_ALIGNMENT, value)
        }
    }

    fun getLrcAlignment(): Int {
        return SharedPreferences.getSharedPreferences()
            .getInt(LRC_ALIGNMENT, CENTER)
    }

    fun setLrcTextSize(value: Float) {
        SharedPreferences.getSharedPreferences().edit {
            putFloat(LRC_TEXT_SIZE, value)
        }
    }

    fun getLrcTextSize(): Float {
        return SharedPreferences.getSharedPreferences()
            .getFloat(LRC_TEXT_SIZE, 16f)
    }

    fun setAutoDownloadLyrics(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(AUTO_DOWNLOAD_LYRICS, enabled)
        }
    }

    fun isAutoDownloadLyrics(): Boolean {
        return SharedPreferences.getSharedPreferences()
            .getBoolean(AUTO_DOWNLOAD_LYRICS, false)
    }

    fun setAlbumArtBackground(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(ALBUM_ART_BACKGROUND, enabled)
        }
    }

    fun isAlbumArtBackground(): Boolean {
        return SharedPreferences.getSharedPreferences()
            .getBoolean(ALBUM_ART_BACKGROUND, true)
    }
}