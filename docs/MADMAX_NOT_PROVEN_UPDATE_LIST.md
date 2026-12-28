# MadMax — "Not Proven" / "Not Verified" Update List

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

This document audits every item previously marked **"Not proven"** or **"Not verified"** in the Poweramp vs MadMax comparison table against the actual repository source files and JVM unit tests.

> **Important honesty note:** No physical Android device is attached (`adb devices -l` returned empty), so **hardware/acoustic validation remains `NOT TESTED` on device**. Code and unit tests below are verified directly in this workspace.

---

## Status of All 10 "Not Proven" / "Not Verified" Items

| # | Feature | Old Status | Actual Verified Status | Evidence / What Was Updated | Remaining Action |
|---:|---|---|---|---|---|
| 1 | **AutoEQ presets** | Not proven | **Already implemented** | `music/src/main/assets/profiles/` bundles **13 AutoEQ `.txt` profiles** (AKG K712 Pro, AirPods Max, ATH-M50x, DT 770 Pro, HIFIMAN Sundara, Moondrop Aria, Blessing 2, Galaxy Buds2 Pro, etc.); `EqualizerPresetsViewModel.kt` parses them via `PEQFileParser`; `ImportEqualizerPreset.kt` imports custom AutoEQ `.txt` files. | Test importing extra AutoEQ files on device. |
| 2 | **Per-headphone EQ** | Not proven | **Already implemented** | `core/eq/HeadphoneProfileMatcher.kt` matches connected BT/USB/wired device names against profiles (`HeadphoneProfileMatcherTest` passing) and sorts the suggested profile first in `EqualizerPresetsViewModel.kt`; `OutputProfileManager` stores per-device profiles. | Test matching against real Bluetooth/USB device names. |
| 3 | **Per-track EQ** | Not proven | **Updated & implemented (2026-12-28)** | Added `core/eq/TrackEqBindings.kt` (+ `TrackEqBindingsTest`), `EqualizerPreferences` persistence (`PER_TRACK_EQ_BINDINGS`, kept in `AudioSettingsReset.KEPT`), non-destructive transient override/restore in `EqualizerManager.kt` + race-guarded `MadMaxPlayerService.onMediaItemTransition`, and the **Per-Track EQ Preset** picker row in `SettingsFadeFocusRows.kt` (`strings_fade_focus.xml`). | Test song switching on device. |
| 4 | **DSD / DSF / DFF** | Not proven | **Already implemented (9 test suites passing)** | `DsdExtractor.kt`, `DsdPcmDecimator.kt`, `DsdFilterDesign.kt`, `DsdBitDecoder.kt`, `DsdRemaster.kt`, `FfmpegDemuxer.kt`; covered by `DsdTest`, `DsdSignalTest`, `DsdBitDecoderTest`, `DsdPcmDecimatorTest`, `DsdRemasterTest`, `NativeDsdPackerTest`. | End-to-end playback test with real `.dsf`/`.dff` files & DAC. |
| 5 | **DoP (DSD over PCM)** | Not proven | **Already implemented (test suites passing)** | `DopDetector.kt`, `DopPacker.kt`, `DopRoute.kt`, `DopRoutePolicy.kt`, `DopStreamReader.kt`, `NativeDsdPacker.kt`; covered by `DopDetectorTest`, `DopRoutePolicyTest`, `DopStreamReaderTest`, `NativeDsdPackerTest`. | Validate with a real DoP-capable USB DAC. |
| 6 | **M3U / M3U8 radio streams** | Not proven | **Updated & verified (2026-12-28)** | `M3uParser.kt`, `M3uWriter.kt`, `PlsParser.kt`, `WplParser.kt`, `PlaylistFileParser.kt` wired into `PlaylistDatabaseLoader.kt` (saves stream URLs into `RadioStation` store) + `CrossfadePlayerManager.kt` custom `User-Agent`. **Updated:** added `icy://` and `icyx://` support in `PlaylistFileParser.isStreamUrl()` + added `PlaylistFileParserTest.kt`. | Test live HTTP/HTTPS/ICY streams on device. |
| 7 | **Chromecast** | Not proven | **Out of scope (not possible in FOSS build)** | Requires Google's closed proprietary Cast SDK (incompatible with standard AGPL-3.0 FOSS builds). | Documented as out of scope. |
| 8 | **System MusicFX** | Not proven | **Already implemented** | `engine/effects/SystemEffectsBridge.kt` + `allow_system_effects` / `system_equalizer` rows in `SettingsFadeFocusRows.kt` (AudioTrack output only). | Verify panel launch on device with MusicFX/Dolby/Wavelet. |
| 9 | **External visualization / MilkDrop** | Not proven | **Already implemented** | Full `:milkdrop` module (`milkdrop-bridge.cpp`, `MilkdropGLRenderer.kt`, `MilkdropSurfaceView.kt`) + `Milkdrop.kt`, `MilkdropPresets.kt`, `VisualizerMenu.kt` (`:milkdrop:compileDebugKotlin` passes). | Test GPU rendering & audio sync on device. |
| 10 | **Android Auto** | Not verified | **Implemented in manifest & service** | `engine/src/main/AndroidManifest.xml` declares `com.google.android.gms.car.application` → `@xml/automotive_app_desc` (`<uses name="media" />`) plus `MediaLibraryService` / `MediaBrowserService`; `MadMaxPlayerService.kt` implements `onGetLibraryRoot` and `onGetChildren`. | Verify on real Android Auto head unit or Desktop Head Unit (DHU). |

---

## Other Code Fixes Completed Today (2026-12-28)

- **DVC status & conditional headroom** (`DvcStatusLines.kt`, `SettingsFadeFocusRows.kt`, `DvcStatusLinesTest.kt`) — shows actual active output backend (`OpenSL ES` / `AAudio` / `Oboe` / `AudioTrack`), untouched-output skip, and No-DVC headroom state.
- **20-band ISO 1/2-octave graphic EQ layout** (`GraphicEqLayout.kt`) — added `BANDS_20` (22 Hz–16 kHz, Q = 2.87).
- **Multichannel layout labels** (`AudioInfoLabels.kt`, `AudioPipelineDialog.kt`, `AudioInfoLabelsTest.kt`) — `Mono`, `Stereo`, `2.1`, `3.0`, `3.1`, `Quad (4.0)`, `5.0`, `5.1`, `6.1`, `7.1`.
- **31-band ISO 1/3-octave analysis & noise floor** (`ThirdOctaveBands.kt`, `ThirdOctaveBandsTest.kt`, `AudioAnalysisResult.kt`, `AudioAnalyzer.kt`) — data layer ready; UI bar chart/row can be added next.
