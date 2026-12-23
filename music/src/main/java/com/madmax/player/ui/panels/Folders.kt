package com.madmax.player.ui.panels

import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.viewModels
import com.madmax.player.R
import com.madmax.player.adapters.ui.lists.AdapterFolders
import com.madmax.player.callbacks.GeneralAdapterCallbacks
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.databinding.FragmentFoldersBinding
import com.madmax.player.databinding.HeaderFoldersBinding
import com.madmax.player.decorations.fastscroll.SectionedFastScroller
import com.madmax.player.decorations.views.AppHeader
import com.madmax.player.dialogs.app.GenericListStyleDialog
import com.madmax.player.dialogs.app.GenericListStyleDialog.Companion.showListStyleDialog
import com.madmax.player.dialogs.folders.DialogFolderSort.Companion.showFoldersSortDialog
import com.madmax.player.extensions.fragments.BasePanelFragment
import com.madmax.player.preferences.FoldersPreferences
import com.madmax.player.repository.models.Folder
import com.madmax.player.repository.sort.FolderSort.setCurrentSortStyle
import com.madmax.player.ui.pages.FolderPage
import com.madmax.player.viewmodels.panels.FoldersViewModel
import dagger.hilt.android.AndroidEntryPoint

/**
 * Panel fragment displaying the user's music folders with sort and grid layout support.
 *
 * @author Hamza417
 */
@AndroidEntryPoint
class Folders : BasePanelFragment() {

    private val foldersViewModel: FoldersViewModel by viewModels({ requireActivity() })

    private lateinit var binding: FragmentFoldersBinding
    private lateinit var headerBinding: HeaderFoldersBinding

    private var adapterFolders: AdapterFolders? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentFoldersBinding.inflate(inflater, container, false)
        headerBinding = HeaderFoldersBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        Log.d(TAG, "onViewCreated: adapterFolders=${adapterFolders != null}")

        binding.header.setContentView(headerBinding.root)
        binding.header.attachTo(binding.recyclerView, AppHeader.ScrollMode.HIDE_ON_SCROLL)
        binding.recyclerView.attachSlideFastScroller()
        binding.recyclerView.requireAttachedMiniPlayer()

        binding.recyclerView.setupGridLayoutManager(FoldersPreferences.getGridSize().spanCount)

        setupClickListeners()

        foldersViewModel.folders.collectListWhenStarted({ adapterFolders != null }) { folders ->
            updateFoldersList(folders)
        }
    }

    override fun onDestroyView() {
        Log.d(TAG, "onDestroyView: Clearing adapter reference")
        adapterFolders = null
        super.onDestroyView()
    }

    private fun setupClickListeners() {
        headerBinding.menu.setOnClickListener {
            openPreferencesPanel()
        }

        headerBinding.listStyle.setOnClickListener {
            childFragmentManager.showListStyleDialog(GenericListStyleDialog.Companion.PANEL.FOLDERS)
        }

        headerBinding.sortStyle.setOnClickListener {
            childFragmentManager.showFoldersSortDialog()
        }

        headerBinding.search.setOnClickListener {
            openSearch()
        }
    }

    private fun updateFoldersList(folders: List<Folder>) {
        Log.d(TAG, "updateFoldersList: folders.size=${folders.size}, adapterFolders=${adapterFolders != null}, recyclerView.adapter=${binding.recyclerView.adapter != null}")

        if (adapterFolders == null) {
            Log.d(TAG, "updateFoldersList: Creating new adapter with ${folders.size} folders")
            adapterFolders = AdapterFolders(folders.toMutableList())
            adapterFolders?.setHasStableIds(true)
            adapterFolders?.setCallbackListener(object : GeneralAdapterCallbacks {
                override fun onFolderClicked(folder: Folder, view: View) {
                    Log.d(TAG, "onFolderClicked: Folder: ${folder.name}")
                    openFragment(FolderPage.newInstance(folder), FolderPage.TAG)
                }
            })
            binding.recyclerView.adapter = adapterFolders
            Log.d(TAG, "updateFoldersList: Adapter attached to RecyclerView")
        } else {
            Log.d(TAG, "updateFoldersList: Updating existing adapter with ${folders.size} folders")
            adapterFolders?.updateList(folders)

            if (binding.recyclerView.adapter == null) {
                Log.d(TAG, "updateFoldersList: Re-attaching adapter to RecyclerView")
                binding.recyclerView.adapter = adapterFolders
            }
        }

        headerBinding.count.text = getString(R.string.x_folders, folders.size)
        binding.recyclerView.requireAttachedSectionScroller(
                sections = provideScrollPositionDataBasedOnSortStyle(folders),
                header = binding.header,
                view = headerBinding.scroll)

        headerBinding.sortStyle.setCurrentSortStyle()
        headerBinding.scroll.hideOnUnfavorableSort(
                sorts = listOf(
                        CommonPreferencesConstants.BY_NAME,
                        CommonPreferencesConstants.BY_PATH
                ),
                preference = FoldersPreferences.getSortStyle()
        )
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        when (key) {
            FoldersPreferences.GRID_SIZE_PORTRAIT, FoldersPreferences.GRID_SIZE_LANDSCAPE -> {
                applyGridSizeUpdate(binding.recyclerView, FoldersPreferences.getGridSize().spanCount)
            }
        }
    }

    private fun provideScrollPositionDataBasedOnSortStyle(folders: List<Folder>): List<SectionedFastScroller.Position> {
        return when (FoldersPreferences.getSortStyle()) {
            CommonPreferencesConstants.BY_NAME -> {
                val firstAlphabetToIndex = linkedMapOf<String, Int>()
                folders.forEachIndexed { index, folder ->
                    val firstChar = folder.name.firstOrNull()?.uppercaseChar()
                    val key = if (firstChar != null && firstChar.isLetter()) firstChar.toString() else "#"
                    if (!firstAlphabetToIndex.containsKey(key)) firstAlphabetToIndex[key] = index
                }
                firstAlphabetToIndex.map { (char, index) -> SectionedFastScroller.Position(char, index) }
            }
            CommonPreferencesConstants.BY_PATH -> {
                val firstAlphabetToIndex = linkedMapOf<String, Int>()
                folders.forEachIndexed { index, folder ->
                    val firstChar = folder.path.firstOrNull()?.uppercaseChar()
                    val key = if (firstChar != null && firstChar.isLetter()) firstChar.toString() else "/"
                    if (!firstAlphabetToIndex.containsKey(key)) firstAlphabetToIndex[key] = index
                }
                firstAlphabetToIndex.map { (char, index) -> SectionedFastScroller.Position(char, index) }
            }
            else -> emptyList()
        }
    }

    companion object {
        const val TAG = "FoldersFragment"

        fun newInstance(): Folders {
            val args = Bundle()
            val fragment = Folders()
            fragment.arguments = args
            return fragment
        }
    }
}
