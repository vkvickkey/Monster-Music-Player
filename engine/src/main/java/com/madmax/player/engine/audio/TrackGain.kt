package com.madmax.player.engine.audio

/**
 * The ReplayGain of one track as the mixer applies it.
 *
 * @property linear Gain to multiply the track's samples by.
 * @property clipGuard The gain boosts the track and its peak is not tagged, so peak protection
 *   could not cap it: the mixer lowers the gain itself if the boosted track would clip.
 */
data class TrackGain(val linear: Float, val clipGuard: Boolean = false) {
    companion object {
        val UNITY = TrackGain(1f)
    }
}

/** Gains of the track that is playing and of the one after it; null while still being looked up. */
class TrackGains(val current: TrackGain?, val next: TrackGain?)

/**
 * Decides which track's gain a newly decoded buffer belongs to. The decoder runs ahead of what
 * is heard, so after a gapless track change it is already feeding the next track while the
 * player still reports the previous one as playing. Counting track changes on the decoder side
 * ([onStreamChange]) against those on the playing side ([onPlayingAdvanced]) gives every buffer
 * its own track's gain, so a new gain starts exactly at the first sample of its track.
 *
 * Not thread-safe: the sink calls it under its own lock.
 */
class TrackGainCursor {

    /** Set from the main thread; read when a buffer arrives. */
    @Volatile
    var gains = TrackGains(TrackGain.UNITY, null)

    /** How many tracks the decoder is ahead of the playing one (0 or 1 in practice). */
    private var ahead = 0

    /** Audio of the current decoder stream was queued since the last stream change. */
    private var queuedInStream = false

    /** Moment a buffer first had to wait for an unknown gain, or 0. */
    private var waitStartMs = 0L

    /** Changes at every new track or flush; the mixer resets its clip guard when it changes. */
    var track = 0
        private set

    /** The decoder moved on to the next stream (a gapless track change). */
    fun onStreamChange() {
        if (!queuedInStream) return
        queuedInStream = false
        ahead++
        track++
    }

    /** The player reports that the next track is now playing. */
    fun onPlayingAdvanced() {
        if (ahead > 0) ahead--
    }

    /** Everything queued was dropped (a seek or a new item): the decoder restarts at the playing track. */
    fun onFlush() {
        ahead = 0
        queuedInStream = false
        waitStartMs = 0L
        track++
    }

    /**
     * The gain for a buffer that arrives now, or null when it should wait because its gain is
     * still being looked up. A buffer waits at most [maxWaitMs]; after that it plays at unity
     * and the real gain ramps in once it is known.
     */
    fun gainForNewBuffer(nowMs: Long, maxWaitMs: Long): TrackGain? {
        val g = gains
        val gain = when (ahead) {
            0 -> g.current
            1 -> g.next
            else -> null
        }
        if (gain != null) {
            waitStartMs = 0L
            return gain
        }
        if (waitStartMs == 0L) waitStartMs = nowMs
        if (nowMs - waitStartMs < maxWaitMs) return null
        waitStartMs = 0L
        return TrackGain.UNITY
    }

    /** A buffer of the current stream was queued. */
    fun onQueued() {
        queuedInStream = true
    }
}
