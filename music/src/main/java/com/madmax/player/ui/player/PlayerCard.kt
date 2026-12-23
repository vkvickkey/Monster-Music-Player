package com.madmax.player.ui.player

import android.content.Context
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.SeekBar
import android.transition.AutoTransition
import android.transition.TransitionManager
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.madmax.player.databinding.FragmentPlayerCardBinding
import com.madmax.player.decorations.highlight.HighlightTextView
import com.madmax.player.decorations.lrc.view.LrcLineView
import com.madmax.player.decorations.pager.MadMaxPager
import com.madmax.player.decorations.ripple.DynamicRippleImageButton
import com.madmax.player.decorations.seekbars.WaveformSeekbar
import com.madmax.player.decorations.views.FavoriteButton
import com.madmax.player.decorations.views.MadMaxMediaControls
import com.madmax.player.decorations.views.MadMaxVisualizer
import com.madmax.player.decorations.views.FlexStackLayout
import com.madmax.player.engine.managers.MediaPlaybackManager
import com.madmax.player.extensions.fragments.BasePlayerFragment
import com.madmax.player.manager.RatingStore
import com.madmax.player.preferences.PlayerPreferences
import com.madmax.player.repository.models.Audio
import dagger.hilt.android.AndroidEntryPoint

/**
 * "Card" player: artwork on a rounded card with star ratings, a flat progress bar, queue
 * position, an optional media volume slider and a four-icon bottom bar. Playback behaviour
 * comes from [BasePlayerFragment]; this class adds the ratings and the volume slider.
 */
@AndroidEntryPoint
class PlayerCard : BasePlayerFragment() {

    private lateinit var binding: FragmentPlayerCardBinding
    private lateinit var ratingStore: RatingStore
    private var audioManager: AudioManager? = null
    private var ratedHash: Long? = null

    /** Follows volume changes made with the hardware keys or elsewhere. */
    private val volumeObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            syncVolumeSlider()
        }
    }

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
        binding = FragmentPlayerCardBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        lrc.setShowBackground(true)

        ratingStore = RatingStore(requireContext())
        audioManager = requireContext().getSystemService(Context.AUDIO_SERVICE) as? AudioManager

        binding.rating.onRatingChanged = { stars ->
            ratedHash?.let { ratingStore.set(it, stars) }
        }
        MediaPlaybackManager.getCurrentSong()?.let { showRating(it) }

        binding.volume.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                if (fromUser) audioManager?.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) {}
            override fun onStopTrackingTouch(seekBar: SeekBar) {}
        })
    }

    override fun onAudio(audio: Audio) {
        super.onAudio(audio)
        showRating(audio)
    }

    override fun onResume() {
        super.onResume()
        binding.rating.visibility = if (PlayerPreferences.isShowRatings()) View.VISIBLE else View.GONE
        val manager = audioManager
        val showVolume = PlayerPreferences.isShowVolumeSlider() && manager != null && !manager.isVolumeFixed
        binding.volumeRow.visibility = if (showVolume) View.VISIBLE else View.GONE
        if (showVolume) {
            requireContext().contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, volumeObserver)
            syncVolumeSlider()
        }
    }

    override fun onPause() {
        requireContext().contentResolver.unregisterContentObserver(volumeObserver)
        super.onPause()
    }

    private fun showRating(audio: Audio) {
        if (!::binding.isInitialized || !::ratingStore.isInitialized) return
        ratedHash = audio.hash
        binding.rating.rating = ratingStore.get(audio.hash)
    }

    private fun syncVolumeSlider() {
        val manager = audioManager ?: return
        if (!::binding.isInitialized) return
        binding.volume.max = manager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        binding.volume.progress = manager.getStreamVolume(AudioManager.STREAM_MUSIC)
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
         * Creates a new instance of [PlayerCard] with an empty argument bundle.
         *
         * @return a fresh [PlayerCard] fragment instance
         */
        fun newInstance(): PlayerCard {
            val args = Bundle()
            val fragment = PlayerCard()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "PlayerCard"
    }
}