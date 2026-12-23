package com.madmax.player.engine.effects

import org.junit.Assert.assertEquals
import org.junit.Test

class SessionAnnouncerTest {

    private val sent = mutableListOf<String>()
    private val announcer = SessionAnnouncer { open, id -> sent += (if (open) "open " else "close ") + id }

    @Test
    fun allowingEffectsOpensTheSessionOnce() {
        announcer.update(allowed = true, sessionId = 42)
        announcer.update(allowed = true, sessionId = 42)
        assertEquals(listOf("open 42"), sent)
    }

    @Test
    fun nothingIsSentWhileEffectsAreNotAllowed() {
        announcer.update(allowed = false, sessionId = 42)
        assertEquals(emptyList<String>(), sent)
    }

    @Test
    fun aNewSessionClosesTheOldOneFirst() {
        announcer.update(true, 42)
        announcer.update(true, 77)
        assertEquals(listOf("open 42", "close 42", "open 77"), sent)
    }

    @Test
    fun turningEffectsOffClosesTheSession() {
        announcer.update(true, 42)
        announcer.update(false, 42)
        assertEquals(listOf("open 42", "close 42"), sent)
    }

    @Test
    fun releaseClosesAnOpenSessionAndIsSafeTwice() {
        announcer.update(true, 42)
        announcer.release()
        announcer.release()
        assertEquals(listOf("open 42", "close 42"), sent)
    }

    @Test
    fun anUnsetSessionIdIsNeverAnnounced() {
        announcer.update(true, 0)
        announcer.update(true, -1)
        assertEquals(emptyList<String>(), sent)
    }
}
