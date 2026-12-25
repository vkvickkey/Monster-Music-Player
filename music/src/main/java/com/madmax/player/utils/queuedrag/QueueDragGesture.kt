package com.madmax.player.utils.queuedrag

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The rules of drag-to-queue, kept free of Android types so they are unit-tested.
 *
 * Touch a song and move right: once the finger has gone [touchSlop] to the right, and clearly
 * more sideways than up or down, the song lifts and follows the finger. Up/down movement stays
 * list scrolling, left movement is left alone, and a tap still plays. No long press is needed.
 *
 * While dragging, the "Add to queue" target slides in from the right edge as the finger travels
 * right, and the song is added only when released over the fully shown target.
 */
object QueueDragGesture {

    enum class Decision {
        /** Not moved far enough to tell yet. */
        WAIT,
        /** A rightward drag: lift the song. */
        START,
        /** Scrolling, moving left or diagonally: not a queue drag; stop watching this touch. */
        IGNORE
    }

    /** How much more sideways than vertical a move must be to count as a drag to the right. */
    const val SIDEWAYS_DOMINANCE = 1.5f

    /** Width of the drop target, as a part of the screen width (at least the minimum width). */
    const val PANEL_FRACTION = 0.28f

    /** Rightward travel that fully shows the target, as a part of the screen width... */
    const val FULL_REVEAL_FRACTION = 0.25f

    /** ...or of the room left to the right of where the touch began, whichever is smaller. */
    const val ROOM_FRACTION = 0.6f

    /** Counts as fully shown (float rounding must not refuse a drop right at the threshold). */
    const val FULLY_SHOWN = 0.99f

    /**
     * [dx]/[dy]: movement since the touch went down. [listScrolling]: the list is already
     * scrolling or flinging, which always wins.
     */
    fun classify(dx: Float, dy: Float, touchSlop: Float, listScrolling: Boolean): Decision {
        if (listScrolling) return Decision.IGNORE
        val ady = abs(dy)
        if (abs(dx) < touchSlop && ady < touchSlop) return Decision.WAIT
        return if (dx >= touchSlop && dx > ady * SIDEWAYS_DOMINANCE) Decision.START else Decision.IGNORE
    }

    /** Width of the drop target on a screen [viewWidth] wide. */
    fun panelWidth(viewWidth: Int, minWidthPx: Int): Int {
        if (viewWidth <= 0) return 0
        return max(minWidthPx, (viewWidth * PANEL_FRACTION).toInt()).coerceAtMost(viewWidth)
    }

    /**
     * Rightward travel needed to show the target fully, for a touch that began at [downX]. A
     * song touched near the right edge needs less, so it can still be added.
     */
    fun travelForFullReveal(downX: Float, viewWidth: Int): Float {
        val room = (viewWidth - downX).coerceAtLeast(0f)
        return max(1f, min(viewWidth * FULL_REVEAL_FRACTION, room * ROOM_FRACTION))
    }

    /** 0 = hidden, 1 = fully shown. Moving back left hides it again. */
    fun revealFraction(x: Float, downX: Float, viewWidth: Int): Float {
        if (viewWidth <= 0) return 0f
        return ((x - downX) / travelForFullReveal(downX, viewWidth)).coerceIn(0f, 1f)
    }

    /** True when a release at [x] adds the song: target fully shown and the finger over it. */
    fun isOverTarget(x: Float, downX: Float, viewWidth: Int, minWidthPx: Int): Boolean {
        if (viewWidth <= 0) return false
        return revealFraction(x, downX, viewWidth) >= FULLY_SHOWN && x >= viewWidth - panelWidth(viewWidth, minWidthPx)
    }
}
