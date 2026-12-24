package com.madmax.player.repository.services

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import com.madmax.player.core.library.LibraryWatchPolicy
import com.madmax.player.preferences.LibraryPreferences
import com.madmax.player.preferences.SAFPreferences

/**
 * Settings > Library > Scan When Music Files Change: watches Android's media store for audio
 * files being added, changed or deleted, and runs the normal library scan once the changes
 * settle ([LibraryWatchPolicy]). That scan only reads new or changed files and drops songs
 * whose files are gone (songs on a card that is out are hidden, not dropped). Attached while
 * the main screen or the player service is alive (reference counted). A scan Android doesn't
 * let start (app in the background) waits for the next attach. Main thread.
 */
object LibraryChangeWatcher {

    private const val TAG = "LibraryChangeWatcher"

    private val handler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var users = 0
    private var lastChangeAt = LibraryWatchPolicy.NEVER
    private var lastScanAt = LibraryWatchPolicy.NEVER

    /** A change that couldn't be scanned yet; scanned on the next [attach]. */
    private var pending = false

    private val observer = object : ContentObserver(handler) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            onFilesChanged()
        }
    }

    private val runScan = Runnable {
        if (!LibraryPreferences.isScanOnFileChange() || !SAFPreferences.hasAnyTreeUri()) return@Runnable
        val context = appContext
        if (context == null) {
            pending = true
            return@Runnable
        }
        Log.i(TAG, "Music files changed: scanning the library")
        // Restarts a running scan, which may already have passed the changed folder.
        if (AudioDatabaseService.refreshScan(context)) {
            lastScanAt = SystemClock.uptimeMillis()
            pending = false
        } else {
            pending = true
        }
    }

    fun attach(context: Context) {
        if (users++ == 0) {
            appContext = context.applicationContext
            runCatching {
                context.applicationContext.contentResolver.registerContentObserver(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
            }.onFailure { Log.w(TAG, "Could not watch the media store", it) }
        }
        // Coming back to the app (or the player starting): scan what was missed meanwhile.
        if (pending) {
            pending = false
            onFilesChanged()
        }
    }

    /** A scheduled scan is kept: it runs on the next attach (e.g. after a screen rotation). */
    fun detach(context: Context) {
        if (users == 0 || --users > 0) return
        runCatching { context.applicationContext.contentResolver.unregisterContentObserver(observer) }
        appContext = null
    }

    /**
     * A song failed to play with a read error. If its file is really gone, the scan removes it.
     * Android reports a deleted file inside a granted folder as several different errors, so
     * the file itself is checked (off the main thread: it is an IPC call).
     */
    fun onPlaybackReadError(context: Context, uri: Uri?) {
        if (uri == null || uri.scheme != "content" || !LibraryPreferences.isScanOnFileChange()) return
        val app = context.applicationContext
        Thread({
            val gone = runCatching { DocumentFile.fromSingleUri(app, uri)?.exists() != true }.getOrDefault(false)
            if (gone) handler.post { onFilesChanged() }
        }, "MissingFileCheck").start()
    }

    private fun onFilesChanged() {
        if (!LibraryPreferences.isScanOnFileChange()) return
        if (appContext == null) {
            pending = true
            return
        }
        lastChangeAt = SystemClock.uptimeMillis()
        handler.removeCallbacks(runScan)
        handler.postAtTime(runScan, LibraryWatchPolicy.scanAt(lastChangeAt, lastScanAt))
    }
}
