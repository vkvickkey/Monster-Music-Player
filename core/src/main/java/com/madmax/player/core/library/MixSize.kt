package com.madmax.player.core.library

/** How many songs each generated mix holds. */
object MixSize {

    val CHOICES = intArrayOf(20, 50, 100, 150, 200)
    const val DEFAULT = 200

    /** Returns [size] when it is one of [CHOICES], otherwise [DEFAULT]. */
    fun coerce(size: Int): Int = if (size in CHOICES) size else DEFAULT
}
