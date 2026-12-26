package com.madmax.player.core.ui

/**
 * Style options of the Proxima-inspired skin (Settings > Appearance, shown while that skin is on).
 *
 * MadMax's own option set and values. The Proxima skin add-on was used only as a list of the
 * kinds of things a skin lets you change; no names, values or resources were taken from it.
 * Every default reproduces the skin's first release, so nothing changes until the user picks.
 */
object ProximaOptions {

    // Proxima-inspired Now Playing layout variant.
    const val LAYOUT_ZENITH = 0
    const val LAYOUT_LYNX = 1
    val PLAYER_LAYOUTS = intArrayOf(LAYOUT_ZENITH, LAYOUT_LYNX)

    // Background gradient strength (how much of the cover colour shows).
    const val GRADIENT_SOFT = 0
    const val GRADIENT_MEDIUM = 1
    const val GRADIENT_STRONG = 2
    val GRADIENT_STRENGTHS = intArrayOf(GRADIENT_SOFT, GRADIENT_MEDIUM, GRADIENT_STRONG)

    // Background gradient direction.
    const val DIRECTION_VERTICAL = 0
    const val DIRECTION_DIAGONAL = 1
    const val DIRECTION_RADIAL = 2
    val GRADIENT_DIRECTIONS = intArrayOf(DIRECTION_VERTICAL, DIRECTION_DIAGONAL, DIRECTION_RADIAL)

    // Artwork corners on the player.
    const val CORNERS_SQUARE = 0
    const val CORNERS_SMALL = 1
    const val CORNERS_MEDIUM = 2
    const val CORNERS_LARGE = 3
    val ART_CORNERS = intArrayOf(CORNERS_SQUARE, CORNERS_SMALL, CORNERS_MEDIUM, CORNERS_LARGE)

    // Play / previous / next button backgrounds.
    const val BUTTONS_CIRCLES = 0
    const val BUTTONS_ROUNDED_SQUARES = 1
    const val BUTTONS_PLAY_ONLY = 2
    const val BUTTONS_PLAIN = 3
    val BUTTON_STYLES = intArrayOf(BUTTONS_CIRCLES, BUTTONS_ROUNDED_SQUARES, BUTTONS_PLAY_ONLY, BUTTONS_PLAIN)

    // Play / previous / next button size.
    const val SIZE_SMALL = 0
    const val SIZE_MEDIUM = 1
    const val SIZE_LARGE = 2
    val BUTTON_SIZES = intArrayOf(SIZE_SMALL, SIZE_MEDIUM, SIZE_LARGE)

    // Seek bar on the player.
    const val SEEK_WAVE = 0
    const val SEEK_LINE = 1
    val SEEK_STYLES = intArrayOf(SEEK_WAVE, SEEK_LINE)

    // Player bottom bar (Library, Equalizer, Search, Menu).
    const val NAV_FLOATING = 0
    const val NAV_FULL_WIDTH = 1
    const val NAV_TRANSPARENT = 2
    val NAV_STYLES = intArrayOf(NAV_FLOATING, NAV_FULL_WIDTH, NAV_TRANSPARENT)

    // Icon tiles in the library list.
    const val ICONS_ROUNDED = 0
    const val ICONS_CIRCLE = 1
    const val ICONS_PLAIN = 2
    val LIBRARY_ICONS = intArrayOf(ICONS_ROUNDED, ICONS_CIRCLE, ICONS_PLAIN)

    // Mini player shape.
    const val MINI_PILL = 0
    const val MINI_APP = 1
    val MINI_PLAYERS = intArrayOf(MINI_PILL, MINI_APP)

    private fun orDefault(value: Int, choices: IntArray, default: Int) = if (value in choices) value else default

    fun layoutOrDefault(v: Int) = orDefault(v, PLAYER_LAYOUTS, LAYOUT_ZENITH)
    fun gradientStrengthOrDefault(v: Int) = orDefault(v, GRADIENT_STRENGTHS, GRADIENT_MEDIUM)
    fun gradientDirectionOrDefault(v: Int) = orDefault(v, GRADIENT_DIRECTIONS, DIRECTION_VERTICAL)
    fun artCornersOrDefault(v: Int) = orDefault(v, ART_CORNERS, CORNERS_MEDIUM)
    fun buttonStyleOrDefault(v: Int) = orDefault(v, BUTTON_STYLES, BUTTONS_PLAIN)
    fun buttonSizeOrDefault(v: Int) = orDefault(v, BUTTON_SIZES, SIZE_LARGE)
    fun seekStyleOrDefault(v: Int) = orDefault(v, SEEK_STYLES, SEEK_LINE)
    fun navStyleOrDefault(v: Int) = orDefault(v, NAV_STYLES, NAV_FLOATING)
    fun libraryIconsOrDefault(v: Int) = orDefault(v, LIBRARY_ICONS, ICONS_ROUNDED)
    fun miniPlayerOrDefault(v: Int) = orDefault(v, MINI_PLAYERS, MINI_APP)

    /** How far the top and middle of the gradient blend towards the cover colour (0..1). */
    fun gradientMix(strength: Int): FloatArray = when (gradientStrengthOrDefault(strength)) {
        GRADIENT_SOFT -> floatArrayOf(0.40f, 0.16f)
        GRADIENT_STRONG -> floatArrayOf(0.82f, 0.46f)
        else -> floatArrayOf(0.62f, 0.28f)
    }

    fun artCornerDp(corners: Int): Float = when (artCornersOrDefault(corners)) {
        CORNERS_SQUARE -> 0f
        CORNERS_SMALL -> 12f
        CORNERS_LARGE -> 48f
        else -> 24f
    }

    /** Corner radius of a button as a fraction of half its side: 1 = circle. */
    fun buttonCornerFactor(style: Int): Float =
            if (buttonStyleOrDefault(style) == BUTTONS_ROUNDED_SQUARES) 0.42f else 1f

    fun buttonHasBackground(style: Int, isPlay: Boolean): Boolean = when (buttonStyleOrDefault(style)) {
        BUTTONS_PLAY_ONLY -> isPlay
        BUTTONS_PLAIN -> false
        else -> true
    }

    fun buttonScale(size: Int): Float = when (buttonSizeOrDefault(size)) {
        SIZE_SMALL -> 0.74f
        SIZE_MEDIUM -> 0.87f
        else -> 1f
    }
}
