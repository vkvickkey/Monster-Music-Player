package com.madmax.player.engine.effects

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.media.audiofx.AudioEffect
import android.util.Log

/**
 * MadMax's link to Android's system effects panel (MusicFX or the phone maker's own, Dolby,
 * Wavelet and similar). Effects can only reach audio that passes through Android's mixer, so
 * they work on the AudioTrack output, and not on the USB DAC driver or bit-perfect output.
 */
object SystemEffectsBridge {

    private const val TAG = "SystemEffectsBridge"

    /**
     * MadMax's AudioTrack session, set by the player service once it exists (0 before that).
     * The settings row passes it to the effects panel so the panel edits MadMax's audio.
     */
    @Volatile
    var sessionId: Int = 0

    /** Opens the system effects panel for MadMax's session. False when the phone has none. */
    fun openPanel(context: Context): Boolean {
        val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, sessionId)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
            .putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        return try {
            context.startActivity(intent)
            true
        } catch (e: ActivityNotFoundException) {
            false
        }
    }

    /** Broadcasts "session opened" or "session closed" for [session]. */
    fun announce(context: Context, open: Boolean, session: Int) {
        val action = if (open) AudioEffect.ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION
        else AudioEffect.ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION
        val intent = Intent(action)
            .putExtra(AudioEffect.EXTRA_AUDIO_SESSION, session)
            .putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
        if (open) intent.putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
        Log.d(TAG, "${if (open) "Open" else "Close"} effects session $session")
        context.sendBroadcast(intent)
    }
}
