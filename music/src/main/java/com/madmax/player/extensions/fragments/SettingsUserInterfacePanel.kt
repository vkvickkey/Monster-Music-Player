package com.madmax.player.extensions.fragments

import com.madmax.player.core.playback.PlayerTaps
import com.madmax.player.core.ui.Skins
import android.widget.TextView
import com.madmax.player.R
import com.madmax.player.decorations.popups.PopupMenuItem
import com.madmax.player.decorations.popups.SharedScrollViewPopup
import com.madmax.player.decorations.seekbars.MadMaxSeekbar
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.models.SeekbarState
import com.madmax.player.preferences.PlayerPreferences
import com.madmax.player.preferences.UserInterfacePreferences
import com.madmax.player.ui.preferences.sub.PanelVisibility
import java.util.function.Supplier

/**
 * Rows of the User Interface settings screen, shown by [BasePreferenceFragment.createUserInterfacePanel].
 * Kept in its own file to keep BasePreferenceFragment small; as an extension it reaches the
 * fragment's protected helpers through the `panel…` bridges declared there.
 */
internal fun BasePreferenceFragment.buildUserInterfacePanel(): List<Preference> {
    val preferences = mutableListOf<Preference>()

    val homeHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.home)

    val panelVisibility = Preference(
            title = R.string.panel_visibility,
            summary = R.string.panel_visibility_summary,
            icon = R.drawable.ic_carousel,
            type = PreferenceType.PANEL,
            onPreferenceAction = { _, _ ->
                openFragment(PanelVisibility.newInstance(), PanelVisibility.TAG)
            }
    )

    val homeInterface = Preference(
            title = R.string.change_home_interface,
            summary = R.string.change_home_interface_summary,
            icon = R.drawable.ic_home,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (UserInterfacePreferences.getHomeInterface()) {
                    UserInterfacePreferences.HOME_INTERFACE_DASHBOARD -> getString(R.string.dashboard)
                    UserInterfacePreferences.HOME_INTERFACE_ARTFLOW -> getString(R.string.artflow)
                    UserInterfacePreferences.HOME_INTERFACE_TILED -> getString(R.string.tiled)
                    UserInterfacePreferences.HOME_INTERFACE_SIMPLE -> getString(R.string.simple)
                    UserInterfacePreferences.HOME_INTERFACE_PLAYER -> getString(R.string.home_player)
                    else -> getString(R.string.simple)
                }
            },
            onPreferenceAction = { view, callback ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.home_player, summary = getString(R.string.home_player_desc)),
                                PopupMenuItem(title = R.string.dashboard, summary = getString(R.string.dashboard_desc), isExperimental = true),
                                PopupMenuItem(title = R.string.tiled, summary = getString(R.string.tiled_desc)),
                                PopupMenuItem(title = R.string.artflow, summary = getString(R.string.artflow_desc), isExperimental = true),
                                PopupMenuItem(title = R.string.simple, summary = getString(R.string.simple_desc))
                        ),
                        onMenuItemClick = {
                            when (it) {
                                R.string.home_player -> {
                                    UserInterfacePreferences.setHomeInterface(UserInterfacePreferences.HOME_INTERFACE_PLAYER)
                                    (view as TextView).text = getString(R.string.home_player)
                                }
                                R.string.dashboard -> {
                                    UserInterfacePreferences.setHomeInterface(UserInterfacePreferences.HOME_INTERFACE_DASHBOARD)
                                    (view as TextView).text = getString(R.string.dashboard)
                                }
                                R.string.tiled -> {
                                    UserInterfacePreferences.setHomeInterface(UserInterfacePreferences.HOME_INTERFACE_TILED)
                                    (view as TextView).text = getString(R.string.tiled)
                                }
                                R.string.artflow -> {
                                    UserInterfacePreferences.setHomeInterface(UserInterfacePreferences.HOME_INTERFACE_ARTFLOW)
                                    (view as TextView).text = getString(R.string.artflow)
                                }
                                R.string.simple -> {
                                    UserInterfacePreferences.setHomeInterface(UserInterfacePreferences.HOME_INTERFACE_SIMPLE)
                                    (view as TextView).text = getString(R.string.simple)
                                }
                            }
                        },
                        onDismiss = {

                        }
                ).show()
            }
    )

    val miniPlayerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.miniplayer)

    val miniplayerWidth = Preference(
            title = R.string.miniplayer_width,
            summary = R.string.miniplayer_width_summary,
            icon = -1,
            type = PreferenceType.SLIDER,
            onPreferenceAction = { view, callback ->
                UserInterfacePreferences.setMiniplayerWidth((view as MadMaxSeekbar).getProgress())
            },
            valueProvider = Supplier {
                SeekbarState(
                        position = UserInterfacePreferences.getMiniplayerWidth(),
                        max = UserInterfacePreferences.MAX_LANDSCAPE_MINIPLAYER_WIDTH,
                        min = UserInterfacePreferences.MIN_LANDSCAPE_MINIPLAYER_WIDTH,
                        default = UserInterfacePreferences.DEFAULT_LANDSCAPE_MINIPLAYER_WIDTH,
                        leftLabel = false,
                        rightLabel = false,
                )
            }
    )

    val marginAroundMiniplayerToggle = Preference(
            title = R.string.margin_around_miniplayer,
            summary = R.string.margin_around_miniplayer_summary,
            icon = R.drawable.ic_border_outer,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                UserInterfacePreferences.setMarginAroundMiniplayer((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                UserInterfacePreferences.isMarginAroundMiniplayer()
            }
    )

    val playerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.player)

    val playerInterface = Preference(
            title = R.string.change_player_interface,
            summary = R.string.change_player_interface_summary,
            icon = R.drawable.ic_radio,
            type = PreferenceType.POPUP,
            valueProvider = {
                // The Proxima skin (Settings > Appearance > Skin) has its own player.
                if (UserInterfacePreferences.getSkin() == Skins.SKIN_PROXIMA) getString(R.string.player_style_by_skin)
                else when (UserInterfacePreferences.getPlayerInterface()) {
                    UserInterfacePreferences.PLAYER_INTERFACE_FADED -> getString(R.string.faded)
                    UserInterfacePreferences.PLAYER_INTERFACE_SIMPLE -> getString(R.string.simple)
                    UserInterfacePreferences.PLAYER_INTERFACE_CAROUSEL -> getString(R.string.carousel)
                    UserInterfacePreferences.PLAYER_INTERFACE_FULL_ART -> getString(R.string.full_art)
                    UserInterfacePreferences.PLAYER_INTERFACE_CARD -> getString(R.string.card_player)
                    else -> getString(R.string.simple)
                }
            },
            onPreferenceAction = popup@{ view, callback ->
                // The Proxima skin has its own player; the style is changed by switching skin.
                if (UserInterfacePreferences.getSkin() == Skins.SKIN_PROXIMA) {
                    android.widget.Toast.makeText(requireContext(), R.string.player_style_by_skin_hint,
                            android.widget.Toast.LENGTH_LONG).show()
                    return@popup
                }
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.simple, summary = getString(R.string.simple_ui_desc)),
                                PopupMenuItem(title = R.string.faded, summary = getString(R.string.faded_ui_desc)),
                                PopupMenuItem(title = R.string.carousel, summary = getString(R.string.carousel_ui_desc)),
                                PopupMenuItem(title = R.string.full_art, summary = getString(R.string.full_art_ui_desc)),
                                PopupMenuItem(title = R.string.card_player, summary = getString(R.string.card_ui_desc))
                        ),
                        onMenuItemClick = {
                            when (it) {
                                R.string.simple -> {
                                    UserInterfacePreferences.setPlayerInterface(UserInterfacePreferences.PLAYER_INTERFACE_SIMPLE)
                                    (view as TextView).text = getString(R.string.simple)
                                }
                                R.string.faded -> {
                                    UserInterfacePreferences.setPlayerInterface(UserInterfacePreferences.PLAYER_INTERFACE_FADED)
                                    (view as TextView).text = getString(R.string.faded)
                                }
                                R.string.carousel -> {
                                    UserInterfacePreferences.setPlayerInterface(UserInterfacePreferences.PLAYER_INTERFACE_CAROUSEL)
                                    (view as TextView).text = getString(R.string.carousel)
                                }
                                R.string.full_art -> {
                                    UserInterfacePreferences.setPlayerInterface(UserInterfacePreferences.PLAYER_INTERFACE_FULL_ART)
                                    (view as TextView).text = getString(R.string.full_art)
                                }
                                R.string.card_player -> {
                                    UserInterfacePreferences.setPlayerInterface(UserInterfacePreferences.PLAYER_INTERFACE_CARD)
                                    (view as TextView).text = getString(R.string.card_player)
                                }
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val lyricsToggle = Preference(
            title = R.string.lyrics,
            summary = R.string.show_lyrics_summary,
            icon = R.drawable.ic_lyrics,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                PlayerPreferences.setShowLyrics((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                PlayerPreferences.isShowLyrics()
            }
    )

    val ratingsToggle = Preference(
            title = R.string.star_ratings_on_player,
            summary = R.string.star_ratings_on_player_summary,
            icon = R.drawable.ic_star_16dp,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                PlayerPreferences.setShowRatings((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                PlayerPreferences.isShowRatings()
            }
    )

    val volumeSliderToggle = Preference(
            title = R.string.volume_slider_on_player,
            summary = R.string.volume_slider_on_player_summary,
            icon = R.drawable.ic_volume_up,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                PlayerPreferences.setShowVolumeSlider((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                PlayerPreferences.isShowVolumeSlider()
            }
    )

    val stackMediaControlsToggle = Preference(
            title = R.string.stack_media_controls,
            summary = R.string.stack_media_controls_summary,
            icon = R.drawable.ic_play,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                UserInterfacePreferences.setStackMediaControls((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                UserInterfacePreferences.isStackMediaControls()
            }
    )

    val showForwardAndRewindButtons = Preference(
            title = R.string.show_forward_rewind_buttons,
            summary = R.string.show_forward_rewind_buttons_summary,
            icon = R.drawable.ic_fast_forward,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                UserInterfacePreferences.setForwardRewindButtons((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                UserInterfacePreferences.isForwardRewindButtons()
            }
    )

    val immersiveMode = Preference(
            title = R.string.immersive_mode,
            summary = R.string.immersive_mode_summary,
            icon = R.drawable.ic_fullscreen,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                UserInterfacePreferences.setImmersiveMode((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                UserInterfacePreferences.isImmersiveMode()
            }
    )

    val pagesHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.pages)

    val songsFirstToggle = Preference(
            title = R.string.show_songs_first,
            summary = R.string.show_songs_first_summary,
            icon = R.drawable.ic_sort,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                UserInterfacePreferences.setSongsFirstInPages((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                UserInterfacePreferences.isSongsFirstInPages()
            }
    )

    val applicationHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.application)

    val likeButton = Preference(
            title = R.string.like_icon,
            summary = R.string.like_icon_summary,
            icon = R.drawable.ic_thumb_up,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                UserInterfacePreferences.setLikeIconInsteadOfThumb((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                UserInterfacePreferences.isLikeIconInsteadOfThumb()
            }
    )

    val weatherEffect = Preference(
            title = R.string.weather_effect,
            summary = R.string.weather_effect_summary,
            icon = R.drawable.ic_cloud,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (UserInterfacePreferences.getWeatherEffect()) {
                    UserInterfacePreferences.WEATHER_EFFECT_OFF -> getString(R.string.off)
                    UserInterfacePreferences.WEATHER_EFFECT_AUTO -> getString(R.string.auto)
                    UserInterfacePreferences.WEATHER_EFFECT_WINTER -> getString(R.string.winter)
                    UserInterfacePreferences.WEATHER_EFFECT_AUTUMN -> getString(R.string.autumn)
                    UserInterfacePreferences.WEATHER_EFFECT_SUMMER -> getString(R.string.summer)
                    else -> getString(R.string.auto)
                }
            },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.off),
                                PopupMenuItem(title = R.string.auto),
                                PopupMenuItem(title = R.string.winter),
                                PopupMenuItem(title = R.string.autumn),
                                PopupMenuItem(title = R.string.summer)
                        ),
                        onMenuItemClick = {
                            when (it) {
                                R.string.off -> {
                                    UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_OFF)
                                    (view as TextView).text = getString(R.string.off)
                                }
                                R.string.auto -> {
                                    UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_AUTO)
                                    (view as TextView).text = getString(R.string.auto)
                                }
                                R.string.winter -> {
                                    UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_WINTER)
                                    (view as TextView).text = getString(R.string.winter)
                                }
                                R.string.autumn -> {
                                    UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_AUTUMN)
                                    (view as TextView).text = getString(R.string.autumn)
                                }
                                R.string.summer -> {
                                    UserInterfacePreferences.setWeatherEffect(UserInterfacePreferences.WEATHER_EFFECT_SUMMER)
                                    (view as TextView).text = getString(R.string.summer)
                                }
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    preferences.add(homeHeader)
    preferences.add(panelVisibility)
    preferences.add(homeInterface)
    preferences.add(playerHeader)
    preferences.add(playerInterface)
    preferences.add(ratingsToggle)
    preferences.add(volumeSliderToggle)
    preferences.add(lyricsToggle)
    preferences.add(stackMediaControlsToggle)
    preferences.add(showForwardAndRewindButtons)
    preferences.add(immersiveMode)
    preferences.add(choicePopup(R.string.title_tap_action, R.string.title_tap_action_summary, PlayerTaps.TITLE_TAPS,
            { getString(when (it) {
                PlayerTaps.TITLE_TAP_ALBUM -> R.string.title_tap_album
                PlayerTaps.TITLE_TAP_ARTIST -> R.string.title_tap_artist
                PlayerTaps.TITLE_TAP_QUEUE -> R.string.title_tap_queue
                PlayerTaps.TITLE_TAP_INFO -> R.string.title_tap_info
                else -> R.string.title_tap_none
            }) },
            UserInterfacePreferences::getTitleTapAction, UserInterfacePreferences::setTitleTapAction))
    preferences.add(choicePopup(R.string.previous_restart, R.string.previous_restart_summary,
            PlayerTaps.PREVIOUS_RESTART_CHOICES.map { (it / 1000L).toInt() }.toIntArray(),
            { if (it == 0) getString(R.string.previous_restart_never) else getString(R.string.previous_restart_after, it) },
            { (UserInterfacePreferences.getPreviousRestartMs() / 1000L).toInt() },
            { UserInterfacePreferences.setPreviousRestartMs(it * 1000L) }))
    preferences.add(pagesHeader)
    preferences.add(songsFirstToggle)
    preferences.add(miniPlayerHeader)
    preferences.add(miniplayerWidth)
    preferences.add(marginAroundMiniplayerToggle)
    preferences.add(applicationHeader)
    preferences.add(likeButton)
    preferences.add(weatherEffect)

    return preferences
}

private const val TAG = "BasePreferenceFragment"
