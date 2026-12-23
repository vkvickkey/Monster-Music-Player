package com.madmax.player.ui.panels

import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.fragment.app.viewModels
import com.madmax.player.R
import com.madmax.player.adapters.ui.lists.AdapterMostPlayed
import com.madmax.player.callbacks.GeneralAdapterCallbacks
import com.madmax.player.databinding.FragmentMostPlayedBinding
import com.madmax.player.databinding.HeaderMostPlayedBinding
import com.madmax.player.decorations.highlight.HighlightTextView
import com.madmax.player.decorations.views.AppHeader
import com.madmax.player.dialogs.app.GenericListStyleDialog
import com.madmax.player.dialogs.app.GenericListStyleDialog.Companion.showListStyleDialog
import com.madmax.player.dialogs.app.TotalTime.Companion.showTotalTime
import com.madmax.player.extensions.fragments.BasePanelFragment
import com.madmax.player.preferences.MostPlayedPreferences
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.models.AudioWithStat
import com.madmax.player.shared.utils.TimeUtils.toDynamicTimeString
import com.madmax.player.viewmodels.panels.MostPlayedViewModel
import dagger.hilt.android.AndroidEntryPoint

/**
 * Panel fragment displaying the user's most frequently played songs, ordered by play count
 * descending. Each item shows the total number of times the song has been played. The list
 * is backed by the {@code song_stats} table and refreshes reactively as play counts change.
 *
 * @author Hamza417
 */
@AndroidEntryPoint
class MostPlayed : BasePanelFragment() {

    private lateinit var binding: FragmentMostPlayedBinding
    private lateinit var headerBinding: HeaderMostPlayedBinding

    private var adapterSongs: AdapterMostPlayed? = null

    private val mostPlayedViewModel: MostPlayedViewModel by viewModels({ requireActivity() })

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentMostPlayedBinding.inflate(inflater, container, false)
        headerBinding = HeaderMostPlayedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.recyclerView.requireAttachedMiniPlayer()
        binding.recyclerView.attachSlideFastScroller()
        binding.appHeader.setContentView(headerBinding.root)
        binding.appHeader.attachTo(binding.recyclerView, AppHeader.ScrollMode.HIDE_ON_SCROLL)

        binding.recyclerView.setupGridLayoutManager(MostPlayedPreferences.getGridSize().spanCount)

        setupClickListeners()

        mostPlayedViewModel.songs.collectListWhenStarted({ adapterSongs != null }) { songs ->
            updateSongsList(songs)
        }
    }

    override fun onDestroyView() {
        adapterSongs = null
        super.onDestroyView()
    }

    override fun getShuffleButton(): HighlightTextView {
        return headerBinding.shuffle
    }

    override fun onShuffleClicked() {
        super.onShuffleClicked()
        shuffleMediaItems(mostPlayedViewModel.songs.value.map { it.audio })
    }

    private fun setupClickListeners() {
        headerBinding.search.setOnClickListener {
            openSearch()
        }

        headerBinding.menu.setOnClickListener {
            openPreferencesPanel()
        }

        headerBinding.listStyle.setOnClickListener {
            childFragmentManager.showListStyleDialog(GenericListStyleDialog.Companion.PANEL.MOST_PLAYED)
        }
    }

    private fun updateSongsList(songs: List<AudioWithStat>) {
        if (adapterSongs == null) {
            adapterSongs = AdapterMostPlayed(initial = songs)
            adapterSongs?.setHasStableIds(true)
            adapterSongs?.setGeneralAdapterCallbacks(object : GeneralAdapterCallbacks {
                override fun onSongClicked(songs: MutableList<Audio>, position: Int, view: View) {
                    setMediaItems(songs, position)
                }

                override fun onSongLongClicked(audios: MutableList<Audio>, position: Int, imageView: ImageView?) {
                    openSongsMenu(audios, position, imageView)
                }
            })
            binding.recyclerView.adapter = adapterSongs
        } else {
            adapterSongs?.updateSongs(songs)
            if (binding.recyclerView.adapter == null) {
                binding.recyclerView.adapter = adapterSongs
            }
        }

        headerBinding.count.text = getString(R.string.x_songs, songs.size)
        headerBinding.hours.text = songs.sumOf { it.audio.duration }.toDynamicTimeString()

        headerBinding.hours.setOnClickListener {
            childFragmentManager.showTotalTime(
                    totalTime = songs.sumOf { it.audio.duration },
                    count = songs.size
            )
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        when (key) {
            MostPlayedPreferences.GRID_SIZE_PORTRAIT, MostPlayedPreferences.GRID_SIZE_LANDSCAPE -> {
                val newMode = MostPlayedPreferences.getGridSize()
                adapterSongs?.layoutMode = newMode
                applyGridSizeUpdate(binding.recyclerView, newMode.spanCount)
            }
        }
    }

    companion object {
        fun newInstance(): MostPlayed {
            val args = Bundle()
            val fragment = MostPlayed()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "MostPlayed"
    }
}
