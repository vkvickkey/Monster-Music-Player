package com.madmax.player.ui.pages

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.madmax.player.R
import com.madmax.player.adapters.ui.page.PageAdapter
import com.madmax.player.databinding.FragmentPageFolderBinding
import com.madmax.player.decorations.popups.PopupMenuItem
import com.madmax.player.decorations.popups.SharedScrollViewPopup
import com.madmax.player.dialogs.playlists.AddMultipleToPlaylistDialog.Companion.showAddMultipleToPlaylistDialog
import com.madmax.player.engine.managers.MediaPlaybackManager
import com.madmax.player.extensions.fragments.BasePageFragment
import com.madmax.player.repository.constants.BundleConstants
import com.madmax.player.repository.models.Folder
import com.madmax.player.utils.ParcelUtils.parcelable
import com.madmax.player.viewmodels.viewer.FolderViewerViewModel
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.lifecycle.withCreationCallback
import kotlinx.coroutines.launch

@AndroidEntryPoint
class FolderPage : BasePageFragment() {

    private lateinit var binding: FragmentPageFolderBinding

    private val folder: Folder by lazy {
        requireArguments().parcelable(BundleConstants.FOLDER)
            ?: throw IllegalArgumentException("Folder is required")
    }

    private val folderViewerViewModel by viewModels<FolderViewerViewModel>(
            extrasProducer = {
                defaultViewModelCreationExtras.withCreationCallback<FolderViewerViewModel.Factory> {
                    it.create(folder = folder)
                }
            }
    )

    override val pageRecyclerView: RecyclerView
        get() = binding.recyclerView

    override val pageType: PageAdapter.PageType by lazy { PageAdapter.PageType.FolderPage(folder) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentPageFolderBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        collectPageData { folderViewerViewModel.data }
    }

    override fun resortPageData() {
        folderViewerViewModel.resort()
    }

    override fun onMenuClicked(view: View) {
        viewLifecycleOwner.lifecycleScope.launch {
            val currentData = folderViewerViewModel.data.value ?: return@launch

            SharedScrollViewPopup(
                    container = requireContainerView(),
                    anchorView = view,
                    menuItems = listOf(
                            PopupMenuItem(title = R.string.play, icon = R.drawable.ic_play),
                            PopupMenuItem(title = R.string.shuffle, icon = R.drawable.ic_shuffle),
                            PopupMenuItem(title = R.string.add_to_queue, icon = R.drawable.ic_add_to_queue),
                            PopupMenuItem(title = R.string.add_to_playlist, icon = R.drawable.ic_add_to_playlist),
                            PopupMenuItem(title = R.string.send, icon = R.drawable.ic_send)
                    ),
                    onMenuItemClick = {
                        when (it) {
                            R.string.play -> setMediaItems(currentData.songs.toMutableList(), 0)
                            R.string.shuffle -> shuffleMediaItems(currentData.songs)
                            R.string.add_to_queue -> MediaPlaybackManager.addAllToQueue(currentData.songs)
                            R.string.add_to_playlist -> parentFragmentManager.showAddMultipleToPlaylistDialog(currentData.songs)
                            R.string.send -> shareAudioList(currentData.songs)
                        }
                    },
                    onDismiss = {}
            ).show()
        }
    }

    companion object {
        const val TAG = "FolderPage"

        fun newInstance(folder: Folder): FolderPage {
            val args = Bundle()
            // Strip the song paths before parceling — they can be huge for big libraries
            // and will blow past the 1 MB Binder transaction limit in no time. The
            // ViewModel fetches the songs fresh from the repository anyway.
            args.putParcelable(BundleConstants.FOLDER, folder.copy(songPaths = emptyList()))
            val fragment = FolderPage()
            fragment.arguments = args
            return fragment
        }
    }
}


