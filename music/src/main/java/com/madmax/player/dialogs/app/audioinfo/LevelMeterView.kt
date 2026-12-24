package com.madmax.player.dialogs.app.audioinfo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import com.madmax.player.core.audioinfo.MeterBallistics
import java.util.Locale

/**
 * Live output peak meter for Audio Info: one bar each for left and right, filled from
 * -60 dBFS to 0 dBFS, with the level in dB. The last 3 dB turn [hotColor]. The caller feeds
 * it levels in dB with [setLevels]; movement (instant rise, slow fall) is done by the caller.
 */
class LevelMeterView(context: Context) : View(context) {

    private val density = resources.displayMetrics.density
    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f * density }
    private val rect = RectF()
    private var leftDb = MeterBallistics.FLOOR_DB
    private var rightDb = MeterBallistics.FLOOR_DB

    var barColor: Int = 0
    var hotColor: Int = 0xFFE53935.toInt()

    var textColor: Int
        get() = textPaint.color
        set(value) {
            textPaint.color = value
            trackPaint.color = (value and 0x00FFFFFF) or 0x22000000
        }

    fun setLevels(leftDb: Float, rightDb: Float) {
        this.leftDb = leftDb
        this.rightDb = rightDb
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = (40f * density).toInt()
        setMeasuredDimension(getDefaultSize(suggestedMinimumWidth, widthMeasureSpec), h)
    }

    override fun onDraw(canvas: Canvas) {
        drawBar(canvas, "L", leftDb, 4f * density)
        drawBar(canvas, "R", rightDb, 22f * density)
    }

    private fun drawBar(canvas: Canvas, name: String, db: Float, top: Float) {
        val barHeight = 12f * density
        val labelWidth = 16f * density
        val valueWidth = 56f * density
        val left = labelWidth
        val right = width - valueWidth
        if (right <= left) return
        val baseline = top + barHeight - 2f * density
        canvas.drawText(name, 0f, baseline, textPaint)
        val radius = 3f * density
        rect.set(left, top, right, top + barHeight)
        canvas.drawRoundRect(rect, radius, radius, trackPaint)
        val fill = MeterBallistics.fill(db)
        if (fill > 0f) {
            barPaint.color = if (db > -3f) hotColor else barColor
            rect.set(left, top, left + (right - left) * fill, top + barHeight)
            canvas.drawRoundRect(rect, radius, radius, barPaint)
        }
        val text = if (db <= MeterBallistics.FLOOR_DB) "—"
        else String.format(Locale.US, "%.1f dB", db)
        canvas.drawText(text, right + 6f * density, baseline, textPaint)
    }
}
