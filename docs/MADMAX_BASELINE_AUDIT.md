# MadMax baseline audit (Stage 1 of the "Poweramp-level upgrade plan")

Date: 2026-12-24. Branch `feature/phase1-output-engine`, last commit `af76951` (SoX resampler).

This is Stage 1 of `MadMax_Poweramp_Level_Upgrade_Plan.md`: look at the real code, write down
what exists, and propose the next changes. **No source code was changed for this audit.**

The plan was written without access to the MadMax code. It guessed that ~50% works and proposed
folders like `app/audio/native/`. MadMax already has most of the engine the plan describes, under
different names. This file maps the plan onto the real files.

## Status words used here

| Word | Meaning |
|---|---|
| **Built** | Code exists, compiles, unit tests pass. **Not tested on a phone.** |
| **Partial** | Some of it exists; the gap is written next to it. |
| **Missing** | Not in the code. |
| **Won't do** | Android or a licence doesn't allow it; reason given. |

Nothing is marked **Verified**. That needs the phone checklist
(`DEVICE_TESTING_CHECKLIST.md`), and no phone has been connected yet.

## 1. Baseline build

- Gradle with JDK 21, Android SDK, NDK 28.2, CMake 3.22.1 (all under `D:\22\tools`).
- Modules: `core`, `engine`, `repository`, `preferences`, `shared`, `decorations`, `music` (app).
- Two app versions: `foss` and `play` (play adds Google billing). 64-bit only: arm64-v8a, x86_64.
- Native: `engine/src/main/jni/` (DSP, resamplers, AAudio, Oboe, USB DAC driver, FFmpeg demuxer, libsoxr).
- Full check (all unit tests + both APKs): **323 test runs, 0 failures, BUILD SUCCESSFUL.**
- 64 unit-test files, 9 instrumented-test files (instrumented tests need a phone; not run).

## 2. Source-file map

Paths shortened: `…` = `src/main/java/com/madmax/player`.

| Plan area | Real MadMax files |
|---|---|
| Playback service, MediaSession, Android Auto browsing | `engine/…/engine/services/MadMaxPlayerService.kt` (a Media3 `MediaLibraryService`) |
| Queue, crossfade, gapless, focus | `engine/…/managers/CrossfadePlayerManager.kt`, `MediaPlaybackManager.kt`, `PlaybackStateManager.kt`, `AudioFocusController.kt` |
| Decoder selection | `core/…/core/playback/DecoderPolicy.kt`, `engine/…/managers/AudioMediaSource.kt`; Media3 + Jellyfin `media3-ffmpeg-decoder` 1.9.0 |
| Extra formats (APE, WMA, TAK, WavPack, MPC, TTA, DSF/DFF) | `engine/…/factories/FfmpegExtractor.kt`, `engine/…/ffmpeg/FfmpegDemuxer.kt`, `engine/src/main/jni/ffmpeg_demux/`, `scripts/build-ffmpeg-android.sh` (FFmpeg n7.1.1, LGPL only) |
| PCM mixing, format, resampling | `engine/…/audio/SharedAudioMixer.kt`, `NativeResampler.kt`; native `jni/resampler/` (built-in sinc, SoX, SWR) |
| Output backends | `engine/…/audio/MadMaxAudioSink.kt` (AudioTrack), `processors/AAudioOutputProcessor.kt`, `processors/OboeOutputProcessor.kt`, `engine/…/usb/UsbDac*.kt` + `jni/usb/` |
| DSP / EQ | `engine/…/managers/AudioProcessorManager.kt`, `EqualizerManager.kt`, `processors/DspProcessor.kt`, `jni/dsp/dsp-engine.cpp` |
| Audio Info data | `engine/…/model/AudioPipelineSnapshot.kt`, built in `MadMaxPlayerService.kt` (~lines 2000–2260), `services/PipelineInfo.kt`, `core/…/core/audioinfo/*` |
| Audio Info screen | `music/…/dialogs/app/AudioPipelineDialog.kt`, `dialogs/app/audioinfo/AudioInfoStages.kt`, `res/layout/dialog_audio_state_snapshot.xml` |
| Library scan | `repository/…/repository/scanners/AudioScanner.kt` |
| Tags | read: scanner + TagLib (`TagLibLoader.kt`); write: `repository/…/metadata/MetadataWriter.kt` |
| Playlists | `core/…/core/m3u/PlaylistFileParser.kt` (M3U, M3U8, PLS, WPL import), M3U export in `PlaylistPage.kt` |
| Settings storage | `preferences/…/manager/SharedPreferences.kt`, `preferences/…/AudioPreferences.kt` and siblings |
| Settings screens | `music/…/extensions/fragments/Settings*Panel.kt`, `ui/preferences/sub/AudioSubPanel.kt`, search: `ui/subpanels/PreferenceSearch.kt`, backup: `core/…/backup/SettingsBackupCodec.kt` |

