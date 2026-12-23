package com.madmax.player.ui.player

import com.madmax.player.extensions.fragments.BasePlayerFragment
import com.madmax.player.preferences.UserInterfacePreferences

/** The one place that turns a player-interface setting into its player screen. */
object PlayerStyles {

    fun create(style: Int): BasePlayerFragment = when (style) {
        UserInterfacePreferences.PLAYER_INTERFACE_FADED -> PlayerFaded.newInstance()
        UserInterfacePreferences.PLAYER_INTERFACE_CAROUSEL -> CarouselPlayer.newInstance()
        UserInterfacePreferences.PLAYER_INTERFACE_FULL_ART -> PlayerFullArt.newInstance()
        UserInterfacePreferences.PLAYER_INTERFACE_CARD -> PlayerCard.newInstance()
        else -> SimplePlayer.newInstance()
    }
}
