package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.core.library.LibraryNames
import com.madmax.player.manager.SharedPreferences

object LibraryPreferences {

    private const val USE_MEDIASTORE_ARTWORK = "use_mediastore_artwork"
    private const val SCANNER_ON_RESUME = "scanner_on_resume"
    private const val PAUSE_ACTIVITY = "pause_activity"
    const val ALBUM_ARTIST_OVER_ARTIST = "album_artist_over_artist"
    const val IGNORE_ARTICLES_IN_SORT = "ignore_articles_in_sort"

    /**
     * Key used to store whether the user wants the app to fetch artist info
     * from MusicBrainz. When disabled, no network requests are made to MusicBrainz.
     */
    const val MUSICBRAINZ_ENABLED = "musicbrainz_enabled"

    const val MINIMUM_AUDIO_LENGTH = "minimum_audio_length"
    const val MINIMUM_AUDIO_SIZE = "minimum_audio_size"

    const val SKIP_HIDDEN_FILES = "skip_hidden_files"
    const val SKIP_HIDDEN_FOLDERS = "skip_hidden_folders"

    /**
     * Key used to store whether the user wants a confirmation dialog before an existing,
     * non-empty playback queue is silently replaced (e.g. when tapping a song inside a
     * Music Folder / Album / Artist / Playlist page while a different queue is loaded).
     */
    const val CONFIRM_QUEUE_REPLACEMENT = "confirm_queue_replacement"

    private const val ARTIST_WHITELIST = "artist_whitelist"

    // ----------------------------------------------------------------------------------------------------- //

    fun getArtistWhitelist(): Set<String> {
        return SharedPreferences.getSharedPreferences()
            .getStringSet(ARTIST_WHITELIST, emptySet()) ?: emptySet()
    }

    fun addWhitelistedArtist(artist: String) {
        val current = getArtistWhitelist().toMutableSet()
        current.add(artist)
        SharedPreferences.getSharedPreferences().edit {
            putStringSet(ARTIST_WHITELIST, current)
        }
    }

    fun removeWhitelistedArtist(artist: String) {
        val current = getArtistWhitelist().toMutableSet()
        current.remove(artist)

        SharedPreferences.getSharedPreferences().edit {
            putStringSet(ARTIST_WHITELIST, current)
        }
    }

    // ----------------------------------------------------------------------------------------------------- //

    fun getMinimumAudioLength(): Int {
        return SharedPreferences.getSharedPreferences().getInt(MINIMUM_AUDIO_LENGTH, 0)
    }

