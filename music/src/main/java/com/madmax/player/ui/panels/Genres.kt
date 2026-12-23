package com.madmax.player.ui.panels

import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.viewModels
import com.madmax.player.R
import com.madmax.player.adapters.ui.lists.AdapterGenres
import com.madmax.player.callbacks.GeneralAdapterCallbacks
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.databinding.FragmentGenresBinding
import com.madmax.player.databinding.HeaderGenresBinding
import com.madmax.player.decorations.fastscroll.SectionedFastScroller
import com.madmax.player.decorations.views.AppHeader
import com.madmax.player.dialogs.app.GenericListStyleDialog
import com.madmax.player.dialogs.app.GenericListStyleDialog.Companion.showListStyleDialog
import com.madmax.player.dialogs.genres.GenreSort.Companion.showGenresSortDialog
import com.madmax.player.extensions.fragments.BasePanelFragment
import com.madmax.player.preferences.GenresPreferences
import com.madmax.player.repository.models.Genre
import com.madmax.player.repository.sort.GenreSort.setCurrentSortStyle
import com.madmax.player.ui.pages.GenrePage
import com.madmax.player.viewmodels.panels.GenresViewModel
import dagger.hilt.android.AndroidEntryPoint

/**
 * Panel fragment displaying the user's genres with sort, grid layout, and search support.
 *
 * @author Hamza417
 */
@AndroidEntryPoint
class Genres : BasePanelFragment() {

    private val genresViewModel: GenresViewModel by viewModels({ requireActivity() })

    private lateinit var binding: FragmentGenresBinding
    private lateinit var headerBinding: HeaderGenresBinding

    private var adapterGenres: AdapterGenres? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentGenresBinding.inflate(inflater, container, false)
        headerBinding = HeaderGenresBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.header.setContentView(headerBinding.root)
        binding.header.attachTo(binding.recyclerView, AppHeader.ScrollMode.HIDE_ON_SCROLL)
        binding.recyclerView.attachSlideFastScroller()
        binding.recyclerView.requireAttachedMiniPlayer()

        binding.recyclerView.setupGridLayoutManager(GenresPreferences.getGridSize().spanCount)

        adapterGenres?.let { binding.recyclerView.adapter = it }

        setupClickListeners()

        genresViewModel.genres.collectListWhenStarted({ adapterGenres != null }) { genres ->
            updateGenresList(genres)
        }
    }

    override fun onDestroyView() {
        adapterGenres = null
        super.onDestroyView()
    }

    private fun setupClickListeners() {
        headerBinding.menu.setOnClickListener {
            openPreferencesPanel()
        }

        headerBinding.listStyle.setOnClickListener {
            childFragmentManager.showListStyleDialog(GenericListStyleDialog.Companion.PANEL.GENRES)
        }

        headerBinding.sortStyle.setOnClickListener {
            childFragmentManager.showGenresSortDialog()
        }

        headerBinding.search.setOnClickListener {
            openSearch()
        }
    }

    private fun updateGenresList(genres: List<Genre>) {
        if (adapterGenres == null) {
            adapterGenres = AdapterGenres(genres)
            adapterGenres?.setHasStableIds(true)
            adapterGenres?.setCallbackListener(object : GeneralAdapterCallbacks {
                override fun onMenuClicked(view: View) {
                    childFragmentManager.showListStyleDialog(GenericListStyleDialog.Companion.PANEL.GENRES)
                }

                override fun onGenreClicked(genre: Genre, view: View) {
                    openFragment(GenrePage.newInstance(genre), GenrePage.TAG)
                }
            })
            binding.recyclerView.adapter = adapterGenres
        } else {
            adapterGenres?.updateList(genres)
            if (binding.recyclerView.adapter == null) {
                binding.recyclerView.adapter = adapterGenres
            }
        }

        headerBinding.count.text = getString(R.string.x_genres, genres.size)
        binding.recyclerView.requireAttachedSectionScroller(
                sections = provideScrollPositionDataBasedOnSortStyle(genres),
                header = binding.header,
                view = headerBinding.scroll)

        headerBinding.sortStyle.setCurrentSortStyle()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        when (key) {
            GenresPreferences.GRID_SIZE_PORTRAIT, GenresPreferences.GRID_SIZE_LANDSCAPE -> {
                applyGridSizeUpdate(binding.recyclerView, GenresPreferences.getGridSize().spanCount)
            }
        }
    }

    private fun provideScrollPositionDataBasedOnSortStyle(genres: List<Genre>): List<SectionedFastScroller.Position> {
        return when (GenresPreferences.getSortStyle()) {
            CommonPreferencesConstants.BY_NAME -> {
                val firstAlphabetToIndex = linkedMapOf<String, Int>()
                genres.forEachIndexed { index, genre ->
                    val firstChar = genre.name?.firstOrNull()?.uppercaseChar()
                    val key = if (firstChar != null && firstChar.isLetter()) firstChar.toString() else "#"
                    if (!firstAlphabetToIndex.containsKey(key)) firstAlphabetToIndex[key] = index
                }
                firstAlphabetToIndex.map { (char, index) -> SectionedFastScroller.Position(char, index) }
            }
            else -> listOf()
        }
    }

    companion object {
        const val TAG = "GenresFragment"

        fun newInstance(): Genres {
            val args = Bundle()
            val fragment = Genres()
            fragment.arguments = args
            return fragment
        }
    }
}