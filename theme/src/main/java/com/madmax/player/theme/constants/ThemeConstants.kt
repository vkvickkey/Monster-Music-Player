package com.madmax.player.theme.constants

import android.os.Build
import androidx.annotation.RequiresApi

object ThemeConstants {
    const val LIGHT_THEME = 0
    const val DARK_THEME = 1
    const val AMOLED = 2
    const val FOLLOW_SYSTEM = 3
    const val DAY_NIGHT = 4
    const val SLATE = 5
    const val HIGH_CONTRAST_DARK = 6
    const val SOAPSTONE = 7
    const val OIL = 8

    const val HIGH_CONTRAST_LIGHT = 10

    @RequiresApi(Build.VERSION_CODES.S)
    const val MATERIAL_YOU_LIGHT = 11

    @RequiresApi(Build.VERSION_CODES.S)
    const val MATERIAL_YOU_DARK = 12

    /** Light theme that adapts its colors to the current album art's dominant hue. */
    const val ALBUM_ART_LIGHT = 13

    /** Dark theme that adapts its colors to the current album art's dominant hue. */
    const val ALBUM_ART_DARK = 14

    /** Deep graphite theme (#0E0F12) for Proxima-inspired dark surfaces. */
    const val OBSIDIAN = 15

    /** Warm plum-charcoal theme (#161018). */
    const val VELVET_NIGHT = 16

    /** Abyssal teal-navy theme (#0D151A). */
    const val DEEP_OCEAN = 17

    /** Muted moss-charcoal theme (#101613). */
    const val FOREST_DUSK = 18
}