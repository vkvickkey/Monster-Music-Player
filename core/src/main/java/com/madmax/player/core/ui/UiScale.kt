package com.madmax.player.core.ui

import kotlin.math.roundToInt

/**
 * Interface size (Settings > Configuration > UI scale): makes everything in the app larger
 * or smaller, like Android's display size setting but for MadMax only.
 */
object UiScale {

    const val DEFAULT_PERCENT = 100

    val CHOICES = intArrayOf(80, 85, 90, 95, 100, 105, 110, 115, 120)

    fun isValid(percent: Int) = percent in CHOICES

    /** The screen density to use for [systemDpi] at [percent]; the system value at 100%. */
    fun scaledDpi(systemDpi: Int, percent: Int): Int {
        if (systemDpi <= 0) return systemDpi
        val p = if (isValid(percent)) percent else DEFAULT_PERCENT
        return (systemDpi * p / 100.0).roundToInt().coerceAtLeast(1)
    }
}
