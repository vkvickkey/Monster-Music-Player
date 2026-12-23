package com.madmax.player.core.playback

/**
 * What the headset / earbud play-pause button does when pressed once, twice, three times
 * or held (Poweramp: Headset button actions).
 */
object HeadsetButtonPolicy {

    const val ACTION_NOTHING = 0
    const val ACTION_PLAY_PAUSE = 1
    const val ACTION_NEXT = 2
    const val ACTION_PREVIOUS = 3
    const val ACTION_SEEK_FORWARD = 4
    const val ACTION_SEEK_BACK = 5

    /** Choices offered for double press, triple press and long press. */
    val ACTIONS = intArrayOf(ACTION_NOTHING, ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREVIOUS, ACTION_SEEK_FORWARD, ACTION_SEEK_BACK)

    const val DEFAULT_DOUBLE = ACTION_NEXT
    const val DEFAULT_TRIPLE = ACTION_PREVIOUS
    const val DEFAULT_LONG = ACTION_NOTHING

    /** How long to wait for another press, in ms. */
    val PRESS_WINDOW_CHOICES = intArrayOf(250, 350, 500, 700)
    const val DEFAULT_PRESS_WINDOW_MS = 350

    /** Distance of the seek actions. */
    const val SEEK_STEP_MS = 10_000L

    fun isValidAction(action: Int): Boolean = action in ACTIONS

    /**
     * After [count] quick presses, whether to wait for another one: only when a further
     * press could still mean something.
     */
    fun shouldWaitForMore(count: Int, doubleAction: Int, tripleAction: Int): Boolean = when (count) {
        1 -> doubleAction != ACTION_NOTHING || tripleAction != ACTION_NOTHING
        2 -> tripleAction != ACTION_NOTHING
        else -> false
    }

    /**
     * The action for [count] quick presses. A single press always plays/pauses. When fewer
     * presses have no action of their own the next lower count is used, so pressing three
     * times with no triple action set still does the double-press action.
     */
    fun actionFor(count: Int, doubleAction: Int, tripleAction: Int): Int {
        if (count >= 3 && tripleAction != ACTION_NOTHING) return tripleAction
        if (count >= 2 && doubleAction != ACTION_NOTHING) return doubleAction
        return ACTION_PLAY_PAUSE
    }

    /** Counts quick presses: a press more than [windowMs] after the previous one starts over. */
    class PressCounter(private val windowMs: Long) {
        private var count = 0
        private var lastPressMs = Long.MIN_VALUE

        fun press(nowMs: Long): Int {
            count = if (count > 0 && nowMs - lastPressMs <= windowMs) count + 1 else 1
            lastPressMs = nowMs
            return count
        }

        fun reset() {
            count = 0
        }
    }
}
