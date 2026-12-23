package com.madmax.player.dialogs.lyrics

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.viewModels
import com.madmax.player.R
import com.madmax.player.databinding.DialogLyricsBinding
import com.madmax.player.decorations.lrc.view.MadMaxLrcView
import com.madmax.player.dialogs.lyrics.AddLyrics.Companion.showAddLyrics
import com.madmax.player.engine.managers.MediaPlaybackManager
import com.madmax.player.extensions.dialogs.MediaBottomDialogFragment
import com.madmax.player.managers.LyricsLoadingStatus
import com.madmax.player.preferences.LyricsPreferences
import com.madmax.player.repository.constants.BundleConstants
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.utils.AudioUtils.getProperArtists
import com.madmax.player.repository.utils.AudioUtils.getProperTitle
import com.madmax.player.shared.utils.ViewUtils.gone
import com.madmax.player.shared.utils.ViewUtils.visible
import com.madmax.player.utils.ParcelUtils.parcelable
import com.madmax.player.viewmodels.player.ModalLyricsViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.withCreationCallback

@AndroidEntryPoint
class Lyrics : MediaBottomDialogFragment(), AddLyrics.Companion.OnLyricsCreatedListener {

    private lateinit var binding: DialogLyricsBinding

    private val audio: Audio? by lazy {
        requireArguments().parcelable(BundleConstants.AUDIO)
    }

    private val lyricsViewModel: ModalLyricsViewModel by viewModels(
            extrasProducer = {
                defaultViewModelCreationExtras.withCreationCallback<ModalLyricsViewModel.Factory> {
                    it.create(audio = audio)
                }
            }
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = DialogLyricsBinding.inflate(inflater, container, false)

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        // Allow the BottomSheet to take over (dismiss) once the user scrolls past the end of lyrics
        binding.lrcView.setParentDismissEnabled(true)
        binding.lrcView.setFadeLength(MadMaxLrcView.DEFAULT_FADE_LENGTH.div(2))
        setAlignment()
        applyTextSize()

        binding.title.text = audio?.getProperTitle()
        binding.artists.text = audio?.getProperArtists()

        lyricsViewModel.getLrcData().observe(viewLifecycleOwner) { lrcData ->
            binding.lrcView.reset()

            if (lrcData.isEmpty) {
                binding.addLyrics.visible(animate = true)
            } else {
                binding.lrcView.setLrcData(lrcData)
                binding.addLyrics.gone(animate = true)
            }
        }

        // Update the empty text in the lrc view to reflect what the loader is doing,
        // so the user sees "Searching…" instead of a blank screen while waiting.
        lyricsViewModel.getLoadingStatus().observe(viewLifecycleOwner) { status ->
            val message = when (status) {
                is LyricsLoadingStatus.Searching -> getString(R.string.searching_lyrics)
                is LyricsLoadingStatus.Downloading -> getString(R.string.downloading_lyrics)
                is LyricsLoadingStatus.Failed -> status.errorCode
                is LyricsLoadingStatus.Idle -> getString(R.string.no_lyrics_found)
            }
            binding.lrcView.setEmptyText(message)
        }

        binding.addLyrics.setOnClickListener {
            audio?.let {
                childFragmentManager.showAddLyrics(audio!!)
                    .setOnLyricsCreatedListener(this)
            }
        }
    }

    override fun onLyricsCreated() {
        // Reload the lyrics view after the sidecar file has been created
        lyricsViewModel.reloadLrcData()
    }

    override fun onSeekChanged(seek: Long) {
        super.onSeekChanged(seek)
        // Only highlight if the dialog is showing lyrics for the currently playing song
        val currentSong = MediaPlaybackManager.getCurrentSong()
        if (currentSong != null && audio != null && currentSong.id == audio!!.id) {
            binding.lrcView.updateTime(seek + lyricsViewModel.syncOffset)
        }
    }

    override fun onAudio(audio: Audio) {
        super.onAudio(audio)
        // If the song in the dialog is no longer the playing song, stop highlighting
        // (updateTime will simply not be called when ids don't match, no action needed)
        // so unhighlight the lyrics
        if (this.audio != null && audio.id == this.audio!!.id) {
            binding.lrcView.updateTime(MediaPlaybackManager.getSeekPosition() + lyricsViewModel.syncOffset)
        } else {
            binding.lrcView.updateTime(-1)
        }
    }

    private fun setAlignment(animate: Boolean = false) {
        when (LyricsPreferences.getLrcAlignment()) {
            LyricsPreferences.LEFT -> binding.lrcView.setTextAlignment(MadMaxLrcView.Alignment.LEFT, animate)
            LyricsPreferences.CENTER -> binding.lrcView.setTextAlignment(MadMaxLrcView.Alignment.CENTER, animate)
            LyricsPreferences.RIGHT -> binding.lrcView.setTextAlignment(MadMaxLrcView.Alignment.RIGHT, animate)
        }
    }

    /** Applies the current text-size preferences to the view immediately. */
    private fun applyTextSize() {
        val normal = LyricsPreferences.getLrcTextSize()
        binding.lrcView.setTextSizes(normal, normal * LRC_HIGHLIGHT_TIMES)
    }

    companion object {
        fun newInstance(audio: Audio): Lyrics {
            val args = Bundle()
            args.putParcelable(BundleConstants.AUDIO, audio)
            val fragment = Lyrics()
            fragment.arguments = args
            return fragment
        }

        private const val TAG = "Lyrics"

        private const val LRC_HIGHLIGHT_TIMES = 1.2F

        fun FragmentManager.showLyrics(audio: Audio) {
            val dialog = newInstance(audio)
            dialog.show(this, TAG)
        }
    }
}