package com.madmax.player.ui.player

import android.os.Bundle
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.madmax.player.databinding.FragmentPlayerFullArtBinding
import com.madmax.player.decorations.highlight.HighlightTextView
import com.madmax.player.decorations.lrc.view.LrcLineView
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
 * "Full Art" player: artwork across the top, left-aligned text, a flat progress bar and a
 * four-icon bottom bar. All behaviour comes from [BasePlayerFragment].
 */
@AndroidEntryPoint
class PlayerFullArt : BasePlayerFragment() {

    private lateinit var binding: FragmentPlayerFullArtBinding

    override val pager: MadMaxPager
        get() = binding.pager

    override val count: TextView
        get() = binding.count

    override val mediaControls: MadMaxMediaControls
        get() = binding.mediaControls

    override val search: View
        get() = binding.bottomBar.search

    override val sleepTimer: DynamicRippleImageButton
        get() = binding.sleepTimer

    override val menu: View
        get() = binding.bottomBar.menu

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
        get() = binding.bottomBar.equalizer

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
        get() = binding.bottomBar.backButton

    override val artworkModeBadge: TextView
        get() = binding.artworkModeBadge

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentPlayerFullArtBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        lrc.setShowBackground(true)
    }

    override fun fadeImmersiveViews(show: Boolean, animate: Boolean) {
        super.fadeImmersiveViews(show, animate)

        if (animate) {
            val transition = AutoTransition()
            transition.duration = 500L
            transition.excludeChildren(binding.pager, true)
            TransitionManager.beginDelayedTransition(binding.root, transition)
        }

        binding.stripContainer.visibility = if (show) View.VISIBLE else View.GONE
    }

    companion object {
        /**
         * Creates a new instance of [PlayerFullArt] with an empty argument bundle.
         *
         * @return a fresh [PlayerFullArt] fragment instance
         */
        fun newInstance(): PlayerFullArt {
            val args = Bundle()
            val fragment = PlayerFullArt()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "PlayerFullArt"
    }
}