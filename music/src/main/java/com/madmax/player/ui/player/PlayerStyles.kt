package com.madmax.player.ui.player

import com.madmax.player.core.ui.Skins
import com.madmax.player.extensions.fragments.BasePlayerFragment
import com.madmax.player.preferences.UserInterfacePreferences

/** The one place that turns a player-interface setting into its player screen. */
object PlayerStyles {

    /**
     * The player for [style] (the Player style setting). The Proxima skin
     * (Settings > Appearance > Skin) replaces it with its own player screen.
     */
    fun create(style: Int): BasePlayerFragment = when (Skins.playerStyle(UserInterfacePreferences.getSkin(), style)) {
        Skins.PLAYER_PROXIMA -> ProximaPlayer.newInstance()
        UserInterfacePreferences.PLAYER_INTERFACE_FADED -> PlayerFaded.newInstance()
        UserInterfacePreferences.PLAYER_INTERFACE_CAROUSEL -> CarouselPlayer.newInstance()
        UserInterfacePreferences.PLAYER_INTERFACE_FULL_ART -> PlayerFullArt.newInstance()
        UserInterfacePreferences.PLAYER_INTERFACE_CARD -> PlayerCard.newInstance()
        else -> SimplePlayer.newInstance()
    }
}
