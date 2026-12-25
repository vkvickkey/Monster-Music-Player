package com.madmax.player.ui.panels

import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.fragment.app.viewModels
import com.madmax.player.R
import com.madmax.player.adapters.ui.lists.AdapterFolderHierarchy
import com.madmax.player.callbacks.GeneralAdapterCallbacks
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.databinding.DialogShuffleScopeConfirmationBinding
import com.madmax.player.databinding.FragmentFoldersHierarchyBinding
import com.madmax.player.databinding.HeaderFoldersHierarchyBinding
import com.madmax.player.decorations.highlight.HighlightTextView
import com.madmax.player.decorations.popups.SimpleDialog
import com.madmax.player.decorations.views.AppHeader
import com.madmax.player.dialogs.app.GenericListStyleDialog
import com.madmax.player.dialogs.app.GenericListStyleDialog.Companion.showListStyleDialog
import com.madmax.player.dialogs.folders.DialogFolderHierarchySort.Companion.showFolderHierarchySortDialog
import com.madmax.player.engine.managers.MediaPlaybackManager
import com.madmax.player.extensions.fragments.BasePanelFragment
import com.madmax.player.preferences.FolderHierarchyPreferences
import com.madmax.player.repository.managers.SelectionManager
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.models.Folder
import com.madmax.player.repository.sort.FolderHierarchySort.setCurrentSortStyle
import com.madmax.player.viewmodels.panels.FolderHierarchyViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.withCreationCallback

@AndroidEntryPoint
class FoldersHierarchy : BasePanelFragment() {

    /** Path passed via bundle, or null when this is the root level. */
    private val folderPath: String? by lazy {
        requireArguments().getString(KEY_FOLDER_PATH)
    }

    private val viewModel: FolderHierarchyViewModel by viewModels(
            extrasProducer = {
                defaultViewModelCreationExtras.withCreationCallback<FolderHierarchyViewModel.Factory> {
                    it.create(folderPath = folderPath)
                }
            }
    )

    private lateinit var binding: FragmentFoldersHierarchyBinding
    private lateinit var headerBinding: HeaderFoldersHierarchyBinding

    private var adapter: AdapterFolderHierarchy? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentFoldersHierarchyBinding.inflate(inflater, container, false)
        headerBinding = HeaderFoldersHierarchyBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        if (folderPath == null) {
            headerBinding.headerTitle.text = getString(R.string.folders_hierarchy)
        } else {
            // folderPath is a document ID like "primary:Music/Artist" or "primary:Music".
            // substringAfterLast('/') gives us "Artist" for sub-folders, or "primary:Music"
            // for the root — in that case we strip the volume prefix after the colon.
            val segment = folderPath!!.substringAfterLast('/')
            headerBinding.headerTitle.text = if (segment.contains(':')) segment.substringAfter(':') else segment
        }

        binding.header.setContentView(headerBinding.root)
        binding.header.attachTo(binding.recyclerView, AppHeader.ScrollMode.HIDE_ON_SCROLL)
        binding.recyclerView.attachSlideFastScroller()
        binding.recyclerView.requireAttachedMiniPlayer()

        binding.recyclerView.setupGridLayoutManager(FolderHierarchyPreferences.getLayoutMode().spanCount)

        setupClickListeners()

