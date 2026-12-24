package com.madmax.player.core.ui

/** The player's background: blurred album art (default), plain theme colour, or album-colour gradient. */
object PlayerBackdrop {
    const val STYLE_BLUR = 0
    const val STYLE_PLAIN = 1
    const val STYLE_GRADIENT = 2
    val STYLES = intArrayOf(STYLE_BLUR, STYLE_GRADIENT, STYLE_PLAIN)

    const val STRENGTH_LIGHT = 0
    const val STRENGTH_MEDIUM = 1
    const val STRENGTH_STRONG = 2
    val STRENGTHS = intArrayOf(STRENGTH_LIGHT, STRENGTH_MEDIUM, STRENGTH_STRONG)

    fun styleOrDefault(stored: Int): Int = if (stored in STYLES) stored else STYLE_BLUR

    /** Stack-blur radius on the 256 px art; medium is the old fixed value. */
    fun blurRadius(strength: Int): Int = when (strength) {
        STRENGTH_LIGHT -> 24
        STRENGTH_STRONG -> 110
        else -> 64
    }
}
