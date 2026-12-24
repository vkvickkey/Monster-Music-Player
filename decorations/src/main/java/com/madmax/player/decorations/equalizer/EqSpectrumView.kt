package com.madmax.player.decorations.equalizer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import com.madmax.player.core.ui.SpectrumScale
import com.madmax.player.theme.managers.ThemeManager
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A faint live spectrum drawn behind the equalizer sliders, Poweramp-style. Fed by the
 * visualizer's twin buffers ([bufferA]/[bufferB]/[isBufferAFront]): the audio thread writes
 * the back buffer, flips the flag and invalidates this view. Bass on the left, treble right.
 */
class EqSpectrumView @JvmOverloads constructor(
        context: Context,
        attrs: AttributeSet? = null,
        defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    val bufferA = FloatArray(BANDS)
    val bufferB = FloatArray(BANDS)
    val isBufferAFront = AtomicBoolean(true)

    private val scale = SpectrumScale()
    private val levels = FloatArray(BANDS)
    private val smooth = FloatArray(BANDS)
    private val path = Path()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val front = if (isBufferAFront.get()) bufferA else bufferB
        scale.normalize(front, levels)
        var any = false
        for (i in 0 until BANDS) {
            // Rise fast, fall gently, so it reads as a soft moving shape, not flicker.
            smooth[i] = if (levels[i] > smooth[i]) levels[i] else smooth[i] * 0.85f + levels[i] * 0.15f
            if (smooth[i] > 0.01f) any = true
        }
        if (!any || width == 0 || height == 0) return

        fill.color = ColorUtils.setAlphaComponent(ThemeManager.accent.primaryAccentColor, 46)
        val w = width.toFloat()
        val h = height.toFloat()
        val step = w / (BANDS - 1)
        path.reset()
        path.moveTo(0f, h)
        for (i in 0 until BANDS) {
            path.lineTo(i * step, h - smooth[i] * h * 0.9f)
        }
        path.lineTo(w, h)
        path.close()
        canvas.drawPath(path, fill)
    }

    companion object {
        /** Matches the visualizer's band count (VisualizerProcessor.BAND_COUNT). */
        const val BANDS = 40
    }
}
