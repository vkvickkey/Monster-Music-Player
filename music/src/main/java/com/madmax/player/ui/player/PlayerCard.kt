package com.madmax.player.ui.player

import android.os.Bundle
import com.madmax.player.R
import dagger.hilt.android.AndroidEntryPoint

/**
 * "Card" player: artwork on a rounded card with star ratings, a flat progress bar, queue
 * position, an optional media volume slider and a four-icon bottom bar. All behaviour is in
 * [CardStylePlayer].
 */
@AndroidEntryPoint
class PlayerCard : CardStylePlayer() {

    override val layoutRes: Int = R.layout.fragment_player_card

    companion object {
        fun newInstance(): PlayerCard {
            val fragment = PlayerCard()
            fragment.arguments = Bundle()
            return fragment
        }

        const val TAG = "PlayerCard"
    }
}
