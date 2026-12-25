package com.madmax.player.utils.queuedrag

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.text.TextPaint
import android.util.TypedValue
import android.view.DragEvent
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.madmax.player.R
import com.madmax.player.theme.managers.ThemeManager

/**
 * The "Add to queue" target. It covers the screen only while a song is being dragged (added by
 * [QueueDragController] just before the drag starts and removed when it ends), so it sees every
 * move of the drag. It draws a panel at the right edge that slides in as the finger moves right
 * (see [QueueDragGesture]) and lights up while a release would add the song.
 *
 * A release anywhere else is refused, so Android animates the song back to its row and nothing
 * changes. Drags that are not MadMax queue drags (text from a search box, say) are ignored.
 */
@SuppressLint("ViewConstructor")
class QueueDropTargetView(
        context: Context,
        private val token: Any,
        /** Where the touch began, in this view's coordinates. */
        private val downX: Float,
        private val onDrop: () -> Unit,
        private val onEnded: () -> Unit
) : View(context) {

    private val density = resources.displayMetrics.density
    private val minPanelPx = (MIN_PANEL_DP * density).toInt()
    private val corner = 20f * density

    private var pointerX = downX
    private var hovering = false
    private var ended = false

    private val accent = ThemeManager.accent.primaryAccentColor
    private val background = ThemeManager.theme.viewGroupTheme.backgroundColor

    private val panelPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, resources.displayMetrics)
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val icon: Drawable? = ContextCompat.getDrawable(context, R.drawable.ic_add_to_queue)?.mutate()
    private val label = context.getString(R.string.queue_drag_add)
    private val panel = RectF()

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setOnDragListener { _, event -> handle(event) }
    }

    private fun isOurs(event: DragEvent): Boolean = event.localState === token

    private fun handle(event: DragEvent): Boolean {
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> return isOurs(event)
            DragEvent.ACTION_DRAG_ENTERED, DragEvent.ACTION_DRAG_LOCATION -> {
                if (!isOurs(event)) return false
                moveTo(event.x)
                return true
            }
            DragEvent.ACTION_DRAG_EXITED -> {
                setHovering(false)
                return true
            }
            DragEvent.ACTION_DROP -> {
                if (!isOurs(event)) return false
                moveTo(event.x)
                val accepted = QueueDragGesture.isOverTarget(event.x, downX, width, minPanelPx)
                if (accepted) onDrop()
                return accepted
            }
            DragEvent.ACTION_DRAG_ENDED -> {
                finish()
                return true
            }
        }
        return false
    }

    private fun moveTo(x: Float) {
        pointerX = x
        setHovering(QueueDragGesture.isOverTarget(x, downX, width, minPanelPx))
        invalidate()
    }

    private fun setHovering(over: Boolean) {
        if (over == hovering) return
        hovering = over
        if (over) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }

    /** Called once when the drag ends, however it ends. */
    fun finish() {
        if (ended) return
        ended = true
        onEnded()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0) return
        val reveal = QueueDragGesture.revealFraction(pointerX, downX, width)
        if (reveal <= 0f) return
        val pw = QueueDragGesture.panelWidth(width, minPanelPx).toFloat()
        val inset = 8f * density
        val left = width - pw * reveal + inset
        panel.set(left, inset, width + corner, height - inset)

        panelPaint.color = if (hovering) accent else ColorUtils.setAlphaComponent(background, 235)
        strokePaint.color = accent
        canvas.drawRoundRect(panel, corner, corner, panelPaint)
        canvas.drawRoundRect(panel, corner, corner, strokePaint)

        val content = if (hovering) background else accent
        val cx = left + (pw - inset) / 2f
        val cy = height / 2f
        val iconSize = (32f * density).toInt()
        icon?.let {
            it.setTint(content)
            it.setBounds((cx - iconSize / 2).toInt(), (cy - iconSize).toInt(), (cx + iconSize / 2).toInt(), cy.toInt())
            it.draw(canvas)
        }
        textPaint.color = content
        canvas.drawText(label, cx, cy + textPaint.textSize * 1.6f, textPaint)
    }

    companion object {
        const val MIN_PANEL_DP = 112
    }
}
