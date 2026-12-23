# Updated vs not updated: corrected matrix (15th pass)

This rechecks the "Complete Recheck: UPDATED vs NOT UPDATED Matrix (Poweramp → MadMax)" against the
code on `feature/phase1-output-engine`. Each ❌/⚠️ row was checked in the source before anything was
written.

Legend: ✅ done before this pass · 🟡 written in this pass, built and unit-tested, not yet played on a phone · ⏳ still open.

**Update (16th pass):** many ⏳ rows below were worked through in the 16th pass: playlist duplicates, shuffle randomness, tag encoding, smooth EQ near max volume, Shibata / E-weighted dither, per-output settings, USB DAC options, UI scale, notification buttons, lyrics server and streams. See `docs/MATRIX_16TH_PASS.md` for what changed and what is still open.

**Honest status:** Built and unit-tested on 2026-12-23 with Gradle 9.8.1, JDK 21, SDK 37 and NDK 28.2: all modules compile, the foss and play debug APKs build (with the native libraries), and 159 JUnit tests pass (core 62, engine 68, music 22, repository 7). Nothing has been installed or played on a phone yet. Check it with
`docs/DEVICE_TESTING_CHECKLIST.md` section 19.

## 1. Rows the matrix lists as missing that were already done

| Row in the matrix | Where it already is |
| --- | --- |
| Tempo / speed 0.5–3.0× | `core/playback/SpeedScale.kt`, player speed popup |
| CUE sheets | `core/cue/*`, library scan (6th pass) |
| Bass / treble frequency | `EqualizerPreferences.BASS_FREQ_HZ` / `TREBLE_FREQ_HZ`, `nativeDspSetToneFrequencies` |
| Settings export / import | `SettingsAboutPanel.kt` (`core/backup/SettingsBackupCodec.kt`) |
| Per-track resume | `core/playback/TrackResumePolicy.kt` (7th pass) |
| Count as played | `count_as_played_percent`, `PlayCountPolicy.kt` |
| Scan .ts / .webm | `scan_video_container_files` |
| On queue end, Play Next order, playlist insert position | `QueuePolicy.kt`, `PlaylistAddPlan.kt` (8th pass) |
| Headset single/double/triple/hold mapping | `HeadsetButtonPolicy.kt`, `HeadsetButtonHandler.kt` (10th pass) |
| Track counter, ⏮ restarts after 3 s | already in the player |
| Join albums | albums are always grouped by name |

## 2. Settings that existed in code but had no screen (fixed)

These preferences had getters and setters but **no caller**, so nobody could change them. They now
have rows in Settings > Audio (`SettingsFadeFocusRows.kt`, strings in `strings_fade_focus.xml`).

| Setting | Key | Row |
| --- | --- | --- |
| Fade in on play / out on pause / on seek | `fade_in_duration_ms`, `fade_out_duration_ms`, `seek_fade_duration_ms` | 🟡 choice 0–2000 ms |
| Fade curve | `fade_curve` | 🟡 Linear / Equal power / S-curve |
| Crossfade curve | `crossfade_curve` (was also **unused by the engine**: now used by `SharedAudioMixer.crossfadeCurve`) | 🟡 |
| Ignore audio focus, pause on duck, duck level, resume after call, resume after short interruption | `PlaybackPreferences` | 🟡 |
| DVC on, DVC on Bluetooth, DVC max boost | `PlaybackPreferences` | 🟡 |

**The engines behind these were not connected either.** `PlaybackVolumeManager` (DVC, fades, ducking)
was never attached and its `VolumeFadeProcessor` was not in the audio chain; `AudioFocusController`
was never created. Both are now wired, so these settings act on the sound:

- `VolumeFadeProcessor` is in `AudioProcessorManager.getPostMixProcessors()` just before the DSP, and is
  run by hand in the AAudio, Oboe and USB output paths (skipped for DoP blocks on USB).
- `MadMaxPlayerService` attaches/detaches `PlaybackVolumeManager` and passes it preference and
  output-device changes.