## 3. Audio Info: plan §7 against MadMax

| Plan item | MadMax | Status |
|---|---|---|
| Source: codec, rate, bits, channels, bitrate | Track stage line "FLAC 24 bit 88.2 kHz 2823 kbps", "2 Channels" | Built |
| Source: file size, full path, duration, lossless/lossy, artwork present | File stage (2026-12-24) | Built |
| Source: container name, tag format/version | Not shown (no reader gives it reliably) | Missing |
| Metadata: RG tag values, lyrics present | File stage → Tags | Built |
| Metadata: other tags, CUE index | In the tag editor, not in Audio Info | Partial |
| Actual decoder used | Decoder stage, from the codec Media3 really opened | Built |
| Decoder choice reason | Decoder stage second line | Built |
| Decoder version | Not shown | Missing |
| Decoded PCM format | DSP stage first line (Float32, rate) | Built |
| DSP: EQ, preset, preamp, RG, limiter, resampler, bypass | DSP stage groups, flags `NO_EQ`/`NO_DVC`, bit-perfect "Bypassed" | Built |
| Clipping / peak warning | Not shown live | **Missing** |
| Output backend, device, rate, format, channels | Output and Output Device stages | Built |
| Buffer size / latency | Measured for AudioTrack, AAudio, Oboe; USB still an estimate | Partial |
| Underrun count | Output stage: AudioTrack (Media3 listener), AAudio, Oboe; USB "Not reported" | Built |
| Resampling status (app vs Android) | Resampler stage shows MadMax's and Android's resampling | Built |
| "Unknown / Not reported" instead of 0 | Stages say "Not reported"; old detail rows still show "—" | Partial |
| "Copy all" | Copy button in the header | Built |
| Copy one value | Not yet | Missing |
| Updates on track change, off the main thread | Snapshot is pushed from the service; dialog redraws only on change | Built |
| Collapsible sections | "Show all details" toggle only | Partial |
| Screen-reader labels | Text lines are readable; icons have no descriptions | Partial |

## 4. Player checklist: plan §8 against MadMax

### Library and browsing
| Item | Status | Note |
|---|---|---|
| MediaStore + folder access, chosen music folders | Built | |
| Artists, albums, songs, genres, years, playlists | Built | Composers as a list: Partial |
| Search, sort, group, filter | Built | |
| Rescan / incremental scan / missing-file cleanup | Built | Incremental scan and removal of missing files existed; 2026-12-24 adds Library > Scan When Music Files Change (off by default) and a scan after "file not found"; not phone-tested |
| Album artist, compilations, duplicates | Partial | |
| CUE sheets | Built | Plays CUE tracks |
| Playlist import (M3U, M3U8, PLS, WPL) and M3U export | Built | |
| Large-library performance tests | Missing | Needs a phone |

### Playback
| Item | Status | Note |
|---|---|---|
| Play/pause/next/seek/queue, play next, add to queue | Built | |
| Gapless | Built | |
| Crossfade with duration | Built | |
| ReplayGain track/album, preamp, clip prevention | Built | |
| Sleep timer with fade-out | Built | Fade over the last 10 s / 30 s / 1 min (default 30 s) in the sleep timer dialog, 2026-12-24; not phone-tested |
| Resume position, per-track resume | Built | |
| Audio focus, calls, headphone unplug | Built | |
| MediaSession, notification, lock screen, Bluetooth buttons | Built | |
| Android Auto | Partial | Media3 library service exists; never tested in a car or the Desktop Head Unit |
| Speed / pitch | Built | |
| Play history | Partial | |

