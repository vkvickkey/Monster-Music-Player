package com.madmax.player.core.playback

import com.madmax.player.core.playback.HeadsetButtonPolicy.ACTION_NEXT
import com.madmax.player.core.playback.HeadsetButtonPolicy.ACTION_NOTHING
import com.madmax.player.core.playback.HeadsetButtonPolicy.ACTION_PLAY_PAUSE
import com.madmax.player.core.playback.HeadsetButtonPolicy.ACTION_PREVIOUS
import com.madmax.player.core.playback.HeadsetButtonPolicy.ACTION_SEEK_FORWARD
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadsetButtonPolicyTest {

    @Test
    fun actionsByCount() {
        assertEquals(ACTION_PLAY_PAUSE, HeadsetButtonPolicy.actionFor(1, ACTION_NEXT, ACTION_PREVIOUS))
        assertEquals(ACTION_NEXT, HeadsetButtonPolicy.actionFor(2, ACTION_NEXT, ACTION_PREVIOUS))
        assertEquals(ACTION_PREVIOUS, HeadsetButtonPolicy.actionFor(3, ACTION_NEXT, ACTION_PREVIOUS))
        assertEquals(ACTION_PREVIOUS, HeadsetButtonPolicy.actionFor(5, ACTION_NEXT, ACTION_PREVIOUS))
        // No triple action: three presses fall back to the double action.
        assertEquals(ACTION_SEEK_FORWARD, HeadsetButtonPolicy.actionFor(3, ACTION_SEEK_FORWARD, ACTION_NOTHING))
        // Nothing set at all: always play/pause.
        assertEquals(ACTION_PLAY_PAUSE, HeadsetButtonPolicy.actionFor(2, ACTION_NOTHING, ACTION_NOTHING))
    }

    @Test
    fun waitsOnlyWhenAnotherPressCouldMatter() {
        assertTrue(HeadsetButtonPolicy.shouldWaitForMore(1, ACTION_NEXT, ACTION_NOTHING))
        assertFalse(HeadsetButtonPolicy.shouldWaitForMore(1, ACTION_NOTHING, ACTION_NOTHING))
        assertTrue(HeadsetButtonPolicy.shouldWaitForMore(1, ACTION_NOTHING, ACTION_PREVIOUS))
        assertFalse(HeadsetButtonPolicy.shouldWaitForMore(2, ACTION_NEXT, ACTION_NOTHING))
        assertTrue(HeadsetButtonPolicy.shouldWaitForMore(2, ACTION_NEXT, ACTION_PREVIOUS))
        assertFalse(HeadsetButtonPolicy.shouldWaitForMore(3, ACTION_NEXT, ACTION_PREVIOUS))
    }

    @Test
    fun pressCounterWindow() {
        val counter = HeadsetButtonPolicy.PressCounter(350)
        assertEquals(1, counter.press(1_000))
        assertEquals(2, counter.press(1_300))
        assertEquals(3, counter.press(1_600))
        assertEquals(1, counter.press(2_100)) // too late: starts over
        counter.reset()
        assertEquals(1, counter.press(2_200))
    }
}
