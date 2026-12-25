package com.madmax.player.utils.queuedrag

import android.content.ClipData
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Point
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.RecyclerView
import com.madmax.player.R
import com.madmax.player.theme.managers.ThemeManager

/**
 * Drag-to-queue for one list. It only watches touches; a touch becomes a queue drag only when
 * the finger moves clearly to the right over a row its adapter offers ([QueueDragSource]).
 * Then it takes the touch from the row, so the row's tap (play) and long press (menu) are
 * cancelled, and starts Android's drag and drop with the row as the picture under the finger.
 * Taps, long presses and scrolling work as before; lists whose adapter is not a
 * [QueueDragSource] (the playing queue, settings) are not affected at all.
 */
class QueueDragController private constructor(
        private val onDrop: (QueueDragItem) -> Unit
) : RecyclerView.OnItemTouchListener {

    private var tracking = false
    private var downX = 0f
    private var downY = 0f
    private var row: View? = null
    private var item: QueueDragItem? = null
    private var target: QueueDropTargetView? = null

    override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                reset()
                if (target != null) return false
                val lm = rv.layoutManager ?: return false
                if (!lm.canScrollVertically() || lm.canScrollHorizontally()) return false
                val source = rv.adapter as? QueueDragSource ?: return false
                val child = rv.findChildViewUnder(e.x, e.y) ?: return false
                val position = rv.getChildAdapterPosition(child)
                if (position == RecyclerView.NO_POSITION) return false
                item = source.queueDragItem(position) ?: return false
                row = child
                downX = e.x
                downY = e.y
                tracking = true
            }
            MotionEvent.ACTION_POINTER_DOWN -> reset()
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                val slop = ViewConfiguration.get(rv.context).scaledTouchSlop.toFloat()
                when (QueueDragGesture.classify(e.x - downX, e.y - downY, slop,
                        rv.scrollState != RecyclerView.SCROLL_STATE_IDLE)) {
                    QueueDragGesture.Decision.WAIT -> Unit
                    QueueDragGesture.Decision.IGNORE -> reset()
                    QueueDragGesture.Decision.START -> {
                        tracking = false
                        startDrag(rv, e)
                        // Taking the touch cancels the row's click and long press either way,
                        // so a drag never plays the song by accident.
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> reset()
        }
        return false
    }

    override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) = Unit

    override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        if (disallowIntercept) reset()
    }

    private fun reset() {
        tracking = false
        row = null
        item = null
    }

    private fun startDrag(rv: RecyclerView, e: MotionEvent) {
        val dragged = row ?: return
        val what = item ?: return
        val root = rv.rootView.findViewById<ViewGroup>(android.R.id.content) ?: return
        reset()

        // The touch point in the target's (content root's) coordinates.
        val rvLoc = IntArray(2).also { rv.getLocationInWindow(it) }
        val rootLoc = IntArray(2).also { root.getLocationInWindow(it) }
        val startX = downX + rvLoc[0] - rootLoc[0]

        val token = Any()
        lateinit var view: QueueDropTargetView
        view = QueueDropTargetView(rv.context, token, startX,
                onDrop = { onDrop(what) },
                onEnded = {
                    dragged.alpha = 1f
                    if (target === view) target = null
                    // Not while Android is still handing out the drag-ended event to the views.
                    root.post { root.removeView(view) }
                })
        target = view
        root.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        val shadow = RowShadow(dragged, (e.x - dragged.left).toInt(), (e.y - dragged.top).toInt())
        val started = dragged.startDragAndDrop(ClipData.newPlainText(CLIP_LABEL, ""), shadow, token, 0)
        if (started) {
            dragged.alpha = 0.35f
        } else {
            view.finish()
        }
    }

    /** The row as the drag picture, on the theme background, held where the finger touched it. */
    private class RowShadow(row: View, private val touchX: Int, private val touchY: Int) : View.DragShadowBuilder(row) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ColorUtils.setAlphaComponent(ThemeManager.theme.viewGroupTheme.backgroundColor, 240)
        }
        private val radius = 12f * row.resources.displayMetrics.density

        override fun onProvideShadowMetrics(outShadowSize: Point, outShadowTouchPoint: Point) {
            val v = view ?: return
            val w = v.width.coerceAtLeast(1)
            val h = v.height.coerceAtLeast(1)
            outShadowSize.set(w, h)
            outShadowTouchPoint.set(touchX.coerceIn(0, w - 1), touchY.coerceIn(0, h - 1))
        }

        override fun onDrawShadow(canvas: Canvas) {
            val v = view ?: return
            canvas.drawRoundRect(RectF(0f, 0f, v.width.toFloat(), v.height.toFloat()), radius, radius, paint)
            val alpha = v.alpha
            v.alpha = 1f
            v.draw(canvas)
            v.alpha = alpha
        }
    }

    companion object {
        private const val CLIP_LABEL = "madmax-queue"

        /**
         * Adds drag-to-queue to every vertical list under [root] (once per list). [onDrop]
         * gets what was dropped on the target, on the main thread.
         */
        fun attachToLists(root: View, onDrop: (QueueDragItem) -> Unit) {
            if (root is RecyclerView && root.getTag(R.id.queue_drag_controller) == null) {
                val controller = QueueDragController(onDrop)
                root.setTag(R.id.queue_drag_controller, controller)
                root.addOnItemTouchListener(controller)
            }
            if (root is ViewGroup) {
                for (i in 0 until root.childCount) attachToLists(root.getChildAt(i), onDrop)
            }
        }
    }
}
