# Poweramp library & folder settings vs MadMax: gap analysis and upgrade plan

**Reference:** Poweramp `build-1039-uni`, decompiled in `D:\22\code\zmax\apk`. The settings come from 7 files in
`apk/resources/res/xml/`: `library.xml`, `library_lists.xml`, `library_search.xml`, `library_queue.xml`,
`library_playlists.xml`, `library_shuffle.xml`, `library_scanner.xml` (about 85 settings). Titles are from
`res/values/strings.xml`. Poweramp is a **feature checklist only**: no code, strings or assets copied.

Audio settings are covered separately in [POWERAMP_FEATURE_GAP_ANALYSIS.md](POWERAMP_FEATURE_GAP_ANALYSIS.md).

**Status:** ✅ Have (already in MadMax) · 🟢 New and unit-tested · ⚠️ Partial · ❌ Missing · ➖ Not applicable · ? Not checked.

**Paths:** `repo/…` = `repository/src/main/java/com/madmax/player/repository/…`,
`prefs/…` = `preferences/src/main/java/com/madmax/player/preferences/…`,
`core/…` = `core/src/main/java/com/madmax/player/core/…`,
`engine/…` = `engine/src/main/java/com/madmax/player/engine/…`,
`settings` = `music/.../extensions/fragments/BasePreferenceFragment.kt` (`createLibraryPanel`).

---

## How MadMax's library works today (for orientation)

| Part | File | What it does |
|---|---|---|
| Folder access | `repo/loader/AudioDatabaseLoader.kt` (`getGrantedTreeUriStrings`) | User picks music folders through Android's folder picker (SAF tree URIs). Only those folders are scanned. |
| File walk | `repo/scanners/AudioScanner.kt` | Walks the folders, keeps files whose extension is in `AUDIO_EXTENSIONS` (mp3, m4a, flac, ogg, opus, wav, aiff, ape, wma, …); skips hidden files/folders when asked; also collects M3U/M3U8/PLS/WPL playlists. |
| Tags | `repo/metadata/TagLibLoader.kt` + `repository/src/main/jni/taglib_jni.cpp` | Reads tags with TagLib (native), incl. ReplayGain and R128. |
| Database | `repo/loader/AudioDatabaseLoader.kt` (`processAudioFiles`, `reconcileDatabase`, `wipeAndScan`) | Room database; removes entries that disappeared; full wipe-and-rescan available. |
| Scan service | `repo/services/AudioDatabaseService.kt` (`startScan`, `refreshScan`, `wipeScan`) | Foreground service that runs the scans. |
| Filters | `repo/repositories/AudioRepository.kt` (lines ~89–96) | Hides tracks shorter than / smaller than the minimum length / size settings. |
| Artist splitting | `repo/repositories/AudioRepository.kt` (`splitArtistsSafely`, `ARTIST_SEPARATOR_REGEX`) | Splits "A; B", "A & B", "A feat. B", "A x B", … into separate artists; a whitelist keeps names like "Simon & Garfunkel" whole. |
| Sorting | `repo/sort/*Sort.kt` | One sorter per list (artists, albums, songs, folders, …), by name / count / date etc. |
| Playlists | `core/m3u/{M3uParser,M3uWriter,PlsParser,WplParser}.kt`, `repo/loader/PlaylistDatabaseLoader.kt` | Imports playlist files found in music folders; can write M3U. |
| Play stats | `repo/repositories/SongStatRepository.kt`, called from `engine/services/MadMaxPlayerService.kt` | Play count, skips, replays, recently / most played. |
| Queue | `engine/managers/MediaPlaybackManager.kt` (`addToQueue`, `playNext`, `setShuffleEnabled`) | Queue and shuffle. |

---

## 1. Library (`library.xml`)

