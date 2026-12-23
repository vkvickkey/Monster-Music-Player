package com.madmax.player.theme.themes.dark

import com.madmax.player.theme.data.MaterialYou
import com.madmax.player.theme.models.IconTheme
import com.madmax.player.theme.models.SwitchTheme
import com.madmax.player.theme.models.TextViewTheme
import com.madmax.player.theme.models.Theme
import com.madmax.player.theme.models.ViewGroupTheme

class MaterialYouDark : Theme() {
    init {
        setTextViewTheme(TextViewTheme(
                MaterialYou.headingTextColorDark,
                MaterialYou.primaryTextColorDark,
                MaterialYou.secondaryTextColorDark,
                MaterialYou.tertiaryTextColorDark,
                MaterialYou.quaternaryTextColorDark
        ))

        setViewGroupTheme(ViewGroupTheme(
                MaterialYou.backgroundDark,
                MaterialYou.highlightBackgroundDark,
                MaterialYou.selectedBackgroundDark,
                MaterialYou.dividerBackgroundDark,
                MaterialYou.spotColorDark,
        ))

        setSwitchTheme(SwitchTheme(
                MaterialYou.switchOffColorDark
        ))

        setIconTheme(IconTheme(
                MaterialYou.regularIconColorDark,
                MaterialYou.secondaryIconColorDark,
                MaterialYou.highlightBackgroundDark // fallback for disabled icon color
        ))
    }
}