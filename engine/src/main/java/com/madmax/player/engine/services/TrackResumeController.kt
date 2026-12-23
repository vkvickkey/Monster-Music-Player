package com.madmax.player.engine.services

import android.content.Context
import android.util.Log
import androidx.media3.common.Player
import com.madmax.player.core.playback.TrackResumePolicy
import com.madmax.player.engine.managers.MediaPlaybackManager
import com.madmax.player.manager.TrackPositionStore
import com.madmax.player.preferences.PlaybackPreferences
import com.madmax.player.repository.models.Audio
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Remembers where long tracks were left and continues them there
 * (Settings > Playback > Remember Track Position). Used by [MadMaxPlayerService].
 *
 * @param loadAudio Looks a track up in the library when it is not in the in-memory queue.
 * @param playerOrNull The active player, or null while none is set up.
 */
internal class TrackResumeController(
        context: Context,
        private val scope: CoroutineScope,
        private val loadAudio: suspend (Long) -> Audio?,
        private val playerOrNull: () -> Player?
) {

    /** Last position of each long track. */
    private val store = TrackPositionStore(context.applicationContext)

    /** Pending jump to a remembered position; see [scheduleResume]. */
    private var resumeJob: Job? = null

    /** The queued [Audio] for [mediaId], without a database query (the queue is in memory). */
    private fun queuedAudio(mediaId: String): Audio? {
        val id = mediaId.toLongOrNull() ?: return null
        return MediaPlaybackManager.getSongs().firstOrNull { it.id == id }
    }

    /**
     * Stores where a long track was left (Poweramp: Restore track position), or forgets it
     * once the track was played to the end. Called when leaving a track, on pause, while
     * playing (with the periodic state save) and when the service stops. A position near the
     * start never overwrites a stored one.
     */
    fun remember(mediaId: String?, positionMs: Long) {
        if (mediaId == null) return
        val minMinutes = PlaybackPreferences.getTrackResumeMinMinutes()
        if (minMinutes <= 0) return
        val audio = queuedAudio(mediaId) ?: return
        if (!TrackResumePolicy.isEligible(audio.duration, minMinutes)) return
        if (TrackResumePolicy.isFinished(positionMs, audio.duration)) {
            store.remove(audio.hash)
        } else {
            TrackResumePolicy.positionToSave(positionMs, audio.duration)?.let { store.put(audio.hash, it) }
        }
    }

    /**
     * When a long track with a stored position becomes current, jumps there (minus the rewind
     * setting). Waits for a queue replacement to settle, and does nothing if something else
     * has already moved the position (the app restoring its last session, or the user seeking).
     */
    fun scheduleResume(mediaId: String) {
        resumeJob?.cancel()
        val minMinutes = PlaybackPreferences.getTrackResumeMinMinutes()
        if (minMinutes <= 0) return
        resumeJob = scope.launch(Dispatchers.Main) {
            val audio = queuedAudio(mediaId)
                ?: withContext(Dispatchers.IO) { mediaId.toLongOrNull()?.let { loadAudio(it) } }
                ?: return@launch
            if (!TrackResumePolicy.isEligible(audio.duration, minMinutes)) return@launch
            val saved = store.get(audio.hash) ?: return@launch
            val target = TrackResumePolicy.resumeTarget(
                    saved, audio.duration, PlaybackPreferences.getTrackResumeRewindSeconds()) ?: return@launch

            var waitedMs = 0L
            do {
                delay(TRACK_RESUME_SETTLE_MS)
                waitedMs += TRACK_RESUME_SETTLE_MS
            } while (MediaPlaybackManager.isQueueBeingReplaced && waitedMs < TRACK_RESUME_MAX_WAIT_MS)

            val player = playerOrNull() ?: return@launch
            if (player.currentMediaItem?.mediaId != mediaId) return@launch
            if (player.currentPosition > TRACK_RESUME_ALREADY_POSITIONED_MS) return@launch
            player.seekTo(target)
            Log.d(TAG, "Resumed ${audio.title} at ${target}ms (stored ${saved}ms)")
        }
    }

    private companion object {
        const val TAG = "MadMaxPlayerService"

        /** Wait step, longest wait for a queue replacement, and the position above which it is left alone. */
        const val TRACK_RESUME_SETTLE_MS = 250L
        const val TRACK_RESUME_MAX_WAIT_MS = 3_000L
        const val TRACK_RESUME_ALREADY_POSITIONED_MS = 2_000L
    }
}
