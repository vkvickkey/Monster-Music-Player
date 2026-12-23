package com.madmax.player.extensions.fragments

import android.text.format.DateUtils
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.madmax.player.R
import com.madmax.player.core.playback.PlayCountPolicy
import com.madmax.player.core.library.MixSize
import com.madmax.player.core.playback.QueuePolicy
import com.madmax.player.decorations.popups.PopupMenuItem
import com.madmax.player.decorations.popups.SharedScrollViewPopup
import com.madmax.player.decorations.seekbars.MadMaxSeekbar
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.models.SeekbarState
import com.madmax.player.preferences.HomePreferences
import com.madmax.player.preferences.LibraryPreferences
import com.madmax.player.preferences.PlaybackPreferences
import com.madmax.player.repository.repositories.PlaylistRepository
import com.madmax.player.repository.repositories.SongStatRepository
import com.madmax.player.repository.services.AudioDatabaseService
import com.madmax.player.ui.preferences.sub.ArtistWhitelist
import com.madmax.player.ui.preferences.sub.MusicFolders
import com.bumptech.glide.Glide
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.function.Supplier

/**
 * Rows of the Library settings screen, shown by [BasePreferenceFragment.createLibraryPanel].
 * Kept in its own file to keep BasePreferenceFragment small; as an extension it reaches the
 * fragment's protected helpers through the `panel…` bridges declared there.
 */
