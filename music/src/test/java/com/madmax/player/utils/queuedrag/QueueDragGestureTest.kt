package com.madmax.player.utils.queuedrag

import com.madmax.player.utils.queuedrag.QueueDragGesture.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueueDragGestureTest {

    private val slop = 24f

    private fun classify(dx: Float, dy: Float, scrolling: Boolean = false) =
            QueueDragGesture.classify(dx, dy, slop, scrolling)

    @Test
    fun smallMovesWaitSoATapStillPlays() {
        assertEquals(Decision.WAIT, classify(0f, 0f))
        assertEquals(Decision.WAIT, classify(10f, 5f))
        assertEquals(Decision.WAIT, classify(-23f, 23f))
    }

    @Test
    fun clearRightMoveStartsTheDrag() {
        assertEquals(Decision.START, classify(30f, 0f))
        assertEquals(Decision.START, classify(30f, 19f))   // 30 > 19 × 1.5
        assertEquals(Decision.START, classify(30f, -19f))
    }

    @Test
    fun scrollingLeftAndDiagonalAreNotDrags() {
        assertEquals(Decision.IGNORE, classify(5f, 30f))     // scrolling down
        assertEquals(Decision.IGNORE, classify(5f, -30f))    // scrolling up
        assertEquals(Decision.IGNORE, classify(-30f, 0f))    // left
        assertEquals(Decision.IGNORE, classify(30f, 21f))    // too diagonal: 30 < 21 × 1.5
        assertEquals(Decision.IGNORE, classify(100f, 0f, scrolling = true))
    }

    @Test
    fun panelWidthHasAMinimumAndNeverExceedsTheScreen() {
        assertEquals(280, QueueDragGesture.panelWidth(1000, 100))
        assertEquals(300, QueueDragGesture.panelWidth(1000, 300))
        assertEquals(200, QueueDragGesture.panelWidth(200, 300))
        assertEquals(0, QueueDragGesture.panelWidth(0, 300))
    }

    @Test
    fun targetSlidesInWithRightwardTravelAndHidesWhenMovingBack() {
        // Touch at 100 of 1000: a quarter of the screen (250 px) shows it fully.
        assertEquals(0f, QueueDragGesture.revealFraction(100f, 100f, 1000), 1e-3f)
        assertEquals(0.5f, QueueDragGesture.revealFraction(225f, 100f, 1000), 1e-3f)
        assertEquals(1f, QueueDragGesture.revealFraction(350f, 100f, 1000), 1e-3f)
        assertEquals(1f, QueueDragGesture.revealFraction(900f, 100f, 1000), 1e-3f)
        assertEquals(0f, QueueDragGesture.revealFraction(50f, 100f, 1000), 1e-3f)
    }

    @Test
    fun songTouchedNearTheRightEdgeCanStillBeAdded() {
        // Only 100 px of room: 60 px of travel shows the target.
        assertEquals(60f, QueueDragGesture.travelForFullReveal(900f, 1000), 1e-3f)
        assertFalse(QueueDragGesture.isOverTarget(930f, 900f, 1000, 100))
        assertTrue(QueueDragGesture.isOverTarget(960f, 900f, 1000, 100))
    }

    @Test
    fun onlyAReleaseOverTheFullyShownTargetAdds() {
        // Panel is the right 280 px (x ≥ 720).
        assertTrue(QueueDragGesture.isOverTarget(800f, 100f, 1000, 100))
        assertTrue(QueueDragGesture.isOverTarget(1000f, 100f, 1000, 100))
        assertFalse(QueueDragGesture.isOverTarget(700f, 100f, 1000, 100))   // short of the target
        assertFalse(QueueDragGesture.isOverTarget(50f, 100f, 1000, 100))    // dragged back: cancel
        assertFalse(QueueDragGesture.isOverTarget(800f, 100f, 0, 100))      // not laid out yet
    }
}
