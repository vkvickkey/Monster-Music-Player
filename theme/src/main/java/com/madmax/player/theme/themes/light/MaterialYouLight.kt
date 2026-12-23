package com.madmax.player.theme.themes.light

import com.madmax.player.theme.data.MaterialYou
import com.madmax.player.theme.models.IconTheme
import com.madmax.player.theme.models.SwitchTheme
import com.madmax.player.theme.models.TextViewTheme
import com.madmax.player.theme.models.Theme
import com.madmax.player.theme.models.ViewGroupTheme

class MaterialYouLight : Theme() {
    init {
        textViewTheme = TextViewTheme(
                MaterialYou.headingTextColor,
                MaterialYou.primaryTextColor,
                MaterialYou.secondaryTextColor,
                MaterialYou.tertiaryTextColor,
                MaterialYou.quaternaryTextColor
        )

        viewGroupTheme = ViewGroupTheme(
                MaterialYou.background,
                MaterialYou.highlightBackground,
                MaterialYou.selectedBackground,
                MaterialYou.dividerBackground,
                MaterialYou.spotColor
        )

        switchTheme = SwitchTheme(
                MaterialYou.switchOffColor
        )

        iconTheme = IconTheme(
                MaterialYou.regularIconColor,
                MaterialYou.secondaryIconColor,
                MaterialYou.highlightBackground // fallback for disabled icon color
        )
    }
}