| Poweramp | Key | MadMax | Status | Files |
|---|---|---|---|---|
| Rescan | `rescan_folders` | Scan Library | ✅ | `settings` (`scanLibrary`), `AudioDatabaseService.startScan` |
| Full Rescan | `erase_and_rescan` | Refresh Library (wipe and rescan) | ✅ | `AudioDatabaseLoader.wipeAndScan` |
| Music Folders | `music_folders_button` | Manage Music Folders | ✅ | `settings` (`folders`) |
| File Access Legacy Mode | `file_access_legacy` | — (MadMax uses SAF only) | ➖ | |
| Ignore Short Tracks | `scan_min_track_duration` | Minimum Audio Length (+ Minimum Audio Size, which Poweramp lacks) | ✅ | `prefs/LibraryPreferences.kt`, `AudioRepository.kt` |
| Ignore Video Tracks | `skip_video` | Extension list decides; `ts` and `webm` are accepted, so audio from video files can appear | ⚠️ | `AudioScanner.kt` (`AUDIO_EXTENSIONS`) |
| Auto-Find Music Folders | `auto_find_button` | — | ❌ | |
| Store/Restore Per Track Progress | `restore_pos` | Manual bookmarks only | ⚠️ | `repo/models/AudioBookmark.kt` |
| −10/+10 s buttons for long tracks | `long_skip_rewind` | — | ❌ | |
| Track duration for the two above | `restore_pos_min_dur` | — | ❌ | |
| Count As Played (%) | `played_dur` | A play is counted as soon as the track starts | ⚠️ | `MadMaxPlayerService.kt` (`recordPlay` in `onMediaItemTransition`) |
| Reset stats | `reset_stats` | Clear Playback Stats | ✅ | `settings` (`clearPlaybackStats`), `SongStatRepository.wipeStats` |
| Restore Defaults | `restore_defaults` | — | ❌ | |

## 2. Lists (`library_lists.xml`)

| Poweramp | Key | MadMax | Status | Files |
|---|---|---|---|---|
| Library List Options (visible categories) | `library_list_opts` | Not checked in this pass | ? | |
| Static Navbar / Seekbar in Navbar | `static_navbar`, `navbar_seekbar` | MadMax has its own mini player | ➖ | |
| Headers With Meta | `headers_meta` | Not checked in this pass | ? | |
| A-Z Scroll (+ sensitivity, localized) | `az_scroll`, `az_increased_sensitivity`, `localized_az` | Fast-scroll behaviour setting | ⚠️ | `prefs/BehaviourPreferences.kt` (`fast_scroll_behavior`) |
| Header / Bottom Buttons | `list_header_buttons`, `list_bottom_toolbar` | Fixed buttons | ❌ | |
| Show Track Number / Show Disc | `track_num_type`, `track_disc_meta` | — | ❌ | |
| Filename As Title | `title_filename` | File name only when the title tag is empty | ⚠️ | `repo/metadata/TagLibLoader.kt` |
| Click Restarts Track | `list_action_resets` | — | ❌ | |
| List Item Action | `list_item_action` | Tap plays | ⚠️ | |
| Delete Action | `enable_deletion` | Delete with confirmation (`delete_audio_summary`), always available | ✅ | `music/.../activities/MainActivity.kt` (`DocumentsContract.deleteDocument`) |
| Join Albums | `join_albums` | — | ❌ | |
| Album Artist Label (tracks / albums / album-artist tracks) | `use_albumartist*` (3) | Show Album Artists (one switch) | ⚠️ | `prefs/LibraryPreferences.kt` (`album_artist_over_artist`) |
| Hide Unknown Album / Artist | `hide_unknown_album`, `hide_unknown_artist` | — | ❌ | |
| Show Unsplit Combined Categories | `show_unsplit_cats` | — | ❌ | |
| Hierarchy options | `hier_no_advance`, `root_hier_immediate`, `hier_files_zoom` | Folder hierarchy view exists, no options | ⚠️ | `prefs/FolderHierarchyPreferences.kt` |
| Don't Ignore Articles For Sort | `no_sort_field` | **New: Ignore "The", "A", "An" When Sorting** (off by default) | 🟢 | `repo/sort/SortKey.kt` + `SortKeyTest.kt` (6 tests), `ArtistSort.kt`, `AlbumSort.kt`, `AlbumArtistSort.kt`, `ComposerSort.kt`, `prefs/LibraryPreferences.kt`, `settings` |
| Show CUE Disc Image Files | `show_cue_source` | See CUE in §7 | ❌ | |
| Stream Name In Title | `stream_name_in_title` | Radio streams exist | ⚠️ | `repo/radio/RadioStationStore.kt` |

## 3. Search (`library_search.xml`)

| Poweramp | Key | MadMax | Status | Files |
|---|---|---|---|---|
| Search Categories | `list_opts` | Search filters for songs, albums, artists, genres, composers, years | ✅ | `prefs/SearchPreferences.kt` |
| Play Tracks Only | `search_play_tracks` | — | ❌ | |
| Search Track Titles Only | `search_track_titles_only` | Filters cover this | ✅ | `prefs/SearchPreferences.kt` |

