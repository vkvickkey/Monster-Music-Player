# 16th pass: the "Live 15th-Pass Audit" worked through

This pass takes the "Poweramp (build-1039-uni) vs MadMax — Live 15th-Pass Audit" (error table,
open ⏳ rows, top-20 bulk files) and works through it against the code on
`feature/phase1-output-engine`. Poweramp was used only as a checklist of settings. No Poweramp code,
text or artwork was copied.

Legend: 🟡 written in this pass, built and unit-tested, not yet played on a phone · ⏳ still open ·
✖ not possible as asked.

**Honest status:** everything below compiles into the foss and play debug APKs and the unit tests
pass (2026-12-23: 200 JUnit tests: core 103, engine 68, music 22, repository 7; 222 runs counting both flavours; 0 failures). None of it has been installed or played on a phone. A row only becomes ✅
after the checks in `docs/DEVICE_TESTING_CHECKLIST.md` pass on a real device.

## 1. Bugs from the audit's error table

| Bug | Fix | Where |
| --- | --- | --- |
| Queue edits while shuffle is on were lost when shuffle was turned off (songs added, removed, moved or played next dropped out of the saved un-shuffled order) | 🟡 tested. Every queue edit now updates the saved original order as well: removals per occurrence, additions after the song they were added next to | `core/playback/QueueSync.kt` (+ 8 tests), `MediaPlaybackManager.syncOriginalQueue` |
| Leftover "Inure" (upstream author's other app) promotion and IDs | 🟡 removed: the purchase-screen bundle row, its strings, Glide transformation IDs and comments. `grep -i inure` finds nothing | `Purchase.kt` (foss), `BlurShadow.kt`, `Greyscale.java`, `Padding.kt` |
| Click when a DSD (DoP) stream runs dry or is flushed: the USB driver padded with PCM zeros, which a DAC in DoP mode hears as a burst | 🟡 the driver tracks the DoP markers and pads with DoP idle (silence) data instead | `usb_iso_stream.cpp` `trackDopMarkers` / `fillDopSilence` |

The other audit items (build, FFmpeg, commit, stale schema) were fixed before this pass.

## 2. Library, queue, playlist, shuffle

| Item | State | Where |
| --- | --- | --- |
| Playlists: allow duplicates | 🟡 tested (off by default). Database version 26 gives each playlist entry its own key; the migration keeps the order | `PlaylistSongCrossRef.entryId`, `AudioDatabase.MIGRATION_25_26`, `PlaylistAddPlan` (+ 2 tests), `playlist_allow_duplicates` |
| Shuffle randomness (0% spread-out … 100% fully random) | 🟡 tested | `core/playback/ShuffleRandomness.kt` (+ 5 tests), `shuffle_randomness` |
| Tag text encoding (fix mojibake from old Cyrillic / Japanese / Chinese / Greek tags) | 🟡 tested: Auto plus 15 character sets | `core/library/TagEncoding.kt` (+ 7 tests), `TagLibLoader`, `tag_encoding` |
| Add music folder: find folders with music | 🟡 tested. The "+" button lists folders that hold songs (from Android's media index) and opens the folder picker there | `core/library/MusicFolderFinder.kt` (+ 2 tests), `MusicFolders.kt` |

Known limit: removing a song from a playlist removes every copy of it.

## 3. Audio

| Item | State | Where |
| --- | --- | --- |
| Smooth EQ at high volume | 🟡 tested (off by default, needs MadMax volume control). Near the top of the volume range the volume gives back exactly the headroom the EQ boost needs, with a 6 dB soft knee; lower volumes are unchanged | `core/dsp/EqHeadroom.kt` (+ 4 tests), `PlaybackVolumeManager.applyVolumeGain`, `dvc_smooth_eq` |
| Dither: improved E-weighted, Shibata, low Shibata, high Shibata | 🟡 tested, in the Kotlin reference and the native engine. Coefficients are SoX's published tables (LGPL 2.1, credited in `NOTICE`), each for its own rate (44.1 / 48 kHz; high Shibata 44.1 kHz only); at other rates the type works as triangular | `core/dsp/Dither.kt` (+ 2 tests), `dsp-engine.cpp` |
| Per-output settings | 🟡 each output (speaker, wired, Bluetooth, USB DAC) now also keeps its own output format (Hi-Res float), dither and dither type, limiter, and MadMax volume (on/off, level, max boost, smooth EQ). New row lists the outputs with saved settings and can forget one or all | `OutputProfilePreferences`, `SettingsAudioEnginePanel` |
| USB DAC: volume mode | 🟡 tested. DAC volume control (default), software (DAC at 0 dB, MadMax scales the samples) or fixed. Before this pass the software fallback was computed but never applied, and phone volume changes did not reach the DAC after it was opened; both fixed | `core/output/UsbQuirks.kt` (+ 4 tests), `UsbDacDriver` (volume observer), `MadMaxAudioSink.UsbNativeSink` |
| USB DAC: warm-up | 🟡 tested. 0–1000 ms of silence ahead of the audio when the stream starts | `UsbDacDriver.pushWarmupSilence` |
| USB DAC: USB 1.1 compatibility | 🟡 tested. Caps output at 96 kHz / 24-bit. The rate is capped where it is chosen (`OutputPolicy.resolveRate`), so the audio is resampled to match; DSD remastering is skipped then | `OutputPolicy`, `UsbDacDriver.negotiateFormat` |
| USB DAC: reset DAC volume on exit | 🟡 (on by default) | `UsbDacDriver.resetDacVolumeIfWanted` |
| SoXR / libswresample resampler | ⏳ needs libsoxr cross-compiled and a new native resampler path. The built-in sinc resampler (16–128 taps) stays | — |
| Tracker formats (MOD/XM/IT/S3M) via libopenmpt | ⏳ needs libopenmpt cross-compiled for Android and a new decoder | — |
| OutputDriver refactor, 64-bit sample path | ⏳ large engine refactors, best done after phone testing of the current engine | — |

## 4. General / UI

| Item | State | Where |
| --- | --- | --- |
| UI scale (80–120%) | 🟡 tested | `core/ui/UiScale.kt` (+ 2 tests), `BaseActivity.attachBaseContext`, Settings > Configuration |
| Notification / lock-screen buttons | 🟡 tested. Two extra slots, each none, repeat, favorite, shuffle, back 10 s or forward 10 s | `core/playback/NotificationButtons.kt` (+ 2 tests), `MadMaxPlayerService.refreshNotificationButtons` |
| Lyrics server (LRCLIB-compatible mirror or own copy) | 🟡 tested | `core/net/NetSettings.kt` (+ 3 tests), `LrcRepository.lyricsServer` |
| Lyrics download on Wi-Fi only | 🟡 | `LrcRepository.isAutoDownloadAllowedNow`, `LyricsManager` |
| Stream User-Agent, http↔https redirects for radio streams | 🟡 tested | `CrossfadePlayerManager.streamDataSourceFactory` |
| Hide status bar | ✅ was there (Immersive mode) | `UserInterfacePreferences.IMMERSIVE_MODE` |
| Stream / decode buffer | ✅ was there (Decode buffer) | `AudioPreferences.DECODE_BUFFER_SECONDS` |
| Visualizer type, direction, latency, colours | ✅ was there | `VisualizerPreferences` |
| Launcher icon choice | ⏳ needs icon artwork for each choice | — |
| Custom player buttons, star ratings, line-2 actions | ⏳ player layout work | — |
| SYLT (ID3 synchronized lyrics) | ⏳ needs a SYLT reader in the tag loader | — |
| Lock-screen player | ✖ as a separate screen: Android shows the media controls on the lock screen itself, and they now carry the chosen buttons | — |
| Notification colour | ✖ Android 13+ draws media notifications itself and ignores app colours | — |
| Album art Wi-Fi only / HD | ⏳ MadMax has no online album-art download yet; nothing to limit | — |
| Update checker | ⏳ needs a release channel (GitHub releases) to check against | — |

## 5. Not possible as asked

- Bluetooth codec control (LDAC / aptX selection): Android only lets system apps change the codec.
- Chromecast: needs Google's proprietary Cast SDK, which the foss build cannot ship.
