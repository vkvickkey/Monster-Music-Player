# Poweramp vs MadMax — full settings comparison and upgrade plan

One document for everything: every Poweramp settings screen, what MadMax has for it, the files involved, what
this branch changed, and the plan for the rest. Detailed per-setting tables are in:

- Audio: [POWERAMP_FEATURE_GAP_ANALYSIS.md](POWERAMP_FEATURE_GAP_ANALYSIS.md) (15 screens, by setting key)
- Library: [POWERAMP_LIBRARY_SETTINGS_PLAN.md](POWERAMP_LIBRARY_SETTINGS_PLAN.md) (7 screens, by setting key, plan L1–L11)
- Audio engine plan and status: [AUDIO-ENGINE-UPGRADE-PLAN.md](AUDIO-ENGINE-UPGRADE-PLAN.md)
- Phone tests: [DEVICE_TESTING_CHECKLIST.md](DEVICE_TESTING_CHECKLIST.md)

**Source:** Poweramp `build-1039-uni` (`com.maxmpz.audioplayer`, version code 1039009), decompiled in
`D:\22\code\zmax\apk`. Settings were read from `apk/resources/res/xml/*.xml` and decoder/engine facts from
`apk/AUDIO-ENGINE-DEEP-DIVE.md`. Poweramp is used **only as a feature checklist**: no code, text or images were
copied, and its licence checks are not touched.

**Status marks:** ✅ MadMax already had it · 🟢 added on this branch and unit-tested · 🟡 added on this branch,
built, not yet played · ⚠️ partial · ❌ missing · 🚫 not possible or not wanted · ? not checked.

**Honest state of this branch (`feature/phase1-output-engine`):** Built and unit-tested on 2026-12-23 with Gradle 9.8.1, JDK 21, SDK 37 and NDK 28.2: all modules compile, the foss and play debug APKs build (with the native libraries), and 159 JUnit tests pass (core 62, engine 68, music 22, repository 7).
Nothing has been played on a phone yet.
Committed on the branch in 21aa9c6 (not pushed).

**Paths:** `engine/…` = `engine/src/main/java/com/madmax/player/engine/…`, `repo/…` =
`repository/src/main/java/com/madmax/player/repository/…`, `prefs/…` =
`preferences/src/main/java/com/madmax/player/preferences/…`, `jni/…` = `engine/src/main/jni/…`,
`settings` = `music/src/main/java/com/madmax/player/extensions/fragments/BasePreferenceFragment.kt`.

---

## 1. Scorecard — every Poweramp settings screen

| Poweramp screen (XML) | Settings | MadMax today | Biggest gaps |
|---|---|---|---|
| **Audio** (`audio.xml`) | 11 | ✅ every sub-screen has a counterpart except Chromecast | — |
| **Audio Outputs / per-output** (`audio_outputs2`, `audio_output_device_opts`) | ~44 | ⚠️ sample rate, allowed rates, base rate, bit-perfect, USB bit depth, per-output profiles, **Auto-Configure** | DSD output, 64-bit pipeline, per-output driver, buffer/delay settings, USB warm-up/quirks |
| **Bit Perfect** (`audio_bit_perfect`) | 4 | 🟡 Follow Track + bit-perfect; 🟡 DSD remastering (14th pass, USB driver) | 64-bit pipeline |
| **Direct Volume Control** (`audio_dvc`) | 6 | ✅ | Shizuku options (🚫) |
| **Resampler** (`audio_resampler`) | 3 | ✅ quality, cutoff, dither on/off 🟡 5 dither types incl. noise shaping (12th pass) | SoXR/SWR choice (batch A4) |
| **Equalizer** (`audio_equ`, `peq_equ_*`) | 18 | ✅ graphic + parametric (64 bands), AutoEq import; 🟡 bass/treble frequency (6th pass) | tone Q/slope, AutoEq suggestions per device |
| **ReplayGain** (`rg`) | 4 | ✅ + 🟢 R128, preamp, untagged gain | — |
| **Crossfade / Fade / Gapless** (`fade`) | 10 | ✅ | adjustable silence between tracks |
| **Audio Focus** (`audio_focus`) | 10 | ✅ | resume on app start |
| **Audio Advanced Tweaks** (`audio_tweaks`) | 10 | ❌ | volume panel/levels, tracker decoder |
| **Headset / Bluetooth** (`headset`) | 15 | ✅ + 🟡 resume on reconnect, pause on USB DAC; 🟡 button actions: press 2×/3×/hold, press window (10th pass) | beeps, separate next/prev key mapping |
| **Library** (`library`) | 14 | ✅ rescan, folders, min length/size, stats; 🟡 count-as-played %, scan .ts/.webm switch (6th pass) | 🟡 CUE sheets (7th pass), per-track resume (8th pass) |
| **Lists** (`library_lists`) | 28 | ⚠️ + 🟢 ignore articles in sort | hide Unknown, track numbers, join albums |
| **Search** (`library_search`) | 3 | ✅ | play tracks only |
| **Queue** (`library_queue`) | 8 | ⚠️ 🟡 Play Next keeps order, queue-end action (9th pass) | ignore shuffle, full insert-position choices |
| **Playlists** (`library_playlists`) | 7 | ✅ import/export M3U/PLS/WPL | 🟡 no duplicates (re-add keeps place), add at start, remove missing songs (9th pass); open: ratings import |
| **Shuffle** (`library_shuffle`) | 5 | ⚠️ No Reshuffle | category shuffle, randomization |
| **Scanner** (`library_scanner`) | 13 | ⚠️ | 🟡 CUE sheets (7th pass); open: auto-scan on change, tag encoding, composer/genre splitting |
| **Look and Feel** (`ui`, `ui_theme*`, `ui_icon`) | ~20 | ✅ MadMax themes, language, keep screen on, animations | skins (different system), UI scale |
| **Player Screen** (`ui_player`) | 14 | ? | rating type, button editing |
| **Lyrics** (`ui_lyrics`) | 9 | ✅ LRC, offset | lyrics plugin/custom URL, LRC encoding |
| **Notifications / media buttons** (`ui_notify`, `ui_mediaactions`) | ~15 | ⚠️ custom media buttons | 6 configurable actions, notification styles |
| **Lock Screen** (`lockscreen`) | 9 | ⚠️ system lock-screen controls via media session | own lock screen, blur on lock screen |
| **Album Art** (`aa`) | 16 | ✅ embedded / folder / MusicBrainz art | Wi-Fi only, HD download, reset not-found |
| **Background** (`aa_bg`) | 14 | ⚠️ blur module exists | per-list blur/intensity/saturation |
| **Visualization** (`vis`) | 23 | ✅ Milkdrop module | per-setting parity not checked |
| **Misc** (`misc`) | 20 | ⚠️ Android Auto, wake lock, radio, sleep timer | scrobbling, pause on screen off, stream buffer/user agent |
| **Settings root / About** (`singlepane`, `general`) | — | 🟡 settings export/import (6th pass) | UI scale, launcher icon |

