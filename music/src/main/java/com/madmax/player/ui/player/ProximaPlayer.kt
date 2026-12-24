package com.madmax.player.ui.player

import android.os.Bundle
import com.madmax.player.R
import dagger.hilt.android.AndroidEntryPoint

/**
 * The player of the Proxima-inspired skin (Settings > Appearance > Skin): large rounded
 * artwork, centred title, wave seek bar, transport in a rounded panel and a floating bottom
 * bar, over the album-colour gradient. MadMax's own layout; behaviour is [CardStylePlayer]'s.
 */
@AndroidEntryPoint
class ProximaPlayer : CardStylePlayer() {

    override val layoutRes: Int = R.layout.fragment_player_proxima

    companion object {
        fun newInstance(): ProximaPlayer {
            val fragment = ProximaPlayer()
            fragment.arguments = Bundle()
            return fragment
        }

        const val TAG = "ProximaPlayer"
    }
}
