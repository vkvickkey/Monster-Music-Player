package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.manager.SharedPreferences

/** Scrobbling: broadcasts that scrobbler apps (Simple Last.fm Scrobbler, Pano Scrobbler and others) listen to. */
object ScrobblePreferences {

    /** Boolean, default false. Send play-state broadcasts for scrobbler apps. */
    const val SCROBBLE_BROADCAST = "scrobble_broadcast"

    fun isScrobbleBroadcastEnabled(): Boolean =
        SharedPreferences.getSharedPreferences().getBoolean(SCROBBLE_BROADCAST, false)

    fun setScrobbleBroadcast(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SCROBBLE_BROADCAST, enabled) }
    }
}
