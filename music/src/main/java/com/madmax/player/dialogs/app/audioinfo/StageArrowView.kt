package com.madmax.player.dialogs.app.audioinfo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View

/** A thin vertical line ending in an arrowhead, linking one Audio Info stage to the next. */
class StageArrowView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val head = Path()

    var color: Int
        get() = paint.color
        set(value) {
            paint.color = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val top = 4f * density
        val bottom = height - 3f * density
        if (bottom - top < 8f * density) return
        canvas.drawLine(x, top, x, bottom, paint)
        val wing = 4f * density
        head.reset()
        head.moveTo(x - wing, bottom - wing)
        head.lineTo(x, bottom)
        head.lineTo(x + wing, bottom - wing)
        canvas.drawPath(head, paint)
    }
}
