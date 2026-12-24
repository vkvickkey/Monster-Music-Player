package com.madmax.player.repository.services

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import com.madmax.player.core.library.LibraryWatchPolicy
import com.madmax.player.preferences.LibraryPreferences
import com.madmax.player.preferences.SAFPreferences

/**
 * Settings > Library > Scan When Music Files Change: watches Android's media store for audio
 * files being added, changed or deleted, and runs the normal library scan once the changes
 * settle ([LibraryWatchPolicy]). That scan only reads new or changed files and drops songs
 * whose files are gone. Attached while the main screen or the player service is alive
 * (reference counted). Main thread.
 */
object LibraryChangeWatcher {

    private const val TAG = "LibraryChangeWatcher"

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var users = 0
    private var lastChangeAt = LibraryWatchPolicy.NEVER
    private var lastScanAt = LibraryWatchPolicy.NEVER

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            onFilesChanged()
        }
    }

    private val runScan = Runnable {
        val context = appContext ?: return@Runnable
        if (!LibraryPreferences.isScanOnFileChange() || !SAFPreferences.hasAnyTreeUri()) return@Runnable
        lastScanAt = SystemClock.uptimeMillis()
        Log.i(TAG, "Music files changed: scanning the library")
        // Skips by itself when a scan is already running.
        AudioDatabaseService.startScan(context)
    }

    fun attach(context: Context) {
        if (users++ > 0) return
        appContext = context.applicationContext
        runCatching {
            context.applicationContext.contentResolver.registerContentObserver(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        }.onFailure { Log.w(TAG, "Could not watch the media store", it) }
    }

    fun detach(context: Context) {
        if (users == 0 || --users > 0) return
        handler.removeCallbacks(runScan)
        runCatching { context.applicationContext.contentResolver.unregisterContentObserver(observer) }
        appContext = null
    }

    /** A song failed to play because its file is gone: let the scan remove it. */
    fun onMissingFile() {
        onFilesChanged()
    }

    private fun onFilesChanged() {
        if (appContext == null || !LibraryPreferences.isScanOnFileChange()) return
        lastChangeAt = SystemClock.uptimeMillis()
        handler.removeCallbacks(runScan)
        handler.postAtTime(runScan, LibraryWatchPolicy.scanAt(lastChangeAt, lastScanAt))
    }
}
