package com.madmax.player.ui.player

import android.content.SharedPreferences
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.madmax.player.R
import com.madmax.player.core.ui.ProximaOptions
import com.madmax.player.decorations.seekbars.WaveformSeekbar
import com.madmax.player.decorations.views.MadMaxMediaControls
import com.madmax.player.preferences.ProximaPreferences
import dagger.hilt.android.AndroidEntryPoint

/**
 * The player of the Proxima-inspired skin (Settings > Appearance > Skin): square rounded
 * artwork, thin seek bar with times, big centred title, format pill, a row of small buttons,
 * large plain transport (previous, rewind, play, forward, next), volume and the bottom bar,
 * over the blurred artwork. MadMax's own layout; behaviour is [CardStylePlayer]'s.
 * The skin's style options ([ProximaPreferences]) are applied here and live on change.
 */
@AndroidEntryPoint
class ProximaPlayer : CardStylePlayer() {

    override val layoutRes: Int = R.layout.fragment_player_proxima

    /** The bottom bar holder's margins from the layout (portrait and landscape differ). */
    private var navMargins: IntArray? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val root = super.onCreateView(inflater, container, savedInstanceState)
        // Before the shared player starts loading: with the Line bar no waveform is decoded.
        applySeekStyle()
        return root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        applyStyleOptions()
    }

    private fun applySeekStyle() {
        val style = if (ProximaPreferences.getSeekStyle() == ProximaOptions.SEEK_LINE) {
            WaveformSeekbar.BAR_STYLE_FLAT
        } else {
            WaveformSeekbar.BAR_STYLE_WAVEFORM
        }
        // Changed only when the player is (re)created: switching back to Wave on a live bar
        // would leave it without a loaded waveform until the next song.
        if (binding.seekbar.barStyle != style && view == null) binding.seekbar.barStyle = style
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        if (key in ProximaPreferences.PLAYER_KEYS && view != null) {
            applyStyleOptions()
        }
    }

    private fun applyStyleOptions() {
        val density = resources.displayMetrics.density

        // Artwork corners: the card clips the artwork to its background's outline.
        binding.artCard.background = GradientDrawable().apply {
            cornerRadius = ProximaOptions.artCornerDp(ProximaPreferences.getArtCorners()) * density
            setColor(ART_CARD_COLOR)
        }
        binding.artCard.invalidateOutline()

        // Play / previous / next buttons.
        val style = ProximaPreferences.getButtonStyle()
        binding.mediaControls.buttonCornerFactor = ProximaOptions.buttonCornerFactor(style)
        binding.mediaControls.backgroundMode = when {
            !ProximaOptions.buttonHasBackground(style, isPlay = true) -> MadMaxMediaControls.BACKGROUND_NONE
            !ProximaOptions.buttonHasBackground(style, isPlay = false) -> MadMaxMediaControls.BACKGROUND_PLAY_ONLY
            else -> MadMaxMediaControls.BACKGROUND_ALL
        }
        binding.mediaControls.buttonsSizePercent = ProximaOptions.buttonScale(ProximaPreferences.getButtonSize())
        binding.mediaControls.skipButtonsOutside = true

        applyNavStyle(density)
    }

    private fun applyNavStyle(density: Float) {
        val nav = binding.root.findViewById<View>(R.id.proxima_nav) ?: return
        val lp = nav.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val original = navMargins ?: intArrayOf(lp.leftMargin, lp.topMargin, lp.rightMargin, lp.bottomMargin)
            .also { navMargins = it }

        when (ProximaPreferences.getNavStyle()) {
            ProximaOptions.NAV_FULL_WIDTH -> {
                val r = NAV_CORNER_DP * density
                nav.background = GradientDrawable().apply {
                    // Rounded top only: the bar sits on the bottom edge.
                    cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
                    setColor(NAV_COLOR)
                }
                lp.setMargins(0, original[1], 0, 0)
            }
            ProximaOptions.NAV_TRANSPARENT -> {
                nav.background = null
                lp.setMargins(original[0], original[1], original[2], original[3])
            }
            else -> {
                nav.setBackgroundResource(R.drawable.bg_proxima_nav)
                lp.setMargins(original[0], original[1], original[2], original[3])
            }
        }
        nav.layoutParams = lp
    }

    companion object {
        /** Same fills as bg_proxima_art / bg_proxima_nav. */
        private const val ART_CARD_COLOR = 0x33000000
        private const val NAV_COLOR = 0x29000000
        private const val NAV_CORNER_DP = 28f

        fun newInstance(): ProximaPlayer {
            val fragment = ProximaPlayer()
            fragment.arguments = Bundle()
            return fragment
        }

        const val TAG = "ProximaPlayer"
    }
}
