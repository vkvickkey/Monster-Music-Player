package com.madmax.player.ui.player

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.madmax.player.core.singletons.AppOrientation
import com.madmax.player.databinding.FragmentPlayerCarouselBinding
import com.madmax.player.databinding.FragmentPlayerFadedWaveformBinding
import com.madmax.player.decorations.highlight.HighlightTextView
import com.madmax.player.decorations.lrc.view.LrcLineView
import com.madmax.player.decorations.pager.CarouselTransformers
import com.madmax.player.decorations.pager.MadMaxPager
import com.madmax.player.decorations.ripple.DynamicRippleImageButton
import com.madmax.player.decorations.seekbars.WaveformSeekbar
import com.madmax.player.decorations.views.FavoriteButton
import com.madmax.player.decorations.views.MadMaxMediaControls
import com.madmax.player.decorations.views.MadMaxVisualizer
import com.madmax.player.decorations.views.FlexStackLayout
import com.madmax.player.extensions.fragments.BasePlayerFragment
import dagger.hilt.android.AndroidEntryPoint

/**
 * Faded player interface. Inflates [FragmentPlayerFadedWaveformBinding] and wires each
 * abstract view property in [BasePlayerFragment] to the corresponding binding field.
 * All playback, seekbar, visualizer, and album-art-pager logic is inherited from the
 * base class.
 *
 * @author Hamza417
 */
@AndroidEntryPoint
class CarouselPlayer : BasePlayerFragment() {

    private lateinit var binding: FragmentPlayerCarouselBinding

    override val pager: MadMaxPager
        get() = binding.pager

    override val count: TextView
        get() = binding.count

    override val mediaControls: MadMaxMediaControls
        get() = binding.mediaControls

    override val search: View
        get() = binding.search

    override val sleepTimer: DynamicRippleImageButton
        get() = binding.sleepTimer

    override val menu: View
        get() = binding.menu

    override val repeat: ImageView
        get() = binding.repeat

    override val pcmInfo: TextView
        get() = binding.pcmInfo

    override val waveformSeekbar: WaveformSeekbar
        get() = binding.seekbar

    override val lyrics: View
        get() = binding.lyrics

    override val favorite: FavoriteButton
        get() = binding.favorite

    override val equalizer: View
        get() = binding.equalizer

    override val visualizerButton: View
        get() = binding.visualizerButton

    override val visualizer: MadMaxVisualizer
        get() = binding.visualizer

    override val title: TextView
        get() = binding.title

    override val artist: TextView
        get() = binding.artist

    override val album: TextView
        get() = binding.album
    override val shuffle: HighlightTextView
        get() = binding.shuffle

    override val lrc: LrcLineView
        get() = binding.lrc

    override val seekbarContainer: FlexStackLayout
        get() = binding.seekbarContainer

    override val backdropBack: ImageView
        get() = binding.backdropBack

    override val backdropFront: ImageView
        get() = binding.backdropFront

    override val backdropScrim: View
        get() = binding.backdropScrim

    override val backButton: View
        get() = binding.backButton

    override val artworkModeBadge: TextView
        get() = binding.artworkModeBadge

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentPlayerCarouselBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.pager.setCarouselSidePagesVisible(visible = true)
        binding.pager.carouselPageTransformer = CarouselTransformers.depth

        lrc.setShowBackground(AppOrientation.isLandscape())
    }

    companion object {
        /**
         * Creates a new instance of [CarouselPlayer] with an empty argument bundle.
         *
         * @return a fresh [CarouselPlayer] fragment instance
         */
        fun newInstance(): CarouselPlayer {
            val args = Bundle()
            val fragment = CarouselPlayer()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "CarouselPlayer"
    }
}