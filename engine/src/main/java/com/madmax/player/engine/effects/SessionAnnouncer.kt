package com.madmax.player.engine.effects

/**
 * Tells Android's system effects (MusicFX, Dolby, the maker's EQ, Wavelet…) which audio
 * session is MadMax's, and stops telling them when effects are turned off or the session
 * changes. [send] does the actual broadcast: `open = true` for "session opened".
 */
class SessionAnnouncer(private val send: (open: Boolean, sessionId: Int) -> Unit) {

    /** The session currently announced as open, or 0 for none. */
    var announced: Int = 0
        private set

    fun update(allowed: Boolean, sessionId: Int) {
        val wanted = if (allowed && sessionId > 0) sessionId else 0
        if (wanted == announced) return
        if (announced != 0) send(false, announced)
        if (wanted != 0) send(true, wanted)
        announced = wanted
    }

    fun release() = update(allowed = false, sessionId = 0)
}
