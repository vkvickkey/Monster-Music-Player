package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.core.ui.ProximaOptions
import com.madmax.player.manager.SharedPreferences.getSharedPreferences

/** Style options of the Proxima-inspired skin; values and defaults live in [ProximaOptions]. */
object ProximaPreferences {

    const val PLAYER_LAYOUT = "proxima_player_layout"
    const val GRADIENT_STRENGTH = "proxima_gradient_strength"
    const val GRADIENT_DIRECTION = "proxima_gradient_direction"
    const val ART_CORNERS = "proxima_art_corners"
    const val BUTTON_STYLE = "proxima_button_style"
    const val BUTTON_SIZE = "proxima_button_size"
    const val SEEK_STYLE = "proxima_seek_style"
    const val NAV_STYLE = "proxima_nav_style"
    const val LIBRARY_ICONS = "proxima_library_icons"
    const val MINI_PLAYER = "proxima_mini_player"

    /** Keys that change how the Proxima player screen looks. */
    val PLAYER_KEYS = setOf(PLAYER_LAYOUT, GRADIENT_STRENGTH, GRADIENT_DIRECTION, ART_CORNERS, BUTTON_STYLE,
            BUTTON_SIZE, SEEK_STYLE, NAV_STYLE)

    private fun get(key: String, default: Int) = getSharedPreferences().getInt(key, default)
    private fun set(key: String, value: Int) = getSharedPreferences().edit { putInt(key, value) }

    fun getPlayerLayout() = ProximaOptions.layoutOrDefault(get(PLAYER_LAYOUT, ProximaOptions.LAYOUT_ZENITH))
    fun setPlayerLayout(v: Int) = set(PLAYER_LAYOUT, ProximaOptions.layoutOrDefault(v))

    fun getGradientStrength() = ProximaOptions.gradientStrengthOrDefault(get(GRADIENT_STRENGTH, ProximaOptions.GRADIENT_MEDIUM))
    fun setGradientStrength(v: Int) = set(GRADIENT_STRENGTH, ProximaOptions.gradientStrengthOrDefault(v))

    fun getGradientDirection() = ProximaOptions.gradientDirectionOrDefault(get(GRADIENT_DIRECTION, ProximaOptions.DIRECTION_VERTICAL))
    fun setGradientDirection(v: Int) = set(GRADIENT_DIRECTION, ProximaOptions.gradientDirectionOrDefault(v))

    fun getArtCorners() = ProximaOptions.artCornersOrDefault(get(ART_CORNERS, ProximaOptions.CORNERS_MEDIUM))
    fun setArtCorners(v: Int) = set(ART_CORNERS, ProximaOptions.artCornersOrDefault(v))

    fun getButtonStyle() = ProximaOptions.buttonStyleOrDefault(get(BUTTON_STYLE, ProximaOptions.BUTTONS_PLAIN))
    fun setButtonStyle(v: Int) = set(BUTTON_STYLE, ProximaOptions.buttonStyleOrDefault(v))

    fun getButtonSize() = ProximaOptions.buttonSizeOrDefault(get(BUTTON_SIZE, ProximaOptions.SIZE_LARGE))
    fun setButtonSize(v: Int) = set(BUTTON_SIZE, ProximaOptions.buttonSizeOrDefault(v))

    fun getSeekStyle() = ProximaOptions.seekStyleOrDefault(get(SEEK_STYLE, ProximaOptions.SEEK_LINE))
    fun setSeekStyle(v: Int) = set(SEEK_STYLE, ProximaOptions.seekStyleOrDefault(v))

    fun getNavStyle() = ProximaOptions.navStyleOrDefault(get(NAV_STYLE, ProximaOptions.NAV_FLOATING))
    fun setNavStyle(v: Int) = set(NAV_STYLE, ProximaOptions.navStyleOrDefault(v))

    fun getLibraryIcons() = ProximaOptions.libraryIconsOrDefault(get(LIBRARY_ICONS, ProximaOptions.ICONS_ROUNDED))
    fun setLibraryIcons(v: Int) = set(LIBRARY_ICONS, ProximaOptions.libraryIconsOrDefault(v))

    fun getMiniPlayer() = ProximaOptions.miniPlayerOrDefault(get(MINI_PLAYER, ProximaOptions.MINI_APP))
    fun setMiniPlayer(v: Int) = set(MINI_PLAYER, ProximaOptions.miniPlayerOrDefault(v))
}