### DSP (plan §6)
| Item | Status | Note |
|---|---|---|
| 10-band graphic EQ, presets save/load | Built | |
| Parametric EQ (frequency, gain, Q) | Built | Band input dialog |
| Preamp and headroom | Built | |
| Per-output profiles | Built | `OutputProfileManager.kt` |
| Balance, mono | Built | |
| Channel swap (L↔R) | Built | Settings > Audio > Tone & effects, 2026-12-24 |
| Smooth coefficient changes, no clicks | Built | Needs listening test |
| Limiter | Built | Ceiling and release settings added 2026-12-24 |
| Compressor with threshold/ratio/attack/release | Built | Night mode made adjustable, with a switch (2026-12-24) |
| Volume leveler | Built | |
| Crossfeed, stereo width | Built | |
| Virtual surround | Partial | Downmix/virtualizer only |
| Peak meter | Built | Live L/R meter in Audio Info (2026-12-24) |
| Headphone correction (AutoEQ database) | **Missing** | Needs a database with a licence that allows shipping |
| Room correction | Won't do (for now) | Needs a measurement workflow |
| Safe defaults (EQ flat, effects off) | Built | |

### Output and Hi-Res (plan §5)
| Item | Status | Note |
|---|---|---|
| AudioTrack, AAudio, Oboe, OpenSL ES | Built | |
| USB DAC direct driver, bit-perfect, DoP | Built | Needs real DACs |
| Resamplers: built-in, SoX, FFmpeg SWR | Built | New today |
| Source / processing / output shown apart | Built | |
| Buffer size choices | Partial | Status doc Step 4 |
| 24/32-bit output on normal outputs | Built | Output format setting for AAudio/Oboe/OpenSL ES (2026-12-24); AudioTrack stays float |
| Bluetooth codec choice | Won't do | Android gives apps no way to set it |

### Settings and diagnostics
| Item | Status | Note |
|---|---|---|
| Settings search | Built | |
| Export / import settings | Built | |
| Reset one category | Built | Settings > About > Reset settings: audio engine, equalizer + effects, or playback, 2026-12-24 |
| Crash reports | Built | `CrashReporterActivity` |
| In-app diagnostic report export (engine state, no private paths) | Built | Settings > About > Save diagnostics (text file; no device names, paths and content URIs removed), 2026-12-24 |
| `CODEC_SUPPORT_MATRIX.md` | Built | Written 2026-12-24, with `scripts/make_test_audio.py` (11 WAV test files with known values) |

## 5. What this plan adds beyond `POWERAMP_VS_MADMAX_STATUS.md`

Items the new plan asks for that were not on our list before:

1. **Copy diagnostics** in Audio Info (one value, or everything as text).
2. **AudioTrack underrun count** and an "Unknown / Not reported" policy for every row.
3. **File and metadata section** in Audio Info: size, path (copyable), container, duration,
   lossless/lossy, artwork, tag format, ReplayGain tag values, lyrics present.
4. **Decoder fallback reason** (why FFmpeg or Android was picked).
5. **Codec support matrix** document, plus a small test-file set (generated, not downloaded).
6. **Channel swap** and adjustable **limiter ceiling/release**.
7. **Diagnostic report export** (no private file paths by default).

## 6. Proposed change list, in order

Each item ends with build, unit tests and new phone-checklist lines. Nothing is called done without a phone test.

| # | Change | Size | Why first |
|---|---|---|---|
| 0 | **Phone test** of the current APK (checklist sections 23–24 first) | — | Only way to turn "Built" into "Verified" |
| 1 | Audio Info: copy-all diagnostics, file + metadata section, underrun count, "Not reported" everywhere, decoder fallback reason | Medium | The plan's Phase 2 gate; builds on today's Audio Info work |
| 2 | `docs/CODEC_SUPPORT_MATRIX.md` + generated test files (WAV/FLAC at 44.1/96/192 kHz, mono/stereo) | Small | Plan Phase 3 gate: claim only tested formats |
| 3 | Buffer size choices and 24/32-bit output (status doc Step 4) — **Built 2026-12-24** | Medium | Plan §5.4 |
| 4 | DSP gaps: channel swap, limiter ceiling/release, live peak meter, user compressor — **Built 2026-12-24** | Medium | Plan §6.2–6.3 |
| 5 | Diagnostic report export, reset-a-category, sleep-timer fade-out — **Built 2026-12-24** | Small | Plan §8 |
| 6 | Library extras (auto-scan, missing-file cleanup) — **Built 2026-12-24** | Medium | Status doc Step 5 |
| 7 | Headphone correction only if a database with a usable licence is found | Medium | Licence first |

Not planned: copying Poweramp code, its `.so` files, `auto_eq.db`, skins or branding; Bluetooth codec choice;
room correction without measurements.
