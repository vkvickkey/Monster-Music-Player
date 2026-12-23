package com.madmax.player.core.library

/**
 * Star ratings: [NONE] (no rating) or 1..[MAX] stars. Tapping the star that is already the
 * rating clears it, so a rating can be removed from the player without a menu.
 */
object Rating {

    const val NONE = 0
    const val MAX = 5

    fun clamp(stars: Int): Int = stars.coerceIn(NONE, MAX)

    /** The rating after the user taps star [tapped] (1-based) while the rating is [current]. */
    fun afterTap(current: Int, tapped: Int): Int {
        val target = clamp(tapped)
        return if (target == clamp(current)) NONE else target
    }
}