internal fun BasePreferenceFragment.buildLibraryPanel(): List<Preference> {
    val preferences = mutableListOf<Preference>()

    val folders = Preference(
            title = R.string.manage_music_folders,
            summary = R.string.manage_music_folders_desc,
            icon = R.drawable.ic_folder_open_outline,
            type = PreferenceType.PANEL,
            onPreferenceAction = { view, callback ->
                openFragment(MusicFolders.newInstance(), MusicFolders.TAG)
            }
    )

    val scanLibrary = Preference(
            title = R.string.scan_library,
            summary = R.string.scan_library_summary,
            icon = R.drawable.ic_search,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { view, callback ->
                panelSureDialog {
                    if (it) {
                        AudioDatabaseService.refreshScan(requireContext())
                    }
                }
            }
    )

    val refreshLibrary = Preference(
            title = R.string.refresh_library,
            summary = R.string.refresh_library_summary,
            icon = R.drawable.ic_refresh,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { view, callback ->
                panelSureDialog {
                    if (it) {
                        AudioDatabaseService.wipeScan(requireContext())
                    }
                }
            }
    )

    val scannerOnResumeToggle = Preference(
            title = R.string.scan_on_resume,
            summary = R.string.scan_on_resume_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setScannerOnResumeEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isScannerOnResumeEnabled()
            }
    )

    val activityHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.activity)

    val pauseActivityToggle = Preference(
            title = R.string.pause_activity,
            summary = R.string.pause_activity_summary,
            icon = R.drawable.ic_pause,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setActivityPaused((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isActivityPaused()
            }
    )

    val clearPlaybackStats = Preference(
            title = R.string.clear_playback_stats,
            summary = R.string.clear_playback_stats_summary,
            icon = -1,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { view, callback ->
                panelSureDialog {
                    if (it) {
                        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Default) {
                            SongStatRepository(requireContext()).wipeStats()

                            withContext(Dispatchers.Main) {
                                showWarning(R.string.done)
                            }
                        }
                    }
                }
            }
    )

    val queueManagementHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.queue_management)

    val confirmQueueReplacementToggle = Preference(
            title = R.string.confirm_queue_replacement,
            summary = R.string.confirm_queue_replacement_summary,
            icon = R.drawable.ic_queue,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setConfirmQueueReplacementEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isConfirmQueueReplacementEnabled()
            }
    )

    val playNextKeepOrderToggle = Preference(
            title = R.string.play_next_keep_order,
            summary = R.string.play_next_keep_order_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                PlaybackPreferences.setPlayNextKeepOrder((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier { PlaybackPreferences.isPlayNextKeepOrder() }
    )

    val queueEndPopup = choicePopup(
            R.string.queue_end_action, R.string.queue_end_action_summary,
            QueuePolicy.END_ACTIONS,
            {
                getString(if (it == QueuePolicy.END_STAY_ON_LAST) R.string.queue_end_stay_on_last
                else R.string.queue_end_go_to_first)
            },
            PlaybackPreferences::getQueueEndAction, PlaybackPreferences::setQueueEndAction)

    val mixSizePopup = choicePopup(
            R.string.mix_size, R.string.mix_size_summary,
            MixSize.CHOICES,
            { getString(R.string.mix_size_songs, it) },
            HomePreferences::getMixSize, HomePreferences::setMixSize)

    val playlistsHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.playlists)

    val playlistAddAtStartToggle = Preference(
            title = R.string.playlist_add_at_start,
            summary = R.string.playlist_add_at_start_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                LibraryPreferences.setPlaylistAddAtStart((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier { LibraryPreferences.isPlaylistAddAtStart() }
    )

    val playlistAllowDuplicatesToggle = Preference(
            title = R.string.playlist_allow_duplicates,
            summary = R.string.playlist_allow_duplicates_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                LibraryPreferences.setPlaylistAllowDuplicates((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier { LibraryPreferences.isPlaylistAllowDuplicates() }
    )

    val removeMissingFromPlaylists = Preference(
            title = R.string.remove_missing_from_playlists,
            summary = R.string.remove_missing_from_playlists_summary,
            icon = -1,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { _, _ ->
                panelSureDialog {
                    if (it) {
                        val appContext = requireContext().applicationContext
                        viewLifecycleOwner.lifecycleScope.launch {
                            val removed = PlaylistRepository(appContext).removeSongsMissingFromLibrary()
                            showWarning(appContext.resources.getQuantityString(
                                    R.plurals.playlist_entries_removed, removed, removed))
                        }
                    }
                }
            }
    )

    val metadataHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.metadata)

    val ignoreArticlesToggle = Preference(
            title = R.string.ignore_articles_in_sort,
            summary = R.string.ignore_articles_in_sort_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                LibraryPreferences.setIgnoreArticlesInSort((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier { LibraryPreferences.isIgnoreArticlesInSort() }
    )

    val albumArtistsInsteadOfArtists = Preference(
            title = R.string.show_album_artists,
            summary = R.string.show_album_artists_summary,
            icon = R.drawable.ic_artist,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setAlbumArtistOverArtist((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isAlbumArtistOverArtist()
            }
    )

    val artistWhitelist = Preference(
            title = R.string.artist_whitelist,
            summary = R.string.artist_whitelist_desc,
            icon = R.drawable.ic_artist,
            type = PreferenceType.PANEL,
            onPreferenceAction = { view, callback ->
                openFragment(ArtistWhitelist.newInstance(), ArtistWhitelist.TAG)
            }
    )

    val musicBrainz = Preference(
            title = R.string.musicbrainz_enabled,
            summary = R.string.musicbrainz_enabled_summary,
            icon = R.drawable.ic_file_info,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setMusicBrainzEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isMusicBrainzEnabled()
            }
    )

    val albumArtHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.album_art)

    val mediaStoreArt = Preference(
            title = R.string.prefer_media_store_art,
            summary = R.string.prefer_media_store_art_summary,
            icon = R.drawable.ic_image,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setUseMediaStoreArtwork((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isUseMediaStoreArtwork()
            }
    )

    val scannerHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.scanner)

    val minimumAudioLength = Preference(
            title = R.string.minimum_audio_length,
            summary = R.string.minimum_audio_length_summary,
            icon = R.drawable.ic_hourglass,
            type = PreferenceType.SLIDER,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setMinimumAudioLength((view as MadMaxSeekbar).getProgress().toInt())
            },
            valueProvider = Supplier {
                SeekbarState(
                        position = LibraryPreferences.getMinimumAudioLength().toFloat(),
                        max = 600F, // 10 minutes max
                        min = 0F,
                        default = 0F,
                        leftLabel = false,
                        rightLabel = true,
                        rightLabelProvider = { progress, _, _ ->
                            DateUtils.formatElapsedTime(progress.toLong())
                        },
                )
            }
    )

    val minimumAudioSize = Preference(
            title = R.string.minimum_audio_size,
            summary = R.string.minimum_audio_size_summary,
            icon = R.drawable.ic_filter,
            type = PreferenceType.SLIDER,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setMinimumAudioSize((view as MadMaxSeekbar).getProgress().toInt())
            },
            valueProvider = Supplier {
                SeekbarState(
                        position = LibraryPreferences.getMinimumAudioSize().toFloat(),
                        max = 1024 * 20F, // 20 MB max
                        min = 0F,
                        default = 0F,
                        leftLabel = false,
                        rightLabel = true,
                        rightLabelProvider = { progress, _, _ ->
                            String.format(Locale.getDefault(), "%d MB", (progress / 1024).toInt())
                        },
                )
            }
    )

    val filtersHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.filters)

    val skipHiddenFilesToggle = Preference(
            title = R.string.skip_hidden_files,
            summary = R.string.skip_hidden_files_summary,
            icon = R.drawable.ic_dot_16dp,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setSkipHiddenFiles((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isSkipHiddenFiles()
            }
    )

    val skipHiddenFoldersToggle = Preference(
            title = R.string.skip_hidden_folders,
            summary = R.string.skip_hidden_folders_summary,
            icon = R.drawable.ic_folder,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                LibraryPreferences.setSkipHiddenFolders((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isSkipHiddenFolders()
            }
    )

    val cacheHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.cache)

    val clearImageCache = Preference(
            title = R.string.clear_image_cache,
            summary = R.string.clear_image_cache_summary,
            icon = R.drawable.ic_image,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { view, callback ->
                panelSureDialog {
                    if (it) {
                        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.Default) {
                            Glide.get(requireContext()).clearDiskCache() // Requires bg thread

                            withContext(Dispatchers.Main) {
                                Glide.get(requireContext()).clearMemory() // Requires main thread
                                showWarning(R.string.done) // Obviously main thread as well
                            }
                        }
                    }
                }
            }
    )

    fun countAsPlayedLabel(percent: Int): String =
        if (percent <= 0) getString(R.string.count_as_played_on_start)
        else getString(R.string.count_as_played_percent, percent)

    val countAsPlayedPopup = Preference(
            title = R.string.count_as_played,
            summary = R.string.count_as_played_summary,
            icon = -1,
            type = PreferenceType.POPUP,
            valueProvider = { countAsPlayedLabel(PlaybackPreferences.getCountAsPlayedPercent()) },
            onPreferenceAction = { view, _ ->
                val choices = PlayCountPolicy.PERCENT_CHOICES
                SharedScrollViewPopup(
                        container = panelContainerView(),
                        anchorView = view,
                        menuItems = choices.map { PopupMenuItem(title = countAsPlayedLabel(it)) },
                        onMenuItemClick = { index ->
                            choices.getOrNull(index)?.let { percent ->
                                PlaybackPreferences.setCountAsPlayedPercent(percent)
                                (view as TextView).text = countAsPlayedLabel(percent)
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    val scanVideoContainersToggle = Preference(
            title = R.string.scan_video_containers,
            summary = R.string.scan_video_containers_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                LibraryPreferences.setScanVideoContainers((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isScanVideoContainers()
            }
    )

    val cueSheetsToggle = Preference(
            title = R.string.cue_sheets,
            summary = R.string.cue_sheets_summary,
            icon = -1,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, _ ->
                LibraryPreferences.setCueSheetsEnabled((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                LibraryPreferences.isCueSheetsEnabled()
            }
    )

    preferences.add(folders)
    preferences.add(scanLibrary)
    preferences.add(refreshLibrary)
    preferences.add(scannerOnResumeToggle)
    preferences.addAll(libraryScannerExtraRows())
    preferences.add(activityHeader)
    preferences.add(pauseActivityToggle)
    preferences.add(countAsPlayedPopup)
    preferences.add(clearPlaybackStats)
    preferences.add(queueManagementHeader)
    preferences.add(confirmQueueReplacementToggle)
    preferences.add(playNextKeepOrderToggle)
    preferences.add(queueEndPopup)
    preferences.add(mixSizePopup)
    preferences.addAll(libraryQueueExtraRows())
    preferences.add(playlistsHeader)
    preferences.add(playlistAddAtStartToggle)
    preferences.add(playlistAllowDuplicatesToggle)
    preferences.add(removeMissingFromPlaylists)
    preferences.addAll(libraryPlaylistExtraRows())
    preferences.add(metadataHeader)
    preferences.add(albumArtistsInsteadOfArtists)
    preferences.add(ignoreArticlesToggle)
    preferences.add(artistWhitelist)
    preferences.addAll(libraryMetadataExtraRows())
    preferences.addAll(lyricsNetworkRows())
    preferences.add(musicBrainz)
    preferences.add(albumArtHeader)
    preferences.add(mediaStoreArt)
    preferences.add(scannerHeader)
    preferences.add(minimumAudioLength)
    preferences.add(minimumAudioSize)
    preferences.add(scanVideoContainersToggle)
    preferences.add(cueSheetsToggle)
    preferences.add(filtersHeader)
    preferences.add(skipHiddenFilesToggle)
    preferences.add(skipHiddenFoldersToggle)
    preferences.add(cacheHeader)
    preferences.add(clearImageCache)

    return preferences
}

private const val TAG = "BasePreferenceFragment"
