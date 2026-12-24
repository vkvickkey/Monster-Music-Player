package com.madmax.player.core.ui

import kotlin.math.roundToInt

/**
 * The two looks MadMax ships: the Poweramp-style UI (default, each screen set on its own in
 * Settings) and the Proxima-inspired skin (its own player screen, gradient background and
 * library rows). MadMax's own layouts; Poweramp/Proxima are only the design reference.
 */
object Skins {
    const val SKIN_POWERAMP = 0
    const val SKIN_PROXIMA = 1
    val SKINS = intArrayOf(SKIN_POWERAMP, SKIN_PROXIMA)

    /** Player-interface id of the Proxima player (next free id after the other styles). */
    const val PLAYER_PROXIMA = 5

    fun skinOrDefault(stored: Int): Int = if (stored in SKINS) stored else SKIN_POWERAMP

    /** The player screen to show: the Proxima skin always uses its own; otherwise the user's choice. */
    fun playerStyle(skin: Int, chosenStyle: Int): Int =
        if (skin == SKIN_PROXIMA) PLAYER_PROXIMA else chosenStyle

    /** Background when switching skin: Proxima starts on the album-colour gradient; Plain is kept. */
    fun backdropAfterSwitch(newSkin: Int, current: Int): Int = when {
        current == PlayerBackdrop.STYLE_PLAIN -> current
        newSkin == SKIN_PROXIMA -> PlayerBackdrop.STYLE_GRADIENT
        current == PlayerBackdrop.STYLE_GRADIENT -> PlayerBackdrop.STYLE_BLUR
        else -> current
    }
}

/** Picks a colour from album-art pixels for the gradient background. */
object ArtColor {

    /**
     * The most common vivid colour (hue buckets weighted by saturation); if the art is all
     * grey, its average; [fallback] when there are no opaque pixels.
     */
    fun pick(pixels: IntArray, fallback: Int): Int {
        val buckets = 36
        val weight = DoubleArray(buckets)
        val sumR = DoubleArray(buckets); val sumG = DoubleArray(buckets); val sumB = DoubleArray(buckets)
        var avgR = 0L; var avgG = 0L; var avgB = 0L; var opaque = 0
        for (p in pixels) {
            if ((p ushr 24) < 128) continue
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            avgR += r; avgG += g; avgB += b; opaque++
            val max = maxOf(r, g, b); val min = minOf(r, g, b)
            if (max == 0) continue
            val sat = (max - min).toDouble() / max
            val value = max / 255.0
            if (sat < 0.25 || value < 0.15) continue
            val d = (max - min).toDouble()
            var hue = when (max) {
                r -> 60.0 * (((g - b) / d) % 6.0)
                g -> 60.0 * (((b - r) / d) + 2.0)
                else -> 60.0 * (((r - g) / d) + 4.0)
            }
            if (hue < 0) hue += 360.0
            val i = (hue / 10.0).toInt().coerceIn(0, buckets - 1)
            val w = sat * value
            weight[i] += w; sumR[i] += r * w; sumG[i] += g * w; sumB[i] += b * w
        }
        if (opaque == 0) return fallback
        val best = weight.indices.maxByOrNull { weight[it] } ?: -1
        if (best >= 0 && weight[best] > 0.0) {
            val w = weight[best]
            return rgb((sumR[best] / w).roundToInt(), (sumG[best] / w).roundToInt(), (sumB[best] / w).roundToInt())
        }
        return rgb((avgR / opaque).toInt(), (avgG / opaque).toInt(), (avgB / opaque).toInt())
    }

    private fun rgb(r: Int, g: Int, b: Int): Int =
        (0xFF shl 24) or (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
}
