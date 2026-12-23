package com.madmax.player.decorations.views

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.graphics.ColorUtils
import com.madmax.player.core.library.Rating
import com.madmax.player.theme.managers.ThemeManager
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Five tappable stars on a translucent pill. Filled stars use the icon colour, empty ones the
 * same colour faded. Tapping the current rating clears it (see [Rating.afterTap]).
 */
class RatingBarView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var rating: Int = Rating.NONE
        set(value) {
            val v = Rating.clamp(value)
            if (field == v) return
            field = v
            contentDescription = "$v / ${Rating.MAX}"
            invalidate()
        }

    var onRatingChanged: ((Int) -> Unit)? = null

    private val density = resources.displayMetrics.density
    private val starSize = STAR_DP * density
    private val gap = GAP_DP * density
    private val pad = PAD_DP * density
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(110, 0, 0, 0)
    }
    private val starPath = Path()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private val pill = RectF()

    init {
        isClickable = true
        contentDescription = "${Rating.NONE} / ${Rating.MAX}"
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = (pad * 2 + starSize * Rating.MAX + gap * (Rating.MAX - 1)).toInt()
        val h = (pad * 2 + starSize).toInt()
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = height / 2f
        pill.set(0f, 0f, width.toFloat(), height.toFloat())
        canvas.drawRoundRect(pill, r, r, pillPaint)

        val color = ThemeManager.theme.iconTheme.regularIconColor
        val left = (width - (starSize * Rating.MAX + gap * (Rating.MAX - 1))) / 2f
        val cy = height / 2f
        for (i in 0 until Rating.MAX) {
            val cx = left + starSize / 2f + i * (starSize + gap)
            starPaint.color = if (i < rating) color else ColorUtils.setAlphaComponent(color, 90)
            buildStar(cx, cy, starSize / 2f)
            canvas.drawPath(starPath, starPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = event.x
            downY = event.y
            return true
        }
        // A swipe that starts on the stars (e.g. to change songs) must not rate the song.
        val isTap = abs(event.x - downX) < touchSlop && abs(event.y - downY) < touchSlop
                && event.x in 0f..width.toFloat() && event.y in 0f..height.toFloat()
        if (event.actionMasked == MotionEvent.ACTION_MOVE && !isTap) {
            parent?.requestDisallowInterceptTouchEvent(false)
            return false
        }
        if (event.actionMasked == MotionEvent.ACTION_UP && isTap) {
            val left = (width - (starSize * Rating.MAX + gap * (Rating.MAX - 1))) / 2f
            val slot = starSize + gap
            val tapped = (((event.x - left + gap / 2f) / slot).toInt() + 1).coerceIn(1, Rating.MAX)
            rating = Rating.afterTap(rating, tapped)
            onRatingChanged?.invoke(rating)
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    /** A five-pointed star centred on ([cx], [cy]) with outer radius [outer]. */
    private fun buildStar(cx: Float, cy: Float, outer: Float) {
        val inner = outer * 0.45f
        starPath.reset()
        for (k in 0 until 10) {
            val radius = if (k % 2 == 0) outer else inner
            val angle = Math.toRadians((-90 + k * 36).toDouble())
            val x = cx + (radius * cos(angle)).toFloat()
            val y = cy + (radius * sin(angle)).toFloat()
            if (k == 0) starPath.moveTo(x, y) else starPath.lineTo(x, y)
        }
        starPath.close()
    }

    companion object {
        private const val STAR_DP = 20f
        private const val GAP_DP = 8f
        private const val PAD_DP = 8f
    }
}
