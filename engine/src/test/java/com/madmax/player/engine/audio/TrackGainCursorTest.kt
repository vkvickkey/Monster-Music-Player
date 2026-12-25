package com.madmax.player.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class TrackGainCursorTest {

    private val a = TrackGain(0.5f)
    private val b = TrackGain(0.8f)

    private fun cursor(current: TrackGain?, next: TrackGain?) =
        TrackGainCursor().apply { gains = TrackGains(current, next) }

    @Test
    fun buffersOfThePlayingTrackGetItsGain() {
        val c = cursor(a, b)
        assertSame(a, c.gainForNewBuffer(0, 300))
    }

    @Test
    fun afterAGaplessStreamChangeBuffersGetTheNextGainUntilItPlays() {
        val c = cursor(a, b)
        c.gainForNewBuffer(0, 300); c.onQueued()
        val before = c.track
        c.onStreamChange()
        assertSame(b, c.gainForNewBuffer(0, 300))
        assertNotEquals(before, c.track)
        // The player catches up and the manager moves the gains along.
        c.onPlayingAdvanced()
        c.gains = TrackGains(b, null)
        assertSame(b, c.gainForNewBuffer(0, 300))
    }

    @Test
    fun repeatedDiscontinuitiesWithoutAudioCountOnce() {
        val c = cursor(a, b)
        c.onQueued()
        c.onStreamChange()
        c.onStreamChange()
        assertSame(b, c.gainForNewBuffer(0, 300))
    }

    @Test
    fun theFirstStreamIsNotATrackChange() {
        val c = cursor(a, b)
        c.onStreamChange()
        assertSame(a, c.gainForNewBuffer(0, 300))
    }

    @Test
    fun anUnknownGainWaitsThenPlaysAtUnity() {
        val c = cursor(null, null)
        assertNull(c.gainForNewBuffer(1000, 300))
        assertNull(c.gainForNewBuffer(1299, 300))
        assertEquals(TrackGain.UNITY, c.gainForNewBuffer(1300, 300))
    }

    @Test
    fun aGainThatArrivesWhileWaitingIsUsed() {
        val c = cursor(null, null)
        assertNull(c.gainForNewBuffer(1000, 300))
        c.gains = TrackGains(a, null)
        assertSame(a, c.gainForNewBuffer(1050, 300))
        // The wait clock restarts for the next unknown gain.
        c.gains = TrackGains(null, null)
        assertNull(c.gainForNewBuffer(5000, 300))
    }

    @Test
    fun flushReturnsToThePlayingTrack() {
        val c = cursor(a, b)
        c.onQueued(); c.onStreamChange()
        val before = c.track
        c.onFlush()
        assertSame(a, c.gainForNewBuffer(0, 300))
        assertNotEquals(before, c.track)
    }
}