---

## 2. Audio engine — deep comparison

### 2.1 Pipeline

| Stage | Poweramp (from the APK) | MadMax | MadMax files |
|---|---|---|---|
| Decoder host | Own native pipeline (`Pipeline2.java`, `libpowerampcore.so`), decoders as plugins | Media3 ExoPlayer 1.11.1 | `engine/services/MadMaxPlayerService.kt` (`buildPlayer`), `engine/managers/CrossfadePlayerManager.kt` |
| Internal format | float32, optional **64-bit** pipeline | float32 (`hires_output`) or 16-bit | `engine/audio/SharedAudioMixer.kt` |
| DSP | Native EQ/tone/reverb/limiter, 64-bit capable | Native C++ DSP: graphic + parametric EQ, crossfeed, limiter, loudness, effects | `engine/processors/NativeDspAudioProcessor.kt`, `jni/dsp/` |
| Resampler | Own, several types + cutoff | Own sinc resampler 16–128 taps + cutoff | `engine/audio/NativeResampler.kt`, `jni/resampler/` |
| Mixer | One output thread | `SharedAudioMixer` (crossfade sources → one output) | `engine/audio/SharedAudioMixer.kt` |
| Output drivers | AudioTrack, OpenSL, AAudio, Hi-Res vendor paths, **USB exclusive**, Chromecast | AudioTrack, AAudio, Oboe, **USB exclusive (libusb; 🟡 shown in release builds since the 12th pass, marked experimental)** | `engine/audio/MadMaxAudioSink.kt`, `jni/aaudio/`, `jni/oboe/`, `jni/usb_driver/` |
| Volume | DVC (digital) / hardware | DVC + hardware volume on USB | `engine/managers/PlaybackVolumeManager.kt`, `engine/usb/UsbDacDriver.kt` |

### 2.2 Decoding

