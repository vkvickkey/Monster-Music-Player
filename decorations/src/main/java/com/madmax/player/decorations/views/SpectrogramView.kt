package com.madmax.player.decorations.views

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * Draws a spectrogram: time left to right, frequency bottom to top (linear, 0 to Nyquist),
 * level as colour from dark blue (quiet) through red and yellow to white (loud). The data is a
 * grid of dB levels, one array per time column (see the analysis `SpectrogramBuilder`).
 */
class SpectrogramView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var bitmap: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val src = Rect()
    private val dst = RectF()

    /** Range shown: levels at or below [floorDb] are black, at or above [ceilDb] white. */
    var floorDb = -120f
    var ceilDb = -10f

    fun setSpectrogram(grid: Array<FloatArray>?) {
        bitmap?.recycle()
        bitmap = null
        if (grid != null && grid.isNotEmpty() && grid[0].isNotEmpty()) {
            val w = grid.size
            val h = grid[0].size
            val pixels = IntArray(w * h)
            for (x in 0 until w) {
                val column = grid[x]
                for (y in 0 until h) {
                    // Row 0 of the bitmap is the top, so the highest band goes there.
                    pixels[(h - 1 - y) * w + x] = colorFor(column.getOrElse(y) { floorDb })
                }
            }
            bitmap = Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }
        visibility = if (bitmap != null) VISIBLE else GONE
        invalidate()
    }

    private fun colorFor(db: Float): Int {
        val t = ((db - floorDb) / (ceilDb - floorDb)).coerceIn(0f, 1f)
        // Black → blue → red → yellow → white.
        val r: Float
        val g: Float
        val b: Float
        when {
            t < 0.25f -> { val u = t / 0.25f; r = 0f; g = 0f; b = 0.6f * u }
            t < 0.5f -> { val u = (t - 0.25f) / 0.25f; r = u; g = 0f; b = 0.6f * (1 - u) }
            t < 0.75f -> { val u = (t - 0.5f) / 0.25f; r = 1f; g = u; b = 0f }
            else -> { val u = (t - 0.75f) / 0.25f; r = 1f; g = 1f; b = u }
        }
        return Color.rgb((r * 255).toInt(), (g * 255).toInt(), (b * 255).toInt())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val bmp = bitmap ?: return
        src.set(0, 0, bmp.width, bmp.height)
        dst.set(paddingLeft.toFloat(), paddingTop.toFloat(),
                (width - paddingRight).toFloat(), (height - paddingBottom).toFloat())
        canvas.drawBitmap(bmp, src, dst, paint)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        bitmap?.recycle()
        bitmap = null
    }
}