- The session player (`CrossfadePlayerManager.SessionPlayer`) fades in on play, fades out before
  pausing, dips on seek, and reports DVC as the device volume (volume keys and the system panel
  drive the app's own gain when DVC is on).
- `CrossfadePlayerManager` switches both player slots to manual focus through `AudioFocusController`
  whenever a focus setting needs it (pause on duck, duck level, resume rules, ignore focus).

## 3. Audio settings and Audio Info (Batch 1)

| Item | State | Where |
| --- | --- | --- |
| Crossfade curve used by the mixer | 🟡 | `SharedAudioMixer.crossfadeCurve()`; S-curve added to `FadeCurve` |
| Separate crossfade length for manual skips | 🟡 | `AudioPreferences.CROSSFADE_MANUAL_DURATION`, `CrossfadePlayerManager.manualCrossfadeMs()` |
| Decode buffer (Auto, 5–60 s) | 🟡 tested | `core/playback/BufferPolicy.kt` (+ test), both `LoadControl`s in `MadMaxPlayerService` |
| Silence between tracks (0–5 s, gapless when off; off while crossfading) | 🟡 | `VirtualAudioSink` gap chunk at each track change |
| Bass / treble **Q** (0.5–2.0, 0.71 = old shelf exactly) | 🟡 | `dsp-engine.cpp` shelves take Q; JNI `nativeDspSetToneQ`; `EqualizerPreferences.BASS_Q_X100`/`TREBLE_Q_X100` |
| EQ labels on/off | 🟡 | `MadMaxEqualizer.showLabels`, `eq_show_labels` |
| Auto-save preset | 🟡 | `EqualizerViewModel.autoSaveCurrentPreset()` writes edits into the last applied **user** preset (800 ms after edits stop) |
| Reset built-in presets | 🟡 | `EqualizerPresetDao.deleteBuiltInPresets()` + re-insert; your own presets are kept |
| Resume on app start | 🟡 | `BaseActivity.restoreLastSongStateFromDatabase` passes `autoPlay` |
| Pause on screen off | 🟡 | `engine/services/SystemEventReceiver.kt` |
| Wait for storage (retry after SD/USB mount) | 🟡 | `SystemEventReceiver` + `onPlayerError` marks file-not-found while playing |
| Pause at volume 0, resume when raised | 🟡 | `SystemEventReceiver` (system volume broadcast) |
| System equalizer (MusicFX) button | 🟡 | Settings row opens `ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL` |
| Headset: Bluetooth connect grace period | 🟡 tested | `core/playback/MediaButtonLog.inBluetoothGrace` (+ test), `onMediaButtonEvent` |
| Headset: ignore held Next/Previous repeats | 🟡 | `onMediaButtonEvent` |
| Headset: vibrate on double/triple/hold action | 🟡 | `HeadsetButtonHandler.vibrateIfWanted` |
| Headset: recent button presses (command history) | 🟡 tested | `MediaButtonLog` (+ test), Settings row shows the list |
| Audio Info: USB format the DAC really opened | 🟡 | `MadMaxPlayerService.describeUsbNegotiatedFormat()` from `UsbDacDriver.activeFormat()` |
| Audio Info: separate DSP score, output score, latency | 🟡 tested | `FidelityScore.Result.dspScore/outputScore/latency` (+ test) |
| Track analysis: padded bit depth ("16-bit padded to 24-bit") | 🟡 tested | `analysis/BitDepthMeter.kt` (+ test), "Bits In Use" row |

Custom volume steps: 🟡 `dvc_key_step` (1–10 of 100 per key press, with DVC on).

Spectrogram: 🟡 tested `analysis/SpectrogramBuilder.kt` (+ test), `decorations/views/SpectrogramView.kt`, shown under the spectrum in track analysis.

Still open in this area (⏳): "smooth EQ near max volume",
the remaining DVC extras (per-output DVC), a per-output settings screen.

## 4. Library, queue, playlist, shuffle (Batch 2)

| Item | State | Where |
| --- | --- | --- |
| Hide unknown artists / albums | 🟡 tested | `core/library/LibraryNames.kt` (+ test), `AudioRepository`, `hide_unknown_entries` |
| Track numbers in album lists | ✅ was there; 🟡 disc number added for multi-disc albums | `Song.kt`, `PageAdapter` |
| File name as title when the tag is empty | ✅ was there | `AudioUtils.getProperTitle()` |
| Tap the playing song to restart it | 🟡 (off by default) | `MediaFragment.setMediaItems`, `restart_on_tap_current` |
| Album artist grouping | ✅ was there | `album_artist_over_artist`, Album Artists list |
| Search plays only the tapped song | 🟡 (off by default) | `Search.kt`, `search_play_only_tapped` |
| Queue: replace upcoming songs when adding a list | 🟡 | `MediaPlaybackManager.addAllToQueue`, `queue_clear_on_add_list` |
| Queue: added songs keep their order with shuffle on | 🟡 tested | `QueuePolicy.randomUpcomingIndex` (+ test), `queue_add_ignores_shuffle`; also fixes adding a list to an empty queue keeping only its first song |
| Playlists: remove entries of deleted songs | 🟡 (on by default) | `MediaFragment`, `MainActivity`, `remove_deleted_from_playlists` |
| Playlists: allow duplicates | ⏳ needs a database migration (the entry key is playlist + song) | — |
| Shuffle by albums | 🟡 tested | `core/playback/AlbumShuffle.kt` (+ test), `shuffle_mode` |
| Rescan when an SD card or USB drive is mounted / removed | 🟡 (off by default) | `SystemEventReceiver`, `rescan_on_storage_change` |
| M3U8 export in UTF-8 | ✅ was there | `M3uWriter`, `PlaylistPage` |
| Artist split symbols | 🟡 tested | `artist_split_mode` (6 choices; the default is the old pattern exactly), `AudioRepository` |

Known old bug left alone: queue edits do not update the saved un-shuffled queue, so songs added while
shuffle is on can drop out when shuffle is turned off.

## 5. General / UI rows still open

Done in this pass: scrobbling (🟡 `ScrobbleBroadcaster.kt`: Simple Last.fm Scrobbler API and `com.android.music` broadcasts, `scrobble_broadcast`), pause on screen off (🟡).

Not started (each is a separate piece of UI work): UI scale, launcher icon choice, hide
status bar, custom player buttons, star ratings and the line-2 actions, custom lyrics source URL (LRCLIB
is fixed today), LRC on/off and SYLT lyrics, notification button slots / colour / keep / remove, lock
screen player, album art Wi-Fi-only / HD / sliders, visualizer options, stream settings,
update checker.

## 6. The "Deep Upgrade Plan" mapped to the code

| Plan item | State |
| --- | --- |
| 0.1–0.3 Install JDK 21 / SDK / NDK, Gradle build and tests, phone checklist | 🟡 toolchain installed and the build and tests run (see the status line at the top). The phone checklist still needs a device |
| 0.4 Commit the rename | 🟡 committed locally (`21aa9c6`), not pushed |
| 0.5 Orphan `nativeComputeMagnitudes` JNI | ✅ already gone (no match anywhere) |
| 1.1 FFmpeg demuxer | 🟡 earlier pass (`ffmpeg_demux.cpp`, `FfmpegExtractor.kt`) |
| 1.2 CUE virtual tracks | 🟡 6th pass |
| 1.3 DoP / remaster, explicit toggle, negotiated format in Audio Info | 🟡 13th/14th pass + this pass. Native raw DSD and a DAC quirks table: ⏳ |
| 2.1 Dither modes | 🟡 None, rectangular, TPDF, high-pass TPDF, Lipshitz, F-weighted (12th pass). Improved-E-weighted and Shibata: ⏳ need verified coefficient tables per sample rate |
| 2.2 SoXR / swresample selector | ⏳ needs the libraries cross-compiled for Android |
| 2.3 Tone freq + Q, AutoEq suggestion, preset autosave, reset presets | 🟡 this pass (suggestion: `core/eq/HeadphoneProfileMatcher.kt` + test puts the profile matching the connected headphones first). Border gain: ⏳. Reverb presets: there are none in the app to reset |
| 2.4 Per-output settings screen / OutputDriver | ⏳ |
| 2.5 Track gap, manual crossfade, resume on start/mount, tempo 0.5–3×, tweaks (pause at 0, MusicFX, volume steps) | 🟡 this pass (tempo was already there). DVC compensation and libopenmpt / 64-bit: ⏳ |
| 3.1–3.2 Per-track resume, count as played | 🟡 earlier passes |
| 3.3–3.6 Rescan on storage change, queue/playlist, tags/lists, shuffle | 🟡 this pass (section 4). Duplicates in playlists, tag encoding, random factor: ⏳ |
| 4.1 Spectrogram, padded bits, DSP score / latency | 🟡 this pass |
| 4.2 Settings export/import | 🟡 earlier pass |
| 4.3 Scrobbling | 🟡 this pass |
| 4.4 Notification / UI / art / streams / lyrics URL | ⏳ (pause on screen off 🟡) |
| 4.5 Headset mapping, BT grace, repeat ignore, command history | 🟡 10th pass + this pass |
| 5 Split big files | 🟡 two biggest split earlier; the rest wait for a working build |
| Out of scope list | agreed, not planned |
