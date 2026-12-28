# MadMax — Audio Settings Implementation Plan

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

## Completed in This Pass (2026-12-28)
1. **DVC backend-aware status & conditional headroom** (`DvcStatusLines.kt`, `SettingsFadeFocusRows.kt`, `DvcStatusLinesTest.kt`).
2. **20-band ISO 1/2-octave graphic EQ layout** (`GraphicEqLayout.kt`: `BANDS_20`, Q = 2.87).
3. **Multichannel layout labels** (`AudioInfoLabels.channelLayout()`, `AudioPipelineDialog.kt`, `AudioAnalysisViewModel.kt`, `AudioInfoLabelsTest.kt`).
4. **31-band ISO 1/3-octave spectrum integrator + noise-floor metric** (`ThirdOctaveBands.kt`, `ThirdOctaveBandsTest.kt`, `AudioAnalysisResult.kt`, `AudioAnalyzer.kt`, `AudioAnalysisViewModel.kt`).
5. **Per-track EQ preset binding, persistence, transient override & Settings UI picker** (`TrackEqBindings.kt`, `TrackEqBindingsTest.kt`, `EqualizerPreferences.kt`, `AudioSettingsReset.kt`, `EqualizerManager.kt`, `MadMaxPlayerService.kt`, `SettingsFadeFocusRows.kt`).
6. **Named Reverb presets** (`ReverbPresets.kt`, `ReverbPresetsTest.kt`, `SettingsFadeFocusRows.kt`).
7. **M3U / M3U8 / PLS radio stream hardening** (`icy://` & `icyx://` in `PlaylistFileParser.kt` + `PlaylistFileParserTest.kt`).
8. **Click-free default fades** (`PlaybackPreferences.DEFAULT_FADE_DURATION_MS = 250`).

## Remaining Phased Roadmap
| Phase | Item | Priority | Notes |
|---|---|---|---|
| **Phase 1 — Hardware Validation** | Execute `MADMAX_AUDIO_TESTING_MATRIX.md` across Speaker, Wired, BT, and USB DAC (Android 10–16) | **P0** | Blocked only by missing physical ADB device. Verify `OpenSL ES` vs `AAudio` vs `Oboe` vs `AudioTrack`, DVC volume paths, DoP/DSD, mixed-rate gapless, and `SignalTest`. |
| **Phase 2 — Settings Reorganisation** | Group Audio Settings UI cleanly into the 12 sections (`Audio Engine`, `Audio Output`, `Direct Volume Control`, `Equalizer`, `Tone & Musical Balance`, `Stereo & Spatial`, `Effects`, `Loudness & Dynamics`, `Resampler & Dither`, `Playback`, `Audio Info & Analysis`, `Profiles & Advanced`) | **P1** | Consolidate rows from `SettingsAudioEnginePanel.kt`, `SettingsFadeFocusRows.kt`, and `EffectsTabRows.kt` without duplicating prefs. |
| **Phase 3 — Audio Analysis UI** | Render the 31-band ISO 1/3-octave bar chart in `AudioAnalysis.kt` from `AudioAnalysisResult.thirdOctaveDb` | **P2** | Data layer is already implemented & tested (`ThirdOctaveBands`). |
| **Phase 4 — Extended EQ Auto-Assignment** | Optional Per-Album / Per-Folder EQ auto-assignment (reusing `TrackEqBindings` pattern) + embedded CUE tag extraction | **P2** | Keep zero-overhead fast path when empty. |
| **Phase 5 — Advanced Engine Polish** | Optional Buffer Count multiplier on native routes, optional full-chain Float64 beyond EQ/Tone, formant-preserving time-stretch (AGPL-3.0 compatible) | **P2** | Only after P0 device CPU/battery profiling. |
| **Phase 6 — Release Build** | Fix Windows cross-drive Gradle/KSP cache (`GRADLE_USER_HOME` on `D:`) and run `:music:assembleFossRelease` + full CI sanitizer/fuzz checks | **P1** | Currently `:music:kspFossDebugKotlin` fails due to `C:\Users\cosai\.gradle` vs `D:\22\...` in Glide's KSP indexer. |

## Out of Scope
- **Chromecast** — requires closed Google Cast SDK (incompatible with AGPL-3.0 FOSS builds).
- **Vendor "Direct HD" / UHQA hidden APIs & forced BT codec switching** — system-app-only / unsafe.
