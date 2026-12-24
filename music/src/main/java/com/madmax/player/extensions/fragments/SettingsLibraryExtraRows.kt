package com.madmax.player.extensions.fragments

import com.madmax.player.R
import com.madmax.player.core.library.LibraryNames
import com.madmax.player.core.library.TagEncoding
import com.madmax.player.core.library.TrackNumbers
import com.madmax.player.core.playback.AlbumShuffle
import com.madmax.player.core.playback.ShuffleRandomness
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.preferences.LibraryPreferences
import com.madmax.player.preferences.PlaybackPreferences
import com.madmax.player.preferences.SearchPreferences
import com.madmax.player.preferences.ShufflePreferences
import java.util.function.Supplier

/*
 * Extra rows of the Library settings screen: list filtering, artist tag splitting, queue
 * and shuffle behaviour, playlist clean-up and rescanning when storage changes.
 * Added to the screen by [buildLibraryPanel].
 */

private fun switchRow(title: Int, summary: Int, get: () -> Boolean, set: (Boolean) -> Unit) = Preference(
        title = title,
        summary = summary,
        icon = -1,
        type = PreferenceType.SWITCH,
        onPreferenceAction = { view, _ -> set((view as MadMaxSwitch).isChecked) },
        valueProvider = Supplier { get() }
)

private fun BasePreferenceFragment.artistSplitLabel(mode: Int): String = getString(when (mode) {
    LibraryNames.SPLIT_SYMBOLS -> R.string.artist_split_symbols
    LibraryNames.SPLIT_SEMICOLON_SLASH -> R.string.artist_split_semicolon_slash
    LibraryNames.SPLIT_SEMICOLON -> R.string.artist_split_semicolon
    LibraryNames.SPLIT_GUESTS -> R.string.artist_split_guests
    LibraryNames.SPLIT_NONE -> R.string.artist_split_none
    else -> R.string.artist_split_all
})

private fun BasePreferenceFragment.shuffleModeLabel(mode: Int): String =
    getString(if (mode == AlbumShuffle.MODE_ALBUMS) R.string.albums else R.string.songs)

/** Queue, shuffle and tap behaviour, shown under Queue Management. */
internal fun BasePreferenceFragment.libraryQueueExtraRows(): List<Preference> = listOf(
        switchRow(R.string.queue_clear_on_add_list, R.string.queue_clear_on_add_list_summary,
                PlaybackPreferences::isQueueClearOnAddList, PlaybackPreferences::setQueueClearOnAddList),
        switchRow(R.string.queue_add_ignores_shuffle, R.string.queue_add_ignores_shuffle_summary,
                PlaybackPreferences::isQueueAddIgnoresShuffle, PlaybackPreferences::setQueueAddIgnoresShuffle),
        choicePopup(R.string.shuffle_mode, R.string.shuffle_mode_summary, AlbumShuffle.MODES,
                { shuffleModeLabel(it) },
                ShufflePreferences::getShuffleMode, ShufflePreferences::setShuffleMode),
        sliderRow(R.string.shuffle_randomness, R.string.shuffle_randomness_summary,
                ShuffleRandomness.MIN, ShuffleRandomness.MAX, ShuffleRandomness.DEFAULT,
                ShufflePreferences::getShuffleRandomness, ShufflePreferences::setShuffleRandomness,
                { getString(R.string.percent_value, it) }),
        switchRow(R.string.restart_on_tap_current, R.string.restart_on_tap_current_summary,
                LibraryPreferences::isRestartOnTapCurrent, LibraryPreferences::setRestartOnTapCurrent),
        switchRow(R.string.search_play_only_tapped, R.string.search_play_only_tapped_summary,
                SearchPreferences::isPlayOnlyTapped, { SearchPreferences.setPlayOnlyTapped(it) })
)

private val TAG_ENCODING_LABELS = intArrayOf(
        R.string.tag_encoding_off,
        R.string.tag_encoding_1250,
        R.string.tag_encoding_1251,
        R.string.tag_encoding_koi8r,
        R.string.tag_encoding_1253,
        R.string.tag_encoding_1254,
        R.string.tag_encoding_1255,
        R.string.tag_encoding_1256,
        R.string.tag_encoding_1257,
        R.string.tag_encoding_1258,
        R.string.tag_encoding_tis620,
        R.string.tag_encoding_sjis,
        R.string.tag_encoding_euckr,
        R.string.tag_encoding_gbk,
        R.string.tag_encoding_big5)

/** Tag Encoding: which code page old Latin-1 tags are decoded in, see TagEncoding. */
internal fun BasePreferenceFragment.tagEncodingRow(): Preference = choicePopup(
        R.string.tag_encoding, R.string.tag_encoding_summary,
        TagEncoding.CHARSETS.indices.toList().toIntArray(),
        { getString(TAG_ENCODING_LABELS[it]) },
        { TagEncoding.CHARSETS.indexOf(LibraryPreferences.getTagEncoding()).coerceAtLeast(0) },
        { LibraryPreferences.setTagEncoding(TagEncoding.CHARSETS[it]) })

/** Playlist clean-up after deleting songs, shown under Playlists. */
internal fun BasePreferenceFragment.libraryPlaylistExtraRows(): List<Preference> = listOf(
        switchRow(R.string.remove_deleted_from_playlists, R.string.remove_deleted_from_playlists_summary,
                LibraryPreferences::isRemoveDeletedFromPlaylists, LibraryPreferences::setRemoveDeletedFromPlaylists)
)

/** Hiding unknown entries and artist tag splitting, shown under Metadata. */
internal fun BasePreferenceFragment.libraryMetadataExtraRows(): List<Preference> = listOf(
        switchRow(R.string.hide_unknown_entries, R.string.hide_unknown_entries_summary,
                LibraryPreferences::isHideUnknownEntries, LibraryPreferences::setHideUnknownEntries),
        choicePopup(R.string.artist_split_mode, R.string.artist_split_mode_summary, LibraryNames.SPLIT_MODES,
                { artistSplitLabel(it) },
                LibraryPreferences::getArtistSplitMode, LibraryPreferences::setArtistSplitMode),
        tagEncodingRow(),
        choicePopup(R.string.track_numbers, R.string.track_numbers_summary,
                intArrayOf(TrackNumbers.MODE_OFF, TrackNumbers.MODE_ALBUMS, TrackNumbers.MODE_ALL),
                { getString(when (it) {
                    TrackNumbers.MODE_OFF -> R.string.track_numbers_off
                    TrackNumbers.MODE_ALL -> R.string.track_numbers_all
                    else -> R.string.track_numbers_albums
                }) },
                LibraryPreferences::getTrackNumbersMode, LibraryPreferences::setTrackNumbersMode)
)

/** Rescanning when a card or USB drive comes or goes, shown with the scan options. */
internal fun BasePreferenceFragment.libraryScannerExtraRows(): List<Preference> = listOf(
        switchRow(R.string.scan_on_file_change, R.string.scan_on_file_change_summary,
                LibraryPreferences::isScanOnFileChange, LibraryPreferences::setScanOnFileChange),
        switchRow(R.string.rescan_on_storage_change, R.string.rescan_on_storage_change_summary,
                LibraryPreferences::isRescanOnStorageChange, LibraryPreferences::setRescanOnStorageChange)
)
