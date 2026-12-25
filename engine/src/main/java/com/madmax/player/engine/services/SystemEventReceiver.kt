package com.madmax.player.engine.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.Player
import com.madmax.player.preferences.LibraryPreferences
import com.madmax.player.preferences.PlaybackPreferences
import com.madmax.player.repository.services.AudioDatabaseService

/**
 * Screen and storage events the player reacts to:
 *  - Pause On Screen Off: pauses when the screen turns off.
 *  - Wait For Storage: when a card or USB drive is mounted and the player stopped (usually
 *    because its file was not readable yet), prepares again and resumes if it had been playing.
 *  - Storage removed: when the card or USB drive that holds the current song is ejected or
 *    pulled out, stops cleanly (queue and position kept) instead of failing on a read error,
 *    and remembers whether it was playing, so Wait For Storage resumes it when it comes back.
 *  - Pause At Volume 0: pauses when the music volume is turned all the way down and resumes
 *    when it is turned up again (only if it was this option that paused).
 *  - Rescan When Storage Changes: when a card or USB drive is mounted or removed, starts a
 *    library scan (a few seconds later, so a burst of storage broadcasts causes one scan).
 */
internal class SystemEventReceiver(
        private val context: Context,
        private val playerOrNull: () -> Player?
) {

    /** Set when playback stopped on an error while it was meant to play, cleared on resume. */
    @Volatile
    var waitingForStorage = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) return
            if (!PlaybackPreferences.isPauseOnScreenOffEnabled()) return
            val p = playerOrNull() ?: return
            if (p.isPlaying) {
                Log.i(TAG, "Screen off: pausing")
                p.pause()
            }
        }
    }

    private var pausedByZeroVolume = false

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!PlaybackPreferences.isPauseAtZeroVolumeEnabled()) return
            if (intent.getIntExtra(EXTRA_STREAM_TYPE, -1) != AudioManager.STREAM_MUSIC) return
            val p = playerOrNull() ?: return
            val volume = intent.getIntExtra(EXTRA_VOLUME, -1)
            if (volume == 0 && p.isPlaying) {
                pausedByZeroVolume = true
                p.pause()
            } else if (volume > 0 && pausedByZeroVolume) {
                pausedByZeroVolume = false
                p.play()
            }
        }
    }

    private val mountReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_MEDIA_MOUNTED) return
            if (!PlaybackPreferences.isResumeOnMountEnabled()) return
            val p = playerOrNull() ?: return
            if (p.mediaItemCount == 0) return
            val stopped = p.playerError != null || p.playbackState == Player.STATE_IDLE
            if (!stopped) return
            Log.i(TAG, "Storage mounted (${intent.data}): preparing the queue again")
            p.prepare()
            if (waitingForStorage) {
                waitingForStorage = false
                p.play()
            }
        }
    }

    private val ejectReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action !in EJECT_ACTIONS) return
            val p = playerOrNull() ?: return
            val item = p.currentMediaItem?.localConfiguration?.uri ?: return
            if (!isOnVolume(item.scheme, item.path, intent.data?.path)) return
            if (p.playbackState == Player.STATE_IDLE) return
            Log.i(TAG, "Storage ${intent.action} (${intent.data}) holds the current song: stopping")
            waitingForStorage = p.playWhenReady
            // stop() keeps the queue and the position and closes the file on the removed drive.
            p.pause()
            p.stop()
        }
    }

    private val handler = Handler(Looper.getMainLooper())

    private val startRescan = Runnable {
        Log.i(TAG, "Storage changed: scanning the library")
        // Skips by itself when a scan is already running.
        AudioDatabaseService.startScan(context)
    }

    private val storageRescanReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action !in RESCAN_ACTIONS) return
            if (!LibraryPreferences.isRescanOnStorageChange()) return
            Log.i(TAG, "Storage event ${intent.action} (${intent.data}): library scan scheduled")
            handler.removeCallbacks(startRescan)
            handler.postDelayed(startRescan, RESCAN_DELAY_MS)
        }
    }

    fun register() {
        ContextCompat.registerReceiver(context, screenReceiver,
                IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        val mount = IntentFilter(Intent.ACTION_MEDIA_MOUNTED).apply { addDataScheme("file") }
        ContextCompat.registerReceiver(context, mountReceiver, mount, ContextCompat.RECEIVER_EXPORTED)
        val eject = IntentFilter().apply {
            EJECT_ACTIONS.forEach { addAction(it) }
            addDataScheme("file")
        }
        ContextCompat.registerReceiver(context, ejectReceiver, eject, ContextCompat.RECEIVER_EXPORTED)
        // System broadcast (not in the public SDK constants, but sent by every Android version).
        ContextCompat.registerReceiver(context, volumeReceiver,
                IntentFilter(VOLUME_CHANGED_ACTION), ContextCompat.RECEIVER_EXPORTED)
        // Protected system broadcasts; the receiver checks the Rescan When Storage Changes setting.
        val storage = IntentFilter().apply {
            RESCAN_ACTIONS.forEach { addAction(it) }
            addDataScheme("file")
        }
        ContextCompat.registerReceiver(context, storageRescanReceiver, storage, ContextCompat.RECEIVER_EXPORTED)
    }

    fun unregister() {
        handler.removeCallbacks(startRescan)
        try {
            context.unregisterReceiver(storageRescanReceiver)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Storage receiver was not registered")
        }
        try {
            context.unregisterReceiver(screenReceiver)
            context.unregisterReceiver(mountReceiver)
            context.unregisterReceiver(ejectReceiver)
            context.unregisterReceiver(volumeReceiver)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "Receivers were not registered")
        }
    }

    companion object {
        private const val TAG = "SystemEventReceiver"

        /** Sent before a drive is unmounted, when it was unmounted, and when it was pulled out. */
        private val EJECT_ACTIONS = listOf(
                Intent.ACTION_MEDIA_EJECT, Intent.ACTION_MEDIA_UNMOUNTED, Intent.ACTION_MEDIA_BAD_REMOVAL)

        /**
         * True when a song at [itemPath] (a `file` URI) lives on the drive mounted at
         * [volumePath]. Content URIs can't be matched; a read error handles those.
         */
        fun isOnVolume(itemScheme: String?, itemPath: String?, volumePath: String?): Boolean {
            if (itemScheme != "file" || itemPath.isNullOrEmpty() || volumePath.isNullOrEmpty()) return false
            val volume = volumePath.trimEnd('/')
            return volume.isNotEmpty() && itemPath.startsWith("$volume/")
        }

        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        const val EXTRA_VOLUME = "android.media.EXTRA_VOLUME_STREAM_VALUE"

        /** Wait this long after the last storage broadcast before scanning. */
        const val RESCAN_DELAY_MS = 4000L

        val RESCAN_ACTIONS = setOf(
                Intent.ACTION_MEDIA_MOUNTED,
                Intent.ACTION_MEDIA_UNMOUNTED,
                Intent.ACTION_MEDIA_REMOVED,
                Intent.ACTION_MEDIA_BAD_REMOVAL
        )
    }
}
