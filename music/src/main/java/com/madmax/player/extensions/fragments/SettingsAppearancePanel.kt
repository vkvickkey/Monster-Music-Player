package com.madmax.player.extensions.fragments

import com.madmax.player.core.ui.Skins
import com.madmax.player.preferences.UserInterfacePreferences
import com.madmax.player.core.ui.PlayerBackdrop
import android.widget.TextView
import com.madmax.player.R
import com.madmax.player.decorations.popups.PopupMenuItem
import com.madmax.player.decorations.popups.SharedScrollViewPopup
import com.madmax.player.decorations.seekbars.MadMaxSeekbar
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.models.SeekbarState
import com.madmax.player.preferences.AlbumArtPreferences
import com.madmax.player.preferences.AppearancePreferences
import com.madmax.player.theme.accents.AlbumArt
import com.madmax.player.ui.preferences.sub.AccentColors
import com.madmax.player.ui.preferences.sub.Themes
import com.madmax.player.ui.preferences.sub.TypeFaces
import java.util.Locale
import java.util.function.Supplier

/**
 * Rows of the Appearance settings screen, shown by [BasePreferenceFragment.createAppearancePanel].
 * Kept in its own file to keep BasePreferenceFragment small; as an extension it reaches the
 * fragment's protected helpers through the `panel…` bridges declared there.
 */
