# MadMax — Audio Settings Implementation Summary

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

## Changes Implemented in This Session
1. **Graphic EQ Expansion (`GraphicEqLayout.kt` + `GraphicEqLayoutTest.kt`)**
   - Expanded `SUPPORTED_BAND_COUNTS` to **`5, 10, 12, 15, 16, 20, 24, 31, 32`** with bandwidth-matched Q factors.
   - Added pure `customFrequencies(count, firstHz, lastHz)` log-frequency generator (`[20, 20000]` Hz, `[2, 64]` bands).
2. **DVC Policy & Output-Aware Status (`DvcPolicy.kt`, `DvcPolicyTest.kt`, `DvcStatusLines.kt`, `DvcStatusLinesTest.kt`, `PlaybackVolumeManager.kt`)**
   - Centralized DVC activation, gain curve, Android 15+ (+6.0 dB) compensation, smooth-EQ headroom, and safe automatic USB HW/SW/Fixed volume-mode selection in pure `DvcPolicy`.
   - Fixed `DvcStatusLines` to display the resolved active backend (`OpenSL ES`, `AAudio`, `Oboe`, `AudioTrack`), untouched-output skip, and No-DVC headroom state.
3. **Output Profiles (`OutputProfilePreferences.kt`, `OutputProfileManager.kt`)**
   - Exact 4 categories: `WIRED` (Headphones), `SPEAKER`, `BLUETOOTH`, `USB_DAC` (`Chromecast` & `Other` excluded).
   - Added `DSD_REMASTER`, `USB_VOLUME_MODE`, `USB_RESET_VOLUME`, `DVC_COMPENSATE_VOLUME`, `IGNORE_AUDIO_FOCUS`, `DUCK_LEVEL`, and `EQ_LAST_PRESET_ID` to `EXTRA_KEYS`.
4. **Per-Track EQ (`TrackEqBindings.kt`, `TrackEqBindingsTest.kt`, `EqualizerPreferences.kt`, `AudioSettingsReset.kt`, `EqualizerManager.kt`, `MadMaxPlayerService.kt`, `SettingsFadeFocusRows.kt`)**
   - Persistent `songHash=presetId` bindings (kept on audio reset), non-destructive transient override/restore on `onMediaItemTransition`, and Settings UI picker.
5. **Named Reverb Presets (`ReverbPresets.kt`, `ReverbPresetsTest.kt`, `SettingsFadeFocusRows.kt`)**
   - 7 presets (`Off`, `Small Room`, `Studio`, `Chamber`, `Plate`, `Concert Hall`, `Cathedral`) with custom detection.
6. **Resampler Cutoff Range (`SettingsAudioEnginePanel.kt`)**
   - Expanded UI `cutoffChoices` from `0.90–0.99` to full `0.80–0.99`.
7. **Audio Info & Analysis (`AudioInfoLabels.kt`, `ThirdOctaveBands.kt`, `AudioAnalyzer.kt`, `AudioAnalysisResult.kt`, `AudioAnalysisViewModel.kt`, `AudioPipelineDialog.kt`)**
   - Multichannel layout labels (`Mono`, `Stereo`, `2.1`, `3.0`, `3.1`, `Quad`, `5.0`, `5.1`, `6.1`, `7.1`).
   - 31-band ISO 1/3-octave Parseval-normalized analysis data + quietest-block RMS noise floor row.
8. **M3U / Radio Streams (`PlaylistFileParser.kt`, `PlaylistFileParserTest.kt`)**
   - Added `icy://` & `icyx://` stream URL detection + round-trip M3U/M3U8/PLS tests.
9. **Click-Free Fade Defaults (`PlaybackPreferences.kt`)**
   - Updated `DEFAULT_FADE_DURATION_MS` to `250 ms` for play/pause/seek fades.
