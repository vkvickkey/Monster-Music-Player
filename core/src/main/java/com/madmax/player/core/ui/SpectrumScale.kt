package com.madmax.player.core.ui

/**
 * Scales raw spectrum magnitudes to 0..1 for drawing, against a peak that follows loud
 * passages at once and falls back slowly ([decay] per frame), so quiet music still shows.
 */
class SpectrumScale(private val decay: Float = 0.985f) {
    private var peak = 0f

    fun normalize(raw: FloatArray, out: FloatArray) {
        var max = 0f
        for (i in raw.indices) {
            val v = raw[i]
            if (v.isFinite() && v > max) max = v
        }
        peak = maxOf(max, peak * decay)
        val n = minOf(raw.size, out.size)
        for (i in 0 until n) {
            val v = raw[i]
            out[i] = if (peak <= 1e-9f || !v.isFinite() || v <= 0f) 0f else (v / peak).coerceIn(0f, 1f)
        }
    }
}
