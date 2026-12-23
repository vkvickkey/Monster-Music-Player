package com.madmax.player.theme.themes.light

import com.madmax.player.theme.data.AlbumArtData
import com.madmax.player.theme.models.IconTheme
import com.madmax.player.theme.models.SwitchTheme
import com.madmax.player.theme.models.TextViewTheme
import com.madmax.player.theme.models.Theme
import com.madmax.player.theme.models.ViewGroupTheme

/**
 * A light theme whose colors are derived from the dominant hue of the current album art.
 * All values are sourced from [AlbumArtData], which must be populated via
 * [AlbumArtData.populate] before this theme is applied.
 *
 * Falls back to values matching [LightTheme] until a palette has been extracted.
 *
 * @author Hamza417
 */
class AlbumArtLight : Theme() {
    init {
        setTextViewTheme(
                TextViewTheme(
                        AlbumArtData.headingTextColor,
                        AlbumArtData.primaryTextColor,
                        AlbumArtData.secondaryTextColor,
                        AlbumArtData.tertiaryTextColor,
                        AlbumArtData.quaternaryTextColor
                )
        )

        setViewGroupTheme(
                ViewGroupTheme(
                        AlbumArtData.background,
                        AlbumArtData.highlightBackground,
                        AlbumArtData.selectedBackground,
                        AlbumArtData.dividerBackground,
                        AlbumArtData.spotColor
                )
        )

        setSwitchTheme(SwitchTheme(AlbumArtData.switchOffColor))

        setIconTheme(
                IconTheme(
                        AlbumArtData.regularIconColor,
                        AlbumArtData.secondaryIconColor,
                        AlbumArtData.disabledIconColor
                )
        )
    }
}

