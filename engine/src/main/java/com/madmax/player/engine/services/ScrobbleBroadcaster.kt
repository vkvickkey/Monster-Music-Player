package com.madmax.player.engine.services

import android.content.Context
import android.content.Intent
import android.util.Log
import com.madmax.player.preferences.ScrobblePreferences
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.utils.AudioUtils.getProperAlbum
import com.madmax.player.repository.utils.AudioUtils.getProperArtists
import com.madmax.player.repository.utils.AudioUtils.getProperTitle

/**
 * Tells scrobbler apps what is playing (Settings > Scrobbling). Two public broadcast formats are
 * sent, so most scrobblers pick it up without any account in MadMax itself:
 *  - the Simple Last.fm Scrobbler API (`com.adam.aslfms.notify.playstatechanged`), also read by
 *    several other scrobblers;
 *  - the widely used `com.android.music.metachanged` / `playstatechanged` pair.
 * Nothing is sent unless the option is on.
 */
internal class ScrobbleBroadcaster(private val context: Context) {

    private var lastSongId = -1L
    private var lastPlaying = false

    /** Call when the playing state or the current song changes. */
    fun update(song: Audio?, isPlaying: Boolean) {
        if (!ScrobblePreferences.isScrobbleBroadcastEnabled() || song == null) return
        val songChanged = song.id != lastSongId
        if (!songChanged && isPlaying == lastPlaying) return

        val state = when {
            isPlaying && songChanged -> STATE_START
            isPlaying -> STATE_RESUME
            else -> STATE_PAUSE
        }
        // A new song while the old one was playing completes the old one first.
        if (songChanged && lastPlaying && lastSongId >= 0) sendSls(STATE_COMPLETE, null)
        lastSongId = song.id
        lastPlaying = isPlaying

        sendSls(state, song)
        sendAndroidMusic(song, isPlaying)
    }

    private fun sendSls(state: Int, song: Audio?) {
        val intent = Intent(SLS_ACTION)
            .putExtra("state", state)
            .putExtra("app-name", APP_NAME)
            .putExtra("app-package", context.packageName)
        if (song != null) {
            intent.putExtra("artist", song.getProperArtists())
                .putExtra("album", song.getProperAlbum())
                .putExtra("track", song.getProperTitle())
                .putExtra("duration", (song.duration / 1000L).toInt())
            song.trackNumber?.substringBefore('/')?.trim()?.toIntOrNull()?.let { intent.putExtra("tracknumber", it) }
        }
        send(intent)
    }

    private fun sendAndroidMusic(song: Audio, isPlaying: Boolean) {
        for (action in arrayOf(META_CHANGED, PLAYSTATE_CHANGED)) {
            send(Intent(action)
                .putExtra("id", song.id)
                .putExtra("artist", song.getProperArtists())
                .putExtra("album", song.getProperAlbum())
                .putExtra("track", song.getProperTitle())
                .putExtra("duration", song.duration)
                .putExtra("playing", isPlaying)
                .putExtra("package", context.packageName))
        }
    }

    private fun send(intent: Intent) {
        try {
            context.sendBroadcast(intent)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Scrobble broadcast failed", e)
        }
    }

    private companion object {
        const val TAG = "ScrobbleBroadcaster"
        const val APP_NAME = "MadMax"
        const val SLS_ACTION = "com.adam.aslfms.notify.playstatechanged"
        const val META_CHANGED = "com.android.music.metachanged"
        const val PLAYSTATE_CHANGED = "com.android.music.playstatechanged"
        const val STATE_START = 0
        const val STATE_RESUME = 1
        const val STATE_PAUSE = 2
        const val STATE_COMPLETE = 3
    }
}