## 4. Queue (`library_queue.xml`)

| Poweramp | Key | MadMax | Status | Files |
|---|---|---|---|---|
| Start Playing Queue | `queue_start` | — | ❌ | |
| On Queue End | `queue_end` | Repeat modes only | ⚠️ | `MediaPlaybackManager.kt` |
| Queue Insert Position / Play Next Insert Position | `queue_insert_pos`, `play_next_insert_pos` | Fixed: Add to queue = end, Play next = after current | ⚠️ | `MediaPlaybackManager.addToQueue`, `playNext` |
| Play Next: Start Queue | `q_next_forces_after_song` | — | ❌ | |
| Always / Never Clear On Add | `queue_clear_on_add`, `queue_never_clear_on_add` | Confirm Queue Replacement | ⚠️ | `prefs/LibraryPreferences.kt` (`confirm_queue_replacement`) |
| Ignore Shuffle (queue) | `queue_no_shuffle` | — | ❌ | |

## 5. Playlists (`library_playlists.xml`)

| Poweramp | Key | MadMax | Status | Files |
|---|---|---|---|---|
| Import playlists | `playlists_import` | M3U / M3U8 / PLS / WPL in music folders are imported on scan | ✅ | `repo/loader/PlaylistDatabaseLoader.kt` (`processM3uFiles`), `core/m3u/*Parser.kt` |
| Export playlists | `playlists_export` | Export from the playlist page | ✅ | `music/.../ui/pages/PlaylistPage.kt`, `core/m3u/M3uWriter.kt` |
| Import Ratings | `pl_import_ratings` | — | ❌ | |
| Playlist Insert Position | `playlist_insert_pos` | — | ❌ | |
| Remove entries on track deletion | `pl_del_entry_w_track` | — | ❌ | |
| Resolve Playlist Entries | `pl_auto_resolve` | Entries resolved at import | ✅ | `PlaylistDatabaseLoader.resolveEntry` |
| Don't Add Duplicates | `pl_no_dups` | — | ❌ | |

## 6. Shuffle (`library_shuffle.xml`)

| Poweramp | Key | MadMax | Status | Files |
|---|---|---|---|---|
| Shuffle Randomization | `shuffle_random_factor` | — | ❌ | |
| No Reshuffle | `no_reshuffle` | No Reshuffle | ✅ | `prefs/ShufflePreferences.kt` |
| No Reshuffle For Large Lists | `no_reshuffle_for_large_lists` | — | ❌ | |
| Category Items Shuffle | `category_shuffle` | — | ❌ | |
| Shuffle All Songs In Folder Hierarchy | `hier_flat_shf` | — | ❌ | |

## 7. Scanner (`library_scanner.xml`)