| Format group | Poweramp | MadMax | Status / file |
|---|---|---|---|
| MP3, AAC/HE-AAC, FLAC, Opus, Vorbis, WAV, AIFF, ALAC | FFmpeg (`libffmpeg_neon.so`) + system codecs | Media3 extractors + phone codecs; **FFmpeg decoder** (`org.jellyfin.media3:media3-ffmpeg-decoder`) selectable, and used automatically as fallback when a track fails | ✅ `MadMaxPlayerService.kt` (`buildPlayer`, `retryWithFfmpegFallback`), `engine/build.gradle` |
| APE, WMA (incl. WMA Pro / Lossless), TAK | FFmpeg (own demuxer + decoder) | 🟡 **MadMax FFmpeg demuxer** (built 2026-12-23, not yet played on a phone): FFmpeg n7.1.1 reads and decodes, MadMax gets PCM. `libmadmax_ffmpeg.so` is in the foss and play debug APKs (arm64-v8a, x86_64) and its 11 JNI functions match `FfmpegDemuxer`; builds without FFmpeg do not scan these files (they could not play) | 🟡 `engine/factories/FfmpegExtractor.kt`, `engine/ffmpeg/FfmpegDemuxer.kt`, `jni/ffmpeg_demux/ffmpeg_demux.cpp`, `core/.../ffmpeg/FfmpegFormats.kt` |
| MKA (Matroska audio) | FFmpeg | Media3's Matroska extractor plays it; 🟡 **now scanned** (`mka` added) | 🟡 `repo/scanners/AudioScanner.kt` |
| WavPack (`.wv`), Musepack (`.mpc`, SV7 + SV8), TTA | Own decoders / FFmpeg | 🟡 same FFmpeg demuxer; scanned only when it is included | 🟡 same files |
| DSD files as PCM | DSF/DFF → PCM | 🟡 **13th pass:** FFmpeg decodes DSF/DFF to float PCM at DSD rate / 8, then a low-pass decimator brings it to **176.4 kHz (or 88.2 kHz, setting "DSD to PCM rate")**. DSD64 up to DSD512 play (DSD256/512 were refused before) | 🟡 `engine/dsd/DsdPcmDecimator.kt` (3 tests), `FfmpegExtractor.kt`, `jni/ffmpeg_demux/ffmpeg_demux.cpp` (`MAX_DSD_DECODED_RATE`) |
| DSD (DSF/DFF) | DSD64–DSD2048 → PCM, **DoP**, **native DSD**, DSD remastering | 🟡 **13th pass: DoP written and connected** (DSD64–DSD256 over MadMax's USB driver, setting "DSD output"); DSD remastering 🟡 written (14th pass: DSD64/128 as DoP); native DSD ❌ | 🟡 `engine/dsd/*` (`DopStreamReader`, `DopRoutePolicy`, `DopDetector`, `DopRoute`), `extractors/DsdDopExtractor.kt`; tests `DsdTest` 13, `DopStreamReaderTest` 2, `DopRoutePolicyTest` 2, `DopDetectorTest` 2 |
| Tracker (MOD/S3M/XM/IT) | OpenMPT | — | ❌ |
| CUE sheets | Library database | 🟡 **Written (7th pass)**: each sheet track is a library row (`uri#madmax-cue=N`, `cue_start_ms`/`cue_end_ms`, DB v25), played as a clipped Media3 item; the whole-album file is hidden while its sheet is used | 🟡 `core/cue/CueLibrary.kt`, `repository/loader/CueSheetIndexer.kt`, `engine/managers/AudioMediaSource.kt` |
| Gapless | Yes; warns when rates differ | Yes; 🟡 **now switches output rate between gapless tracks** | `SharedAudioMixer.kt` (`beginRateSwitch`, `finishRateSwitch`) |

### 2.3 Hi-Res output

| Feature | Poweramp setting | MadMax | Status | Files |
|---|---|---|---|---|
| Follow track sample rate | `sample_rate`, `global_follow_sr` | Output Sample Rate: Follow Track or fixed | 🟢 rules / 🟡 wiring | `engine/output/SampleRatePolicy.kt` (11 tests), `engine/output/OutputPolicy.kt` |
| Allowed rates | `allowed_srs` | Allowed Sample Rates presets | 🟡 | `settings` |
| Base-rate scaling (44.1 → 88.2, not 48) | `prefer_base_rate` | Base-Rate Scaling | 🟢 / 🟡 | `SampleRatePolicy.kt` |
| Rate change between gapless tracks | (built in) | Switch Rate Between Tracks | 🟡 | `SharedAudioMixer.kt` |
| Float32 output | `float` | Hi-Res Output | ✅ | `prefs/AudioPreferences.kt` |
| 16/24/32-bit integer output | `sample_fmt` | **USB route**: Auto/16/24/32, exact rounding | 🟢 rounding / 🟡 USB | `engine/output/PcmQuantizer.kt` (5 tests), `jni/usb_driver/usb_iso_stream.cpp`, `uac_negotiator.cpp` |
| Bit-perfect | `perfect_bit_perfect` | Android 14 USB mixer **or** USB exclusive with DSP and volume bypassed | 🟡 | `engine/output/BitPerfectController.kt`, `OutputPolicy.kt` |
| Output capability detection | Audio outputs log | Probe of rates, encodings, channels, bit-perfect support | 🟡 | `engine/output/AudioCapabilityProbe.kt` |
| **Auto-Configure** (MadMax only) | — | Picks rate, allowed rates, Hi-Res, dither, bit-perfect for the current output; auto on first use of a new device | 🟢 rules (8 tests) / 🟡 | `engine/output/AudioAutoConfig.kt`, `AudioAutoConfigurator.kt` |
| Per-output settings | per-output screens | Separate settings per output (speaker/wired/BT/USB) | 🟡 | `engine/managers/OutputProfileManager.kt`, `prefs/OutputProfilePreferences.kt` |
| Bluetooth codec | `set_codec_sr` | Shown, not set | ⚠️ | `engine/utils/BluetoothCodecReader.kt` |
| DSD over USB (DoP / native) | `allow_dsd_dop`, `prefer_dsd_raw` | 🟡 DoP written (13th pass): only with USB driver + Bit-Perfect + 24/32-bit and nothing that changes samples; the mixer silences DoP whenever that stops being true. Native DSD ❌ | 🟡 | `engine/dsd/*`, `extractors/DsdDopExtractor.kt`, `SharedAudioMixer.kt` (`guardDop`), `madmax_usb_dac.cpp` (`nativeGetActiveFormat`) |
| 64-bit pipeline | `pipeline64` | — | ❌ | `jni/dsp/` |
| Audio Info screen | Audio Info | Chain, rate decision, bit-perfect state, **fidelity score**, detection log | ✅ + 🟡 | `engine/model/AudioPipelineSnapshot.kt`, `engine/model/FidelityScore.kt` (6 tests), `music/.../dialogs/app/AudioPipelineDialog.kt` |

### 2.4 Loudness and analysis

| Feature | MadMax | Status | Files |
|---|---|---|---|
| ReplayGain track/album, preamp, untagged gain, prevent clipping | Yes | ✅ + 🟢 | `engine/audio/ReplayGainCalculator.kt` (11 tests) |
| Opus R128 tags → ReplayGain | At scan time | 🟡 | `repository/src/main/jni/taglib_jni.cpp` |
| EBU R128 loudness, true peak, stereo analysis | Track analysis | 🟢 | `music/.../analysis/LoudnessMeter.kt`, `TruePeakMeter.kt`, `StereoMeter.kt` (13 tests) |

---

## 3. Library — summary

Full table and plan: [POWERAMP_LIBRARY_SETTINGS_PLAN.md](POWERAMP_LIBRARY_SETTINGS_PLAN.md).

| Area | MadMax has | Missing (plan step) |
|---|---|---|
| Scanning | Folder picker (SAF), scan, full rescan, scan on resume, hidden-file filters, min length/size | auto-scan on storage change (L4), tag encoding (L10), ignore video (L9) |
| Lists | Sorting per list, 🟢 **ignore The/A/An** (`repo/sort/SortKey.kt`) | hide Unknown, track numbers, join albums (L8) |
| Playback memory | Bookmarks, play stats, clear stats | 🟡 per-track resume + count-as-played % written (6th/8th pass) |
| Queue / shuffle | Add to queue, play next, No Reshuffle | 🟡 Play Next order + queue-end (9th pass); open: category shuffle (L11) |
| Playlists | Import/export M3U/PLS/WPL | 🟡 no duplicates, add at start, remove missing songs (9th pass) |
| Artists | Splitting + whitelist | editable symbols, composers/genres (L7) |

---

## 4. Other screens

| Poweramp | MadMax | Status | Files |
|---|---|---|---|
| Skins, day/night | MadMax themes and accents | ✅ (different system) | `theme/` module, `prefs/AppearancePreferences.kt` |
| Language | In-app language picker | ✅ | `music/.../adapters/AdapterLanguage.kt` |
| Keep screen on | Yes | ✅ | `music/.../extensions/activities/BaseActivity.kt` |
| Lyrics (LRC, offset) | LRC files and tags, sync offset | ✅ | `repo/repositories/LrcRepository.kt`, `music/.../managers/LyricsManager.kt` |
| Notification buttons | Custom media buttons | ⚠️ not configurable to 6 slots | `MadMaxPlayerService.kt` (`CommandButton`) |
| Android Auto | Media library service | ✅ (Poweramp's grid/art options not checked) | `MadMaxPlayerService.kt` |
| Widgets | Several widgets | ✅ | `BaseWidgetProvider.kt` |
| Lock screen | System media controls | ⚠️ no own lock screen | — |
| Album art download | MusicBrainz artist/album art | ✅ | `MusicBrainzArtistCover.kt`, `AlbumCover.kt` |
| Blurred backgrounds | Blur module | ⚠️ fewer options | `blur/` module |
| Visualization | Milkdrop presets | ✅ | `milkdrop/` module, `VisualizerProcessor.kt` |
| Sleep timer | Yes | ✅ | `SleepTimerDialog.kt`, `MediaPlaybackManager.kt` |
| Wake lock | Media3 wake mode | ✅ | `CrossfadePlayerManager.kt` (`setWakeMode`) |
| Internet radio | Radio stations | ⚠️ no buffer/user-agent settings | `repo/radio/RadioStationStore.kt` |
| Scrobbling (Last.fm) | — | ❌ | |
| Pause on screen off | — | ❌ | |
| Settings export/import | 🟡 JSON file via Settings > About > Backup; skips licence data, folder grants and device-specific keys | `prefs/manager/SettingsBackup.kt`, `core/backup/SettingsBackupCodec.kt` |
| Chromecast | — | 🚫 (needs Google Cast SDK) | |

---

## 5. Everything this branch changed (all passes)

| Pass | Change | Files |
|---|---|---|
| Phase 1 | Sample-rate policy (Follow Track, allowed rates, base-rate) | `engine/output/SampleRatePolicy.kt`, `OutputPolicy.kt` |
| Phase 1 | Output capability probe, detection log | `engine/output/AudioCapabilityProbe.kt` |
| Phase 1 | Bit-perfect (Android 14 USB) | `engine/output/BitPerfectController.kt` |
| Phase 1 | Fidelity score, Audio Info additions | `engine/model/FidelityScore.kt`, `AudioPipelineSnapshot.kt`, `AudioPipelineDialog.kt` |
| Phase 1 | ReplayGain preamp / untagged / clipping | `engine/audio/ReplayGainCalculator.kt` |
| Phase 1 | Loudness, true peak, stereo meters | `music/.../analysis/*Meter.kt` |
| Rename | Felicity → MadMax, `com.madmax.player` (AGPL credit kept in README and NOTICE) | whole repo |
| 2nd pass | Rate switch between gapless tracks | `engine/audio/SharedAudioMixer.kt` |
| 2nd pass | USB 16/24/32-bit, exact rounding, bit-perfect on USB | `PcmQuantizer.kt`, `MadMaxAudioSink.kt`, `jni/usb_driver/usb_iso_stream.cpp`, `uac_negotiator.cpp` |
| 2nd pass | R128 tags | `repository/src/main/jni/taglib_jni.cpp` |
| 2nd pass | DSD readers + DoP packer (not playing yet) | `engine/dsd/DsdFormat.kt`, `DopPacker.kt` |
| 2nd pass | Per-output profiles store output settings | `prefs/OutputProfilePreferences.kt` |
| 3rd pass | **Auto-Configure Audio** + auto for new outputs | `engine/output/AudioAutoConfig.kt`, `AudioAutoConfigurator.kt`, `MadMaxPlayerService.kt`, `prefs/AudioPreferences.kt` |
| 3rd pass | Allowed Sample Rates presets | `settings` |
| 3rd pass | Resume on headphones/Bluetooth, pause on USB DAC | `MadMaxPlayerService.kt` (`applyConnectionRules`), `prefs/PlaybackPreferences.kt` |
| 4th pass | Ignore The/A/An when sorting | `repo/sort/SortKey.kt`, 4 sorters, 4 view models, `prefs/LibraryPreferences.kt` |
| 5th pass | **FFmpeg demuxer** for APE, WMA, TAK, WavPack, Musepack, TTA, DSF, DFF (+ `.mka` scanning) | `scripts/build-ffmpeg-android.sh`, `engine/src/main/jni/ffmpeg_demux/ffmpeg_demux.cpp`, `jni/CMakeLists.txt`, `engine/ffmpeg/FfmpegDemuxer.kt`, `engine/factories/FfmpegExtractor.kt`, `AppExtractorsFactory.kt`, `core/.../ffmpeg/FfmpegFormats.kt` + `FfmpegSupport.kt`, `AudioScanner.kt`, `FileConstants.kt`, `NOTICE` |
| 6th pass | Count as played %, scan .ts/.webm switch, tempo 0.5–3.0x, bass/treble frequency, settings export/import, orphan visualizer JNI removed | `MadMaxPlayerService.kt`, `AudioScanner.kt`, `AudioDatabaseLoader.kt`, `VolumeKnob.kt`, `jni/dsp/dsp-engine.cpp/.h`, `DspProcessor.kt`, `NativeDspAudioProcessor.kt`, `AudioProcessorManager.kt`, `prefs/manager/SettingsBackup.kt`, `core/playback/*`, `core/backup/*`, `BasePreferenceFragment.kt` |
| 7th pass | **CUE sheets**: scan `.cue`, one library track per sheet track, clipped playback, whole-album file hidden, delete/tag-edit guarded, Settings switch; fixed CueTrack/CueFile infinite recursion, REM DATE/GENRE, non-UTF-8 sheets | `core/cue/*`, `repository/loader/CueSheetIndexer.kt`, `AudioDatabaseLoader.kt`, `AudioScanner.kt` (`getCueFolders`), `models/Audio.java` + `AudioDatabase.kt` (v25), `engine/managers/AudioMediaSource.kt`, `MediaPlaybackManager.kt`, `MadMaxPlayerService.kt`, `MainActivity.kt`, `MediaFragment.kt`, `MetadataEditor.kt` |
| 8th pass | **Per-track resume**: long tracks continue where they were left (min length 5–60 min or off, rewind 0–30 s, forget all) | `core/playback/TrackResumePolicy.kt`, `prefs/manager/TrackPositionStore.kt`, `prefs/PlaybackPreferences.kt`, `MadMaxPlayerService.kt`, `BasePreferenceFragment.kt` |
| 9th pass | **Queue & playlists**: Play Next keeps order, When The Queue Ends (first / last song), Add To Playlists At Start, Remove Missing Songs; fixed re-adding a song moving it to the end of a playlist | `core/playback/QueuePolicy.kt`, `core/playlist/PlaylistAddPlan.kt`, `MediaPlaybackManager.kt` (`playNext`, `handleQueueEnded`), `PlaylistDao.kt`, `PlaylistRepository.kt`, `BasePreferenceFragment.kt` |
| 10th pass | **Headset buttons**: choose actions for pressing the play button twice / three times / holding it (play-pause, next, previous, ±10 s, nothing) and the time between presses; on by default (twice = next, three times = previous) | `core/playback/HeadsetButtonPolicy.kt`, `PlaybackPreferences.kt`, `MadMaxPlayerService.kt` (`onMediaButtonEvent`, `handleHeadsetButton`), `BasePreferenceFragment.kt` |
| 11th pass | **File split (no behaviour change)**: the settings screens moved out of `BasePreferenceFragment.kt` (2,442 → 204 lines) into `Settings*Panel.kt`, one per screen; the player service lost its format/device helpers (`PipelineInfo.kt`), headset buttons (`HeadsetButtonHandler.kt`) and per-track resume (`TrackResumeController.kt`) (2,819 → 2,473 lines). Wherever this document names `BasePreferenceFragment.kt` for a setting, the rows now live in the matching `Settings*Panel.kt` | `music/.../fragments/Settings{Appearance,UserInterface,Configuration,Behavior,AudioEngine,Library,Accessibility,About}Panel.kt`, `engine/.../services/{PipelineInfo,HeadsetButtonHandler,TrackResumeController}.kt` |
| 12th pass | **Audio engine matrix recheck**: dither types (rectangular, triangular, high-pass triangular, Lipshitz and F-weighted noise shaping) with in-place quantization; USB DAC driver shown in release builds; fixed `PcmUtils.writeFloat` scale (32767 → 32768) so 16/24-bit audio through the processors is bit-transparent; remaining items planned in `docs/AUDIO_ENGINE_REMAINING_BATCHES.md` | `core/dsp/Dither.kt`, `dsp-engine.cpp/.h`, `DspProcessor.kt`, `NativeDspAudioProcessor.kt`, `AudioProcessorManager.kt`, `AudioPreferences.kt`, `PcmUtils.kt`, `SettingsAudioEnginePanel.kt` |
| 13th pass | **DSD**: DSD to PCM at 176.4 / 88.2 kHz through a low-pass decimator (DSD256/512 now play); **DoP over USB** (DSF and DFF, DSD64–DSD256) with a new extractor that needs no FFmpeg, used only when the USB driver, Bit-Perfect, 24/32-bit output and an untouched chain are all in place; the mixer recognises DoP by its markers and silences it rather than let a changed setting turn it into noise; Audio Info says why a file went DoP or PCM; Bit-Perfect switch shown on every Android version (the USB driver path needs no Android 14) | `engine/dsd/{DsdPcmDecimator,DopStreamReader,DopRoutePolicy,DopDetector,DopRoute}.kt`, `extractors/DsdDopExtractor.kt`, `AppExtractorsFactory.kt`, `FfmpegExtractor.kt`, `VirtualAudioSink.kt`, `SharedAudioMixer.kt`, `OutputPolicy.kt`, `UsbDacDriver.kt`, `madmax_usb_dac.cpp`, `ffmpeg_demux.cpp`, `AudioPreferences.kt`, `SettingsAudioEnginePanel.kt` |
| 14th pass | **DSD remastering**: every track can be turned into DSD64 or DSD128 for a DSD DAC on MadMax's USB driver, by a 5th-order sigma-delta modulator (120 dB SNR in the audio band in simulation) and sent as DoP; EQ and effects still apply; blocks that are DoP already pass through; Audio Info shows the remastering decision | `engine/dsd/DsdRemaster.kt`, `DopRoutePolicy.kt`, `DopRoute.kt`, `OutputPolicy.kt` (`resolveRate`), `MadMaxAudioSink.kt` (`UsbNativeSink.remasterIfWanted`), `AudioPreferences.kt` (`dsd_remaster_rate`), `SettingsAudioEnginePanel.kt` |
| 15th pass | **Matrix recheck**: 13 settings that had code but no screen now have rows (fades, fade and crossfade curves, audio focus, DVC); crossfade curve now used by the mixer; manual-skip crossfade length; decode buffer; silence between tracks; bass/treble Q; EQ labels, auto-save preset, reset built-in presets; resume on app start, pause on screen off, wait for storage, pause at volume 0, system equalizer button; headset grace period, held-key repeats, vibrate, recent presses; Audio Info shows the USB format the DAC really opened plus separate DSP/output scores and latency; track analysis finds padded bit depth and draws a spectrogram; the DVC/fade/ducking stage and manual audio focus, which were never connected, are now wired; scrobbling broadcasts; headphone-profile suggestion; library: hide unknown, disc numbers, tap to restart, search plays one song, queue add options, album shuffle, clean playlists after delete, rescan on storage change, artist split symbols. Full list: `docs/MATRIX_RECHECK_15TH_PASS.md` | `SettingsFadeFocusRows.kt`, `SharedAudioMixer.kt`, `CrossfadePlayerManager.kt`, `VirtualAudioSink.kt`, `core/playback/{BufferPolicy,MediaButtonLog}.kt`, `dsp-engine.cpp/.h`, `DspProcessor.kt`, `NativeDspAudioProcessor.kt`, `SystemEventReceiver.kt`, `HeadsetButtonHandler.kt`, `MadMaxPlayerService.kt`, `FidelityScore.kt`, `analysis/BitDepthMeter.kt`, `MadMaxEqualizer.kt`, `EqualizerViewModel.kt`, `EqualizerPresetDao.kt` |

Tests (151): `SampleRatePolicyTest` 11, `PcmQuantizerTest` 5, `AudioAutoConfigTest` 8, `DsdTest` 13,
`ReplayGainCalculatorTest` 11, `FidelityScoreTest` 7, `LoudnessMeterTest` 13, `SortKeyTest` 6, `FfmpegFormatsTest` 6, `PlaybackRulesTest` 5, `SettingsBackupCodecTest` 5, `CueLibraryTest` 6, `TrackResumePolicyTest` 4, `QueuePolicyTest` 4, `PlaylistAddPlanTest` 3, `HeadsetButtonPolicyTest` 3, `DitherTest` 4, `DopStreamReaderTest` 2, `DopRoutePolicyTest` 3, `DopDetectorTest` 2, `DsdPcmDecimatorTest` 3, `DsdRemasterTest` 2, `BufferPolicyTest` 2, `BitDepthMeterTest` 2, `MediaButtonLogTest` 2, `AlbumShuffleTest` 8, `LibraryNamesTest` 7, `HeadphoneProfileMatcherTest` 2, `SpectrogramBuilderTest` 2.

---

## 6. Master upgrade plan

Ordered by value to the listener and by risk. **Step 0 must come first**: nothing on this branch is "working"
until it builds and passes the phone checklist.

| # | Step | Poweramp keys | Files | Notes |
|---|---|---|---|---|
| **0** | **Build and phone-test this branch** | — | `DEVICE_TESTING_CHECKLIST.md` | `.\gradlew :engine:testDebugUnitTest :music:assembleDebug`, then the checklist |
| 1 | 🟡 **FFmpeg demuxer — built on this branch** (2026-12-23: FFmpeg built locally with the script, `libmadmax_ffmpeg.so` in both debug APKs). Remaining: play one file of each format on a phone. Release workflows now build or restore FFmpeg for each ABI (`.github/actions/ffmpeg-android`) | — | `engine/factories/FfmpegExtractor.kt`, `engine/ffmpeg/FfmpegDemuxer.kt`, `jni/ffmpeg_demux/ffmpeg_demux.cpp`, `core/.../ffmpeg/FfmpegFormats.kt`, `scripts/build-ffmpeg-android.sh`, `AppExtractorsFactory.kt`, `AudioScanner.kt` | Track analysis (`AudioAnalyzer.kt`) still uses Android's MediaExtractor, so these formats cannot be analysed yet |
| 2 | 🟡 **CUE sheets — written (7th pass)** | `process_cues` | `core/cue/*`, `AudioScanner.kt`, `AudioDatabaseLoader.kt`, Room schema, `MediaPlaybackManager.kt` | Room migration; Media3 clipping |
| 3 | 🟡 **Per-track resume — written (8th pass)** | `restore_pos` | `core/playback/TrackResumePolicy.kt`, `prefs/manager/TrackPositionStore.kt`, `MadMaxPlayerService.kt` (`rememberTrackPosition`, `scheduleTrackResume`) | Tracks ≥ 20 min by default, rewind 5 s |
| 4 | 🟡 **DSD over USB (DoP) — written (13th pass)** | `allow_dsd_dop` | `engine/dsd/*`, USB driver, `SharedAudioMixer.kt` | Only with a DSD DAC to test: DoP to the wrong DAC is loud noise |
| 5 | 🟡 **Count-as-played % — written (6th pass)** | `played_dur` | `MadMaxPlayerService.kt` (`recordPlayWhenCounted`), `core/playback/PlayCountPolicy.kt` | Default stays "when it starts" |
| 6 | 🟡 **Settings export/import — written (6th pass)** | `settings_export/import` | `prefs/manager/SettingsBackup.kt`, `core/backup/SettingsBackupCodec.kt`, `BasePreferenceFragment.kt` | JSON of SharedPreferences |
| 7 | Auto-scan on storage change | `auto_scan` | `AudioDatabaseService.kt`, new `LibraryChangeWatcher.kt` | Android 12+ background limits |
| 8 | 🟡 **Queue & playlist options — written (9th pass)** | `queue_insert_pos`, `pl_no_dups` | `MediaPlaybackManager.kt`, `PlaylistRepository.kt` | |
| 9 | 🟡 **Dither types — written (12th pass)** | `dither` | `jni/dsp/`, `PcmQuantizer.kt` | |
| 10 | 🟡 Tone frequency written (6th pass); Q/slope and AutoEq suggestions still open | `_bassFreq`…, `suggest_autoeq` | `jni/dsp/dsp-engine.cpp` (`nativeDspSetToneFrequencies`), `EqualizerManager.kt` | |
| 11 | Adjustable silence between tracks | `track_end_silence_ms` | `MadMaxPlayerService.kt` (`GAP_DURATION_MS`) | |
| 12 | Scrobbling (via a scrobbler app broadcast) | `scrobble_to_*` | new `engine/managers/ScrobbleBroadcaster.kt` | |
| 13 | Show USB driver in release builds | — | `settings` (`BuildConfig.DEBUG` gate) | Only after testing ≥ 3 DACs |
| 14 | 64-bit pipeline, tracker decoder (🟡 DSD remastering written, 14th pass) | `pipeline64`, `dsd_remaster`, `mod_*` | `jni/dsp/`, new native code | Large native work |
| — | Not planned | Chromecast, Shizuku, vendor Hi-Res tweaks, legacy file access, Poweramp skins | | |

---

## 7. Cross-check with `poweramp_complete_settings_and_upgrade_plan.md`

That plan (written separately from the same APK) lists Poweramp features and a 5-phase plan for "another
music player". Checked against MadMax's code, **MadMax already has much of what it proposes**:

| Plan item | MadMax today | Files |
|---|---|---|
| Parametric EQ: Peaking, Low/High Shelf, Low/High Pass, Band Pass (+ Notch) | ✅ 7 filter types | `jni/dsp/dsp-engine.h` (`kPeqType*`) |
| Per-channel EQ (Both / Left / Right) | ✅ | `jni/dsp/dsp-engine.h` (`kPeqChannel*`) |
| Up to 64 EQ bands | ✅ | `kDspMaxEqBands = 64` |
| Bass/Treble shelves | 🟡 frequency selectable (bass 60–500 Hz, treble 2–12 kHz); slope still fixed (S = 1) | `jni/dsp/dsp-engine.cpp`, `prefs/EqualizerPreferences.kt` (`eq_bass_freq_hz`, `eq_treble_freq_hz`) |
| Reverb, balance, stereo width | ✅ | `engine/processors/DspProcessor.kt`, `engine/processors/NativeDspAudioProcessor.kt`, `engine/managers/AudioProcessorManager.kt` |
| Tempo / pitch | ✅ speed, pitch, lock; 🟡 speed range now 0.5–3.0x like Poweramp (2.0x max while pitch-locked) | `prefs/EqualizerPreferences.kt`, `core/playback/SpeedScale.kt`, `dialogs/app/VolumeKnob.kt` |
| Resampler with cutoff | ✅ own sinc (no SoXR / swresample choice) | `engine/audio/NativeResampler.kt` |
| Dither types (TPDF, Shibata, F-weighted…) | 🟡 rectangular, triangular, high-pass triangular, Lipshitz and F-weighted noise shaping (no Shibata tables) | `core/dsp/Dither.kt`, `dsp-engine.cpp` |
| ReplayGain + R128 tags | ✅ + 🟡 | §2.4 |
| DVC | ✅ | `engine/managers/PlaybackVolumeManager.kt` |
| Track analyzer: LUFS, LRA, max momentary/short-term, true peak, DR per channel, PLR, peak/RMS, DC offset, clipped samples, leading/trailing silence, reversed polarity, identical channels, correlation, side/mid, spectrum, bandwidth/sharp cutoff, "likely upsampled", verdict, suggested gain | ✅ | `music/.../analysis/AudioAnalyzer.kt`, `AudioAnalysisResult.kt` |
| Spectrogram view | ❌ | new view |
| DSP score / Fidelity score | 🟢 fidelity score | `engine/model/FidelityScore.kt` |
| Audio Info signal chain | ✅ + 🟡 | `AudioPipelineDialog.kt` |
| Bluetooth codec detection (SBC, AAC, aptX, LDAC, LHDC…) | ✅ read and shown | `engine/utils/BluetoothCodecReader.kt` |
| Android 14 bit-perfect mixer attributes | 🟡 | `engine/output/BitPerfectController.kt` |
| USB exclusive (libusb, UAC alt-settings, hardware volume) | ✅ debug builds, 🟡 release builds (12th pass) + 🟡 bit depth/bit-perfect | `jni/usb_driver/` |
| DoP / native DSD | 🟡 DoP written (13th pass), native DSD ❌ | `engine/dsd/`, `extractors/DsdDopExtractor.kt` |
| Per-device output profiles | 🟡 4 categories | `OutputProfileManager.kt` |
| Milkdrop visualizer | ✅ own module | `milkdrop/` |
| FFmpeg decoding | 🟡 FFmpeg decoder for Media3 formats + **new FFmpeg demuxer** for APE/WMA/TAK/WavPack/Musepack/TTA/DSF/DFF | §2.2 |
| WavPack / Musepack / OpenMPT | 🟡 WavPack + Musepack via the FFmpeg demuxer; OpenMPT ❌ | plan steps 1, 14 |
| CUE virtual tracks | 🟡 built, not phone-tested; gaps between CUE tracks likely (each track is a separate clipped item), waveform/analysis use the whole file | plan step 2 |
| Per-track resume, count-as-played % | 🟡 both built, not phone-tested | plan steps 3, 5 |
| AutoEq suggestions per device | ❌ import only | plan step 10 |
| Chromecast, Shizuku | 🚫 | |

**Two notes on that plan:**
- Its Phase 1 suggests replacing the player with a native C++ pipeline. For MadMax that is not needed:
  MadMax already runs Media3 with a native DSP, its own mixer, AAudio/Oboe and a USB driver. Rebuilding the
  pipeline would throw away working code; the remaining gaps are specific (demuxer, dither, DSD path).
- Its permission list is right for Poweramp; MadMax's manifest should only gain what a new feature needs
  (for example `FOREGROUND_SERVICE_CONNECTED_DEVICE` only if a USB feature runs a foreground service of that type).