    fun setMinimumAudioLength(length: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(MINIMUM_AUDIO_LENGTH, length) }
    }

    // ----------------------------------------------------------------------------------------------------- //

    fun getMinimumAudioSize(): Int {
        return SharedPreferences.getSharedPreferences().getInt(MINIMUM_AUDIO_SIZE, 0)
    }

    fun setMinimumAudioSize(size: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(MINIMUM_AUDIO_SIZE, size) }
    }

    // ----------------------------------------------------------------------------------------------------- //

    fun isSkipHiddenFiles(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SKIP_HIDDEN_FILES, false)
    }

    fun setSkipHiddenFiles(skip: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SKIP_HIDDEN_FILES, skip) }
    }

    // ----------------------------------------------------------------------------------------------------- //

    fun isSkipHiddenFolders(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SKIP_HIDDEN_FOLDERS, false)
    }

    fun setSkipHiddenFolders(skip: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SKIP_HIDDEN_FOLDERS, skip) }
    }

    // ----------------------------------------------------------------------------------------------------- //

    fun isUseMediaStoreArtwork(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(USE_MEDIASTORE_ARTWORK, true)
    }

    fun setUseMediaStoreArtwork(use: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(USE_MEDIASTORE_ARTWORK, use) }
    }

    // ------------------------------------------------------------------------------------------------------ //

    /**
     * Skip a leading "The", "A" or "An" when sorting artists, album artists, albums and composers
     * by name. Off by default so existing lists keep their order after the update.
     */
    fun isIgnoreArticlesInSort(): Boolean {
        return SharedPreferences.getSharedPreferences()
            .getBoolean(IGNORE_ARTICLES_IN_SORT, false)
    }

    fun setIgnoreArticlesInSort(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(IGNORE_ARTICLES_IN_SORT, enabled)
        }
    }

    /**
     * Whether the scanner also picks up `.ts` and `.webm` files. These are video containers
     * that often hold audio only (for example downloaded streams), but can also be videos.
     * Poweramp skips video files by default; MadMax keeps scanning them by default so
     * existing libraries do not lose tracks after the update.
     */
    const val SCAN_VIDEO_CONTAINERS = "scan_video_container_files"

    fun isScanVideoContainers(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SCAN_VIDEO_CONTAINERS, true)
    }

    fun setScanVideoContainers(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(SCAN_VIDEO_CONTAINERS, enabled)
        }
    }

    /**
     * Whether `.cue` sheets split single-file albums into their tracks (Poweramp: CUE sheets).
     * When on, the whole-file "disc image" entry is hidden while its sheet covers it.
     */
    const val CUE_SHEETS = "cue_sheets_enabled"

    /** New songs go to the start of a playlist instead of the end. */
    const val PLAYLIST_ADD_AT_START = "playlist_add_at_start"

    fun isPlaylistAddAtStart(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PLAYLIST_ADD_AT_START, false)
    }

    fun setPlaylistAddAtStart(atStart: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(PLAYLIST_ADD_AT_START, atStart)
        }
    }

    /** Code page for old tags read as Latin-1 (TagEncoding.CHARSETS); "" = off. Applies on the next scan. */
    const val TAG_ENCODING = "tag_encoding"

    fun getTagEncoding(): String {
        return SharedPreferences.getSharedPreferences().getString(TAG_ENCODING, "") ?: ""
    }

    fun setTagEncoding(charset: String) {
        SharedPreferences.getSharedPreferences().edit {
            putString(TAG_ENCODING, charset)
        }
    }

    /** Track numbers before titles: TrackNumbers.MODE_OFF / MODE_ALBUMS (default) / MODE_ALL. */
    const val TRACK_NUMBERS = "track_numbers_in_lists"

    fun getTrackNumbersMode(): Int =
        SharedPreferences.getSharedPreferences().getInt(TRACK_NUMBERS, 1).coerceIn(0, 2)

    fun setTrackNumbersMode(mode: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(TRACK_NUMBERS, mode.coerceIn(0, 2)) }
    }

    /** Let a playlist hold the same song more than once. Off: adding a song already in it does nothing. */
    const val PLAYLIST_ALLOW_DUPLICATES = "playlist_allow_duplicates"

    fun isPlaylistAllowDuplicates(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PLAYLIST_ALLOW_DUPLICATES, false)
    }

    fun setPlaylistAllowDuplicates(allow: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(PLAYLIST_ALLOW_DUPLICATES, allow)
        }
    }

    fun isCueSheetsEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CUE_SHEETS, true)
    }

    fun setCueSheetsEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(CUE_SHEETS, enabled)
        }
    }

    fun isAlbumArtistOverArtist(): Boolean {
        return SharedPreferences.getSharedPreferences()
            .getBoolean(ALBUM_ARTIST_OVER_ARTIST, false)
    }

    fun setAlbumArtistOverArtist(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit {
            putBoolean(ALBUM_ARTIST_OVER_ARTIST, enabled)
        }
    }

    // ------------------------------------------------------------------------------------------------------ //

    fun isScannerOnResumeEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SCANNER_ON_RESUME, false)
    }

    fun setScannerOnResumeEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SCANNER_ON_RESUME, enabled) }
    }

    // ------------------------------------------------------------------------------------------------------ //

    /**
     * Due to F-Droid policy, this feature uses internet and is disabled by default to ensure app works fully offline
     * at first launch. Users can enable it if they want.
     */
    fun isMusicBrainzEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(MUSICBRAINZ_ENABLED, false)
    }

    fun setMusicBrainzEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(MUSICBRAINZ_ENABLED, enabled) }
    }

    // ------------------------------------------------------------------------------------------------------ //

    fun isActivityPaused(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(PAUSE_ACTIVITY, false)
    }

    fun setActivityPaused(paused: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(PAUSE_ACTIVITY, paused) }
    }

    // ------------------------------------------------------------------------------------------------------ //

    /**
     * Disabled by default so existing behavior (tapping a song always replaces the active
     * queue) is unchanged unless the user explicitly opts in.
     */
    fun isConfirmQueueReplacementEnabled(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(CONFIRM_QUEUE_REPLACEMENT, false)
    }

    fun setConfirmQueueReplacementEnabled(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(CONFIRM_QUEUE_REPLACEMENT, enabled) }
    }

    // ------------------------------------------------------------------------------------------------------ //

    /**
     * Leave artists, album artists and albums whose name is blank or a placeholder such as
     * "<unknown>" out of their lists. Entries with no name at all are always left out.
     */
    const val HIDE_UNKNOWN_ENTRIES = "hide_unknown_entries"

    /** Tapping the song that is already playing starts it again from 0:00. Off: only opens the player. */
    const val RESTART_ON_TAP_CURRENT = "restart_on_tap_current"

    /** After songs are deleted from the device in the app, drop their playlist entries too. */
    const val REMOVE_DELETED_FROM_PLAYLISTS = "remove_deleted_from_playlists"

    /** Scan the library again when an SD card or USB drive is mounted or removed. */
    const val RESCAN_ON_STORAGE_CHANGE = "rescan_on_storage_change"
    const val SCAN_ON_FILE_CHANGE = "scan_on_file_change"

    /** Which separators split an artist tag into several artists; one of LibraryNames.SPLIT_*. */
    const val ARTIST_SPLIT_MODE = "artist_split_mode"

    fun isHideUnknownEntries(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(HIDE_UNKNOWN_ENTRIES, false)
    }

    fun setHideUnknownEntries(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(HIDE_UNKNOWN_ENTRIES, enabled) }
    }

    fun isRestartOnTapCurrent(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(RESTART_ON_TAP_CURRENT, false)
    }

    fun setRestartOnTapCurrent(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESTART_ON_TAP_CURRENT, enabled) }
    }

    fun isRemoveDeletedFromPlaylists(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(REMOVE_DELETED_FROM_PLAYLISTS, true)
    }

    fun setRemoveDeletedFromPlaylists(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(REMOVE_DELETED_FROM_PLAYLISTS, enabled) }
    }

    /** Off by default: a scan walks every music folder, which is slow on large libraries. */
    fun isRescanOnStorageChange(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(RESCAN_ON_STORAGE_CHANGE, false)
    }

    fun setRescanOnStorageChange(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(RESCAN_ON_STORAGE_CHANGE, enabled) }
    }

    /**
     * Scan the library a few seconds after music files are added, changed or deleted while the
     * app or the player is running, and when a song fails to play because its file is gone.
     * Off by default, like [isRescanOnStorageChange], because a scan walks every music folder.
     */
    fun isScanOnFileChange(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(SCAN_ON_FILE_CHANGE, false)
    }

    fun setScanOnFileChange(enabled: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(SCAN_ON_FILE_CHANGE, enabled) }
    }

    fun getArtistSplitMode(): Int {
        val mode = SharedPreferences.getSharedPreferences().getInt(ARTIST_SPLIT_MODE, LibraryNames.SPLIT_ALL)
        return if (LibraryNames.isValidSplitMode(mode)) mode else LibraryNames.SPLIT_ALL
    }

    fun setArtistSplitMode(mode: Int) {
        val valid = if (LibraryNames.isValidSplitMode(mode)) mode else LibraryNames.SPLIT_ALL
        SharedPreferences.getSharedPreferences().edit { putInt(ARTIST_SPLIT_MODE, valid) }
    }
}