internal fun BasePreferenceFragment.buildAppearancePanel(): List<Preference> {
    val preferences = mutableListOf<Preference>()

    val colors = Preference(type = PreferenceType.SUB_HEADER, title = R.string.colors)

    val themes = Preference(
            title = R.string.theme,
            summary = R.string.theme_summary,
            icon = R.drawable.ic_invert,
            type = PreferenceType.PANEL,
            onPreferenceAction = { view, callback ->
                openFragment(Themes.newInstance(), Themes.TAG)
            }
    )

    val accentColor = Preference(
            title = R.string.accent_color,
            summary = R.string.accent_color_summary,
            icon = R.drawable.ic_palette,
            type = PreferenceType.PANEL,
            onPreferenceAction = { view, callback ->
                openFragment(AccentColors.newInstance(), AccentColors.TAG)
            }
    )

    val albumArtPaletteStyle = Preference(
            title = R.string.album_art_palette_style,
            summary = R.string.album_art_palette_style_summary,
            icon = R.drawable.ic_tonality,
            type = PreferenceType.POPUP,
            valueProvider = {
                when (AlbumArtPreferences.getPaletteStyle()) {
                    AlbumArtPreferences.PALETTE_STYLE_PASTEL -> getString(R.string.album_art_palette_style_pastel)
                    AlbumArtPreferences.PALETTE_STYLE_CHIC -> getString(R.string.album_art_palette_style_chic)
                    else -> getString(R.string.album_art_palette_style_retro)
                }
            },
            onPreferenceAction = { view, callback ->
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = listOf(
                                PopupMenuItem(title = R.string.album_art_palette_style_pastel),
                                PopupMenuItem(title = R.string.album_art_palette_style_chic),
                                PopupMenuItem(title = R.string.album_art_palette_style_retro)
                        ),
                        onMenuItemClick = {
                            when (it) {
                                R.string.album_art_palette_style_pastel -> {
                                    AlbumArtPreferences.setPaletteStyle(AlbumArtPreferences.PALETTE_STYLE_PASTEL)
                                    (view as TextView).text = getString(R.string.album_art_palette_style_pastel)
                                }
                                R.string.album_art_palette_style_chic -> {
                                    AlbumArtPreferences.setPaletteStyle(AlbumArtPreferences.PALETTE_STYLE_CHIC)
                                    (view as TextView).text = getString(R.string.album_art_palette_style_chic)
                                }
                                R.string.album_art_palette_style_retro -> {
                                    AlbumArtPreferences.setPaletteStyle(AlbumArtPreferences.PALETTE_STYLE_RETRO)
                                    (view as TextView).text = getString(R.string.album_art_palette_style_retro)
                                }
                            }
                        }
                ).show()
            }
    )

    val font = Preference(
            title = R.string.font,
            type = PreferenceType.SUB_HEADER,
    )

    val typeface = Preference(
            title = R.string.typeface,
            summary = R.string.typeface_summary,
            icon = R.drawable.ic_text_fields,
            type = PreferenceType.PANEL,
            onPreferenceAction = { view, callback ->
                openFragment(TypeFaces.newInstance(), TypeFaces.TAG)
            }
    )

    val header = Preference(type = PreferenceType.SUB_HEADER, title = R.string.appearance)

    val cornerRadius = Preference(
            title = R.string.corner_radius,
            summary = R.string.corner_radius_summary,
            icon = R.drawable.ic_corner,
            type = PreferenceType.SLIDER,
            onPreferenceAction = { view, callback ->
                AppearancePreferences.setCornerRadius((view as MadMaxSeekbar).getProgress())
            },
            valueProvider = Supplier {
                SeekbarState(
                        position = AppearancePreferences.getCornerRadius(),
                        max = AppearancePreferences.MAX_CORNER_RADIUS,
                        min = 0F,
                        default = AppearancePreferences.DEFAULT_CORNER_RADIUS,
                        leftLabel = false,
                        rightLabel = true,
                        rightLabelProvider = { progress, _, _ ->
                            String.format(Locale.getDefault(), "%.1f px", progress)
                        },
                )
            }
    )

    val spacing = Preference(
            title = R.string.vertical_spacing,
            summary = R.string.spacing_summary,
            icon = R.drawable.ic_spacing,
            type = PreferenceType.SLIDER,
            onPreferenceAction = { view, callback ->
                AppearancePreferences.setListSpacing((view as MadMaxSeekbar).getProgress())
            },
            valueProvider = Supplier {
                SeekbarState(
                        position = AppearancePreferences.getListSpacing(),
                        max = AppearancePreferences.MAX_SPACING,
                        min = 0F,
                        default = AppearancePreferences.DEFAULT_SPACING,
                        leftLabel = false,
                        rightLabel = true,
                        rightLabelProvider = { progress, _, _ ->
                            String.format(Locale.getDefault(), "%.1f px", progress)
                        },
                )
            }
    )

    val effects = Preference(type = PreferenceType.SUB_HEADER, title = R.string.effects)

    val shadowEffectToggle = Preference(
            title = R.string.shadow_effect,
            summary = R.string.shadow_effect_summary,
            icon = R.drawable.ic_shadow,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AppearancePreferences.setShadowEffect((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AppearancePreferences.isShadowEffectOn()
            }
    )

    val albumArt = Preference(type = PreferenceType.SUB_HEADER, title = R.string.album_art)

    val albumArtShadows = Preference(
            title = R.string.shadows,
            summary = R.string.album_art_shadows_summary,
            icon = R.drawable.ic_shadow,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AlbumArtPreferences.setShadowEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AlbumArtPreferences.isShadowEnabled()
            }
    )

    val albumArtCorners = Preference(
            title = R.string.rounded_corners,
            summary = R.string.album_art_rounded_corners_summary,
            icon = R.drawable.ic_corner,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AlbumArtPreferences.setRoundedCornersEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AlbumArtPreferences.isRoundedCornersEnabled()
            }
    )

    val albumArtCrop = Preference(
            title = R.string.crop,
            summary = R.string.album_art_crop_summary,
            icon = R.drawable.ic_crop,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AlbumArtPreferences.setCropEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AlbumArtPreferences.isCropEnabled()
            }
    )

    val albumArtGreyscale = Preference(
            title = R.string.greyscale,
            summary = R.string.album_art_greyscale_summary,
            icon = R.drawable.ic_invert,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                AlbumArtPreferences.setGreyscaleEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                AlbumArtPreferences.isGreyscaleEnabled()
            }
    )

    // Skin: the Poweramp-style UI or the Proxima-inspired skin (its own player, gradient, rows).
    preferences.add(choicePopup(R.string.skin, R.string.skin_summary, Skins.SKINS,
            { getString(if (it == Skins.SKIN_PROXIMA) R.string.skin_proxima else R.string.skin_poweramp) },
            UserInterfacePreferences::getSkin,
            { skin ->
                AlbumArtPreferences.setPlayerBackdropStyle(
                        Skins.backdropAfterSwitch(skin, AlbumArtPreferences.getPlayerBackdropStyle()))
                UserInterfacePreferences.setSkin(skin)
                panelRefreshPreferences() // the Player background row may have changed too
            }))
    preferences.add(colors)
    preferences.add(themes)
    preferences.add(accentColor)
    if (AppearancePreferences.getAccentColorName() == AlbumArt.IDENTIFIER) {
        preferences.add(albumArtPaletteStyle)
    }
    preferences.add(font)
    preferences.add(typeface)
    preferences.add(header)
    preferences.add(cornerRadius)
    preferences.add(spacing)
    preferences.add(effects)
    preferences.add(shadowEffectToggle)
    preferences.add(albumArt)
    preferences.add(albumArtShadows)
    preferences.add(albumArtCorners)
    preferences.add(albumArtCrop)
    preferences.add(albumArtGreyscale)
    preferences.add(choicePopup(R.string.player_backdrop, R.string.player_backdrop_summary, PlayerBackdrop.STYLES,
            { getString(when (it) {
                PlayerBackdrop.STYLE_PLAIN -> R.string.player_backdrop_plain
                PlayerBackdrop.STYLE_GRADIENT -> R.string.player_backdrop_gradient
                else -> R.string.player_backdrop_blur
            }) },
            AlbumArtPreferences::getPlayerBackdropStyle, AlbumArtPreferences::setPlayerBackdropStyle))
    preferences.add(choicePopup(R.string.player_backdrop_strength, R.string.player_backdrop_strength_summary, PlayerBackdrop.STRENGTHS,
            { getString(when (it) {
                PlayerBackdrop.STRENGTH_LIGHT -> R.string.strength_light
                PlayerBackdrop.STRENGTH_STRONG -> R.string.strength_strong
                else -> R.string.strength_medium
            }) },
            AlbumArtPreferences::getPlayerBackdropBlur, AlbumArtPreferences::setPlayerBackdropBlur))

    return preferences
}

private const val TAG = "BasePreferenceFragment"
