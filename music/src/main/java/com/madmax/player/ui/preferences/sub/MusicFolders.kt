package com.madmax.player.ui.preferences.sub

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.util.Log
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.madmax.player.R
import com.madmax.player.core.library.MusicFolderFinder
import com.madmax.player.decorations.popups.PopupMenuItem
import com.madmax.player.decorations.popups.SharedScrollViewPopup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.core.net.toUri
import com.madmax.player.adapters.ui.lists.AdapterFolderList
import com.madmax.player.databinding.FragmentGenericRecyclerViewBinding
import com.madmax.player.extensions.fragments.MediaFragment
import com.madmax.player.preferences.SAFPreferences

/**
 * The "Music Folders" preference panel.
 *
 * Shows the user all the folders they've already granted access to,
 * lets them add more via the system's folder picker (SAF), and lets
 * them remove any folder they no longer want the app to scan.
 *
 * We use the Storage Access Framework here instead of asking for broad
 * storage permissions — much friendlier, and Play Store approved.
 *
 * @author Hamza417
 */
class MusicFolders : MediaFragment() {

    private lateinit var binding: FragmentGenericRecyclerViewBinding

    /**
     * Opens the system folder picker. When the user picks a folder, we lock in
     * a persistent read permission so we can still access it after a reboot.
     */
    private val folderPickerLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            // Lock in the permission so it survives process restarts and reboots.
            // Without this call, the grant expires when the process dies.
            requireContext().contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
            SAFPreferences.addTreeUri(uri.toString())
            refreshList()
        }
    }

    /** Asks for the audio permission MediaStore needs before folders can be found. */
    private val audioPermissionLauncher = registerForActivityResult(
            ActivityResultContracts.RequestPermission()
    ) { granted ->
        val anchor = pendingAddAnchor
        pendingAddAnchor = null
        if (granted && anchor != null) {
            showAddChoices(anchor)
        } else {
            folderPickerLauncher.launch(null)
        }
    }

    private var pendingAddAnchor: View? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentGenericRecyclerViewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        postponeEnterTransition()
        requireHiddenMiniPlayer()

        binding.recyclerView.adapter = buildAdapter()
        view.startTransitionOnPreDraw()
    }

    /**
     * Builds a fresh adapter from the current set of saved URIs.
     */
    private fun buildAdapter(): AdapterFolderList {
        return AdapterFolderList(
                uris = SAFPreferences.getTreeUris().toList(),
                onAdd = { anchor -> onAddTapped(anchor) },
                onRemove = { uriString ->
                    removeFolder(uriString)
                }
        )
    }

    /**
     * The + button: offers the music folders MediaStore knows about (auto-find), plus the
     * plain folder picker. Asks for the audio permission first when it is missing.
     */
    private fun onAddTapped(anchor: View) {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Manifest.permission.READ_MEDIA_AUDIO
        } else {
            Manifest.permission.READ_EXTERNAL_STORAGE
        }
        if (ContextCompat.checkSelfPermission(requireContext(), permission) == PackageManager.PERMISSION_GRANTED) {
            showAddChoices(anchor)
        } else {
            pendingAddAnchor = anchor
            audioPermissionLauncher.launch(permission)
        }
    }

    private fun showAddChoices(anchor: View) {
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val granted = SAFPreferences.getTreeUris().mapNotNull { uri ->
                runCatching { DocumentsContract.getTreeDocumentId(uri.toUri()) }.getOrNull()
            }
            val found = withContext(Dispatchers.IO) { findMusicFolders(appContext) }
                .filterNot { MusicFolderFinder.isCovered(it, granted) }
            if (found.isEmpty()) {
                folderPickerLauncher.launch(null)
                return@launch
            }
            val items = buildList {
                add(PopupMenuItem(title = getString(R.string.choose_folder)))
                found.forEach { f ->
                    add(PopupMenuItem(
                            title = f.folder,
                            summary = resources.getQuantityString(R.plurals.found_folder_songs, f.songs, f.songs)))
                }
            }
            SharedScrollViewPopup(
                    container = requireContainerView(),
                    anchorView = anchor,
                    menuItems = items,
                    onMenuItemClick = { index ->
                        val pick = found.getOrNull(index - 1)
                        folderPickerLauncher.launch(pick?.let {
                            DocumentsContract.buildDocumentUri(EXTERNAL_STORAGE_AUTHORITY, it.documentId)
                        })
                    },
                    onDismiss = {}
            ).show()
        }
    }

    /** Where MediaStore says audio files are, grouped into top-level folders. */
    private fun findMusicFolders(context: Context): List<MusicFolderFinder.Found> {
        val files = ArrayList<Pair<String, String?>>()
        val projection = arrayOf(MediaStore.Audio.Media.VOLUME_NAME, MediaStore.Audio.Media.RELATIVE_PATH)
        try {
            context.contentResolver.query(
                    MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL),
                    projection, null, null, null
            )?.use { cursor ->
                val volume = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.VOLUME_NAME)
                val path = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
                while (cursor.moveToNext()) {
                    files.add((cursor.getString(volume) ?: "external_primary") to cursor.getString(path))
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "No access to MediaStore audio", e)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "MediaStore audio query failed", e)
        }
        return MusicFolderFinder.group(files)
    }

    /**
     * Revokes the persistent permission for the given URI and removes it from
     * our saved set. After this, the app can no longer read that folder.
     */
    private fun removeFolder(uriString: String) {
        val uri = uriString.toUri()

        // Release the persistable permission so the system knows we no longer need
        // that grant. It's good practice — and the right thing to do for privacy.
        try {
            requireContext().contentResolver.releasePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // The permission may have already been revoked by the system or the user,
            // so it's safe to swallow this and continue removing it from our list.
        }

        SAFPreferences.removeTreeUri(uriString)
        refreshList()
    }

    /**
     * Tells the recycler view to rebuild itself with the latest list of folders.
     */
    private fun refreshList() {
        (binding.recyclerView.adapter as? AdapterFolderList)?.submitList(
                SAFPreferences.getTreeUris().toList()
        )
    }

    override fun getTransitionType(): TransitionType {
        return TransitionType.DRIFT
    }

    override val wantsMiniPlayerVisible: Boolean
        get() = false

    companion object {
        fun newInstance(): MusicFolders {
            return MusicFolders()
        }

        const val TAG = "MusicFolders"
        private const val EXTERNAL_STORAGE_AUTHORITY = "com.android.externalstorage.documents"
    }
}

