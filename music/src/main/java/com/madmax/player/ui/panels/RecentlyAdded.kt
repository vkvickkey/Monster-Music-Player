package com.madmax.player.ui.panels

import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.fragment.app.viewModels
import com.madmax.player.R
import com.madmax.player.adapters.ui.lists.AdapterRecentlyAdded
import com.madmax.player.callbacks.GeneralAdapterCallbacks
import com.madmax.player.databinding.FragmentRecentlyAddedBinding
import com.madmax.player.databinding.HeaderRecentlyAddedBinding
import com.madmax.player.decorations.highlight.HighlightTextView
import com.madmax.player.decorations.views.AppHeader
import com.madmax.player.dialogs.app.GenericListStyleDialog
import com.madmax.player.dialogs.app.GenericListStyleDialog.Companion.showListStyleDialog
import com.madmax.player.dialogs.app.TotalTime.Companion.showTotalTime
import com.madmax.player.extensions.fragments.BasePanelFragment
import com.madmax.player.preferences.RecentlyAddedPreferences
import com.madmax.player.repository.models.Audio
import com.madmax.player.shared.utils.TimeUtils.toDynamicTimeString
import com.madmax.player.viewmodels.panels.RecentlyAddedViewModel
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class RecentlyAdded : BasePanelFragment() {

    private lateinit var binding: FragmentRecentlyAddedBinding
    private lateinit var headerBinding: HeaderRecentlyAddedBinding

    private var adapterSongs: AdapterRecentlyAdded? = null

    private val recentlyAddedViewModel: RecentlyAddedViewModel by viewModels({ requireActivity() })

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentRecentlyAddedBinding.inflate(inflater, container, false)
        headerBinding = HeaderRecentlyAddedBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.recyclerView.requireAttachedMiniPlayer()
        binding.recyclerView.attachSlideFastScroller()
        binding.appHeader.setContentView(headerBinding.root)
        binding.appHeader.attachTo(binding.recyclerView, AppHeader.ScrollMode.HIDE_ON_SCROLL)

        binding.recyclerView.setupGridLayoutManager(RecentlyAddedPreferences.getGridSize().spanCount)

        setupClickListeners()

        recentlyAddedViewModel.songs.collectListWhenStarted({ adapterSongs != null }) { songs ->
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
        shuffleMediaItems(recentlyAddedViewModel.songs.value)
    }

    private fun setupClickListeners() {
        headerBinding.search.setOnClickListener {
            openSearch()
        }

        headerBinding.menu.setOnClickListener {
            openPreferencesPanel()
        }

        headerBinding.listStyle.setOnClickListener {
            childFragmentManager.showListStyleDialog(GenericListStyleDialog.Companion.PANEL.RECENTLY_ADDED)
        }
    }

    private fun updateSongsList(songs: List<Audio>) {
        if (adapterSongs == null) {
            adapterSongs = AdapterRecentlyAdded(songs)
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
        headerBinding.hours.text = songs.sumOf { it.duration }.toDynamicTimeString()

        headerBinding.hours.setOnClickListener {
            childFragmentManager.showTotalTime(
                    totalTime = songs.sumOf { it.duration },
                    count = songs.size
            )
        }
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        when (key) {
            RecentlyAddedPreferences.GRID_SIZE_PORTRAIT, RecentlyAddedPreferences.GRID_SIZE_LANDSCAPE -> {
                val newMode = RecentlyAddedPreferences.getGridSize()
                adapterSongs?.layoutMode = newMode
                applyGridSizeUpdate(binding.recyclerView, newMode.spanCount)
            }
        }
    }

    companion object {
        fun newInstance(): RecentlyAdded {
            val args = Bundle()
            val fragment = RecentlyAdded()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "RecentlyAdded"
    }
}