        viewModel.contents.collectWhenStarted { contents ->
            updateContents(contents)
        }
    }

    override fun onDestroyView() {
        adapter = null
        super.onDestroyView()
    }

    override fun getShuffleButton(): HighlightTextView {
        return headerBinding.shuffle
    }

    override fun onShuffleClicked() {
        super.onShuffleClicked()
        handlePlaybackAction(isShuffle = true)
    }

    private fun handlePlaybackAction(isShuffle: Boolean, songs: List<Audio> = emptyList(), position: Int = 0) {
        val currentSong = MediaPlaybackManager.getCurrentSong()
        val requestedSong = songs.getOrNull(position)
        val isSameQueue = MediaPlaybackManager.isSameQueue(songs)
        val isSameSong = currentSong != null && requestedSong != null && currentSong.id == requestedSong.id

        // A tapped song plays at once, from that song through this folder's own songs. Only the
        // Shuffle button still asks whether to take the sub-folders too.
        if (!isShuffle || SelectionManager.hasSelection || (isSameQueue && isSameSong) || viewModel.contents.value.subFolders.isEmpty()) {
            if (isShuffle) {
                val folderSongs = viewModel.contents.value.songs
                if (folderSongs.isEmpty()) {
                    showWarning(getString(R.string.no_songs_to_shuffle))
                } else {
                    shuffleMediaItems(folderSongs)
                }
            } else {
                setMediaItems(songs, position)
            }
        } else {
            showScopeDialog(
                    isShuffle = isShuffle,
                    position = position
            )
        }
    }

    /**
     * Lets the user decide whether the action should only cover the songs visible at
     * this exact level, or every song found anywhere inside this folder's sub-folder tree too.
     * Mirrors the "Sure" style confirmation dialogs used elsewhere, but with two affirmative
     * choices instead of a single confirm/cancel pair.
     */
    private fun showScopeDialog(isShuffle: Boolean, position: Int = 0) {
        SimpleDialog.Builder(
                container = requireContainerView(),
                inflateBinding = DialogShuffleScopeConfirmationBinding::inflate)
            .onDialogInflated { binding, dismiss, _ ->
                if (!isShuffle) {
                    binding.title.text = getString(R.string.play_scope_title)
                    binding.message.text = getString(R.string.play_scope_message)
                }

                binding.currentLevelOnly.setOnClickListener {
                    dismiss()
                    val songs = viewModel.contents.value.songs
                    if (songs.isEmpty()) {
                        showWarning(getString(R.string.no_songs_to_shuffle))
                    } else {
                        if (isShuffle) {
                            shuffleMediaItems(songs)
                        } else {
                            setMediaItems(songs, position)
                        }
                    }
                }

                binding.includeSubfolders.setOnClickListener {
                    dismiss()
                    val tappedSong = viewModel.contents.value.songs.getOrNull(position)
                    viewModel.getRecursiveSongs { songs ->
                        if (songs.isEmpty()) {
                            showWarning(getString(R.string.no_songs_to_shuffle))
                        } else {
                            if (isShuffle) {
                                shuffleMediaItems(songs)
                            } else {
                                val newPosition = tappedSong?.let {
                                    songs.indexOf(it).takeIf { idx ->
                                        idx != -1
                                    }
                                } ?: 0
                                setMediaItems(songs, newPosition)
                            }
                        }
                    }
                }
            }
            .build()
            .show()
    }

    private fun setupClickListeners() {
        headerBinding.menu.setOnClickListener {
            openPreferencesPanel()
        }

        headerBinding.sortStyle.setOnClickListener {
            childFragmentManager.showFolderHierarchySortDialog()
        }

        headerBinding.search.setOnClickListener {
            openSearch()
        }

        headerBinding.listStyle.setOnClickListener {
            childFragmentManager.showListStyleDialog(GenericListStyleDialog.Companion.PANEL.FOLDERS_HIERARCHY)
        }
    }

    private fun updateContents(contents: FolderHierarchyViewModel.FolderHierarchyContents) {
        if (adapter == null) {
            adapter = AdapterFolderHierarchy(contents)
            adapter?.setCallbacks(object : GeneralAdapterCallbacks {
                override fun onFolderClicked(folder: Folder, view: View) {
                    openFragment(newInstance(folder.path), TAG)
                }

                override fun onSongClicked(songs: MutableList<Audio>, position: Int, view: View) {
                    handlePlaybackAction(
                            isShuffle = false,
                            songs = songs,
                            position = position)
                }

                override fun onSongLongClicked(songs: List<Audio>, position: Int, imageView: ImageView?) {
                    openSongsMenu(songs, position, imageView)
                }
            })

            binding.recyclerView.adapter = adapter
            binding.recyclerView.scheduleLayoutAnimation()
        } else {
            adapter?.updateContents(contents)
            if (binding.recyclerView.adapter == null) {
                binding.recyclerView.adapter = adapter
                binding.recyclerView.scheduleLayoutAnimation()
            }
        }

        val folderCount = contents.subFolders.size
        val songCount = contents.songs.size

        headerBinding.count.text = buildString {
            if (folderCount > 0) append(getString(R.string.x_folders, folderCount))
            if (folderCount > 0 && songCount > 0) append("  ·  ")
            if (songCount > 0) append(resources.getQuantityString(R.plurals.number_of_songs, songCount, songCount))
            if (folderCount == 0 && songCount == 0) append(getString(R.string.folders_hierarchy))
        }

        headerBinding.sortStyle.setCurrentSortStyle()
        headerBinding.scroll.hideOnUnfavorableSort(
                sorts = listOf(CommonPreferencesConstants.BY_NAME, CommonPreferencesConstants.BY_PATH),
                preference = FolderHierarchyPreferences.getSortStyle()
        )
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        when (key) {
            FolderHierarchyPreferences.LAYOUT_MODE_PORTRAIT,
            FolderHierarchyPreferences.LAYOUT_MODE_LANDSCAPE -> {
                adapter?.layoutMode = FolderHierarchyPreferences.getLayoutMode()
                applyGridSizeUpdate(binding.recyclerView, FolderHierarchyPreferences.getLayoutMode().spanCount)
            }
        }
    }

    companion object {
        const val TAG = "FoldersHierarchy"
        private const val KEY_FOLDER_PATH = "folder_path"

        /** Root entry point — no folder path, shows top-level folders. */
        fun newInstance(): FoldersHierarchy {
            return FoldersHierarchy().apply {
                arguments = Bundle()
            }
        }

        /** Opens the contents of [folderPath] in a new hierarchy level. */
        fun newInstance(folderPath: String): FoldersHierarchy {
            return FoldersHierarchy().apply {
                arguments = Bundle().apply {
                    putString(KEY_FOLDER_PATH, folderPath)
                }
            }
        }
    }
}