| Poweramp | Key | MadMax | Status | Files |
|---|---|---|---|---|
| Auto-scan | `auto_scan` | Scan On Resume (when the app comes back to the front) | ⚠️ | `prefs/LibraryPreferences.kt` (`scanner_on_resume`) |
| Rescan Immediately | `scan_no_wait` | — | ❌ | |
| Initial Scan | `initial_scan` | First scan after picking folders | ✅ | |
| Scan Providers | `scan_providers` | — | ➖ | |
| Scan on USB disconnect / SD card mount | `scan_post_usb_mount` | — | ❌ | |
| Scan after system media scanner / MTP | `scan_post_system` | — | ❌ | |
| Symbols to Split Multiple Artists | `artists_split_chars` | Fixed set (`;` `,` `+` `/` `\` `|` `&` and/with/vs/x/feat.) | ⚠️ not editable | `AudioRepository.kt` (`ARTIST_SEPARATOR_REGEX`) |
| Unsplit Artists | `artists_split_ignore` | Artist Whitelist | ✅ | `prefs/LibraryPreferences.kt` (`artist_whitelist`) |
| Split Composers / Genres | `composers_split_chars`, `genres_split_chars` | — | ❌ | |
| Tag Encoding | `tag_encoding` | TagLib default (Latin-1 for non-Unicode tags) | ❌ | `taglib_jni.cpp` |
| Always UTF-8 for .m3u | `m3u_utf8` | Playlist files always read as UTF-8 | ✅ | `PlaylistDatabaseLoader.kt` (line ~140) |
| **Parse CUE Files** | `process_cues` | **A CUE parser exists but nothing uses it** | ❌ | `core/cue/{CueParser,CueSheet,CueTrack,CueFile}.kt` |

---

## Upgrade plan (in order of value)

Each step: what, where, and how to check it. None of these are done yet except L0.

| # | Feature (Poweramp key) | Work | Files | Risk |
|---|---|---|---|---|
| **L0** ✅ | Ignore articles in sort (`no_sort_field`) | Done this pass | see §2 | Low |
| **L1** | **CUE sheets** (`process_cues`, `show_cue_source`) | Scanner: collect `.cue` next to audio; parse with the existing `CueParser`; store one row per CUE track with start/end time and the image file URI (Room migration: two columns `cueStartMs`, `cueEndMs`); playback: build the media item with Media3 `ClippingConfiguration`; hide the big image file unless the option is on. | `AudioScanner.kt`, `AudioDatabaseLoader.kt`, `repo/models/Audio.kt` + Room schema, `engine/managers/MediaPlaybackManager.kt` (media item builder), `core/cue/*` | Medium (database migration) |
| **L2** | **Per-track progress** (`restore_pos`, `restore_pos_min_dur`) | Save the position of tracks longer than N minutes on pause / track change / service stop, keyed by track hash (bounded store, e.g. last 500); seek there when the track starts; clear it near the end. Pure position-store logic with JVM tests. | new `engine/managers/TrackPositionStore.kt`, `MadMaxPlayerService.kt` (`onMediaItemTransition`, `onPlayWhenReadyChanged`), `prefs/PlaybackPreferences.kt` | Low–medium |
| **L3** | **Count As Played %** (`played_dur`) | Record the play when the position passes X % (or 4 min), not at track start. The service already has a skip threshold (30 %); reuse that position check. | `MadMaxPlayerService.kt`, `SongStatRepository.kt`, `prefs/LibraryPreferences.kt` | Low |
| **L4** | **Auto-scan on storage change** (`auto_scan`, `scan_post_usb_mount`, `scan_post_system`) | `ContentObserver` on `MediaStore.Audio` + `ACTION_MEDIA_MOUNTED`, debounced (e.g. 10 s), starts `refreshScan` only while the app is in the foreground (Android 12+ forbids starting a foreground service from the background). | `AudioDatabaseService.kt`, new `repo/scanners/LibraryChangeWatcher.kt` | Medium (background limits) |
| **L5** | Queue insert positions (`queue_insert_pos`, `play_next_insert_pos`, `queue_no_shuffle`) | Options: end / after current / after the last queued item. | `MediaPlaybackManager.kt`, `prefs/` | Low |
| **L6** | Playlist options (`pl_no_dups`, `pl_del_entry_w_track`) | Skip duplicates on add; remove entries when a track is deleted. | `repo/repositories/PlaylistRepository.kt`, `PlaylistDao.kt` | Low |
| **L7** | Editable split symbols (`artists_split_chars`, composers, genres) | Turn `ARTIST_SEPARATOR_REGEX` into a setting; add the same for composers and genres. | `AudioRepository.kt`, `prefs/LibraryPreferences.kt` | Low |
| **L8** | Hide Unknown Album/Artist, Track number / disc display, Filename As Title | Display options in list adapters. | `music/.../adapters/` | Low |
| **L9** | Ignore video tracks (`skip_video`) | Drop `ts`/`webm` unless the file has no video stream (TagLib or `MediaExtractor` check). | `AudioScanner.kt` | Low |
| **L10** | Tag encoding (`tag_encoding`) | Pass a charset to the JNI tag reader for non-Unicode ID3v1/ID3v2.3 text. | `taglib_jni.cpp`, `TagLibLoader.kt` | Medium (native) |
| **L11** | −10/+10 s buttons for long tracks, shuffle randomization, category shuffle, Restore Defaults per screen | UI and queue work. | player UI, `MediaPlaybackManager.kt` | Low |

**Not planned:** File Access Legacy Mode (needs broad storage permission, which MadMax avoids on purpose),
Scan Providers (Poweramp plugin system), static navbar and other Poweramp-specific UI.

## How to test L0 (done)

1. Settings → Library → Metadata → turn on **Ignore "The", "A", "An" When Sorting**.
2. Artists list sorted by name: "The Beatles" appears under B, "A Tribe Called Quest" under T; "Theory of a
   Deadman" stays under T, "ABBA" under A.
3. Same for albums (by name and by artist), album artists, composers.
4. Turn it off: the old order comes back.
5. Known limit: the fast-scroll letter bubble may still show the first letter of the full name ("T" for The
   Beatles) because it reads the name, not the sort key.
