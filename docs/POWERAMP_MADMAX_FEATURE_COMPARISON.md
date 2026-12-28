# Poweramp vs MadMax — Complete 45-Category Feature Matrix

**Date:** 2026-12-28 · **Repository:** `vkvickkey/Monster-Music-Player` · **Branch:** `feature/phase1-output-engine`  
**Reference:** Official Poweramp feature list, Audio Info, and DVC documentation (original MadMax implementations only; zero proprietary code/assets/strings copied).  
**Hardware status:** No physical Android device is attached (`adb devices -l` returned empty), so **every hardware/acoustic behavior below is `NOT TESTED` on device**. Status reflects **source code + JVM unit-test verification**.

## Classification Legend
- **SAME** — equivalent behavior implemented and JVM/contract-verified (device listening still `NOT TESTED` where hardware-dependent)
- **PARTIAL** — implemented with a documented scope difference or missing sub-feature
- **MISSING** — not implemented (or out of scope for AGPL-3.0 FOSS builds)
- **UI ONLY** — preference/control exists with no DSP/engine effect (none confirmed in this audit)
- **ENGINE ONLY** — engine/data-layer feature exists without a complete UI control
- **DEVICE LIMITED** — governed by Android OS / OEM / DAC / Bluetooth hardware rules
- **NOT TESTED** — physical hardware/acoustic evidence missing

---

## Full 45-Category Comparison Matrix

| # | Category | MadMax Status | Evidence (Source / Keys) | Gap / Limitation |
|---:|---|---|---|---|
| 1 | Audio Engine | **SAME** *(hw NOT TESTED)* | `MadMaxPlayerService.kt`, `MadMaxAudioSink.kt`, `SharedAudioMixer.kt`, `dsp-engine.cpp` | Native C++ DSP + Media3 mixer; real-time safe (zero hot-path allocs). |
| 2 | Decoder | **SAME** *(BUG-17 mitigated)* | `AppExtractorsFactory.kt`, `FfmpegExtractor.kt`, `ffmpeg_demux.cpp`, `DecoderPolicy.kt` | Automatic (MediaCodec ↔ FFmpeg ext.) + FFmpeg n7.1.1 + OpenMPT; raw `.dts`/`.thd`/`.truehd` excluded from scanner (containerized kept). |
| 3 | Audio Output | **SAME** *(hw NOT TESTED)* | `OutputBackendSupport.kt`, `MadMaxAudioSink.kt`, `OUTPUT_SINK` | Selectable `OpenSL ES` (default), `AAudio`, `Oboe`, `AudioTrack`, USB direct. |
| 4 | Hi-Res | **PARTIAL / DEVICE LIMITED** | `HIRES_OUTPUT`, `OutputPcmFormat.kt`, `SampleRatePolicy.kt` | Float/16/24/32-bit int + 44.1–384 kHz implemented; actual hardware rate depends on phone HAL/USB DAC (`NOT TESTED`). |
| 5 | Follow Track Sample Rate | **SAME** *(hw NOT TESTED)* | `OUTPUT_SAMPLE_RATE = 0`, `GAPLESS_RATE_SWITCH`, `SampleRatePolicy.kt` | Reopens stream on mixed-rate transitions when supported by output. |
| 6 | Bit-Perfect | **PARTIAL / DEVICE LIMITED** | `BIT_PERFECT`, `BitPerfectRules.kt`, `OutputPolicy.kt` | True DSP/RG/volume/downmix bypass verified (`channelRefusal`); AudioTrack int16 passthrough & USB DAC exclusive (`NOT TESTED`). |
| 7 | USB DAC | **DEVICE LIMITED** *(hw NOT TESTED)* | `madmax_usb_dac.cpp`, `usb_iso_stream.cpp`, `UsbQuirks.kt` | `libusb 1.0.30`, UAC1/UAC2 read-back verify, async feedback clock, measured `getBufferedLatencyUs()`. |
| 8 | DVC | **SAME** *(hw NOT TESTED)* | `PlaybackVolumeManager.kt`, `DVC_ENABLED`, `DVC_BLUETOOTH`, `DvcStatusLines.kt` | **Updated 2026-12-28:** status lines now reflect active backend, untouched-output skip & No-DVC headroom. |
| 9 | Headroom Gain | **SAME** | `NO_DVC_HEADROOM_DB` (default −6 dB), `NO_DVC_HEADROOM_AUTO`, `NO_DVC_HEADROOM_BYPASS`, `PREAMP_DB` | Conditional on DVC active vs No-DVC vs untouched output. |
| 10 | Graphic EQ | **SAME** | `GraphicEqLayout.kt`, `EqualizerManager.kt`, `EQ_ENABLED` | Supports **5, 10, 15, 20 (added 2026-12-28), and 31** ISO bands. |
| 11 | Parametric EQ | **SAME** | `PEQ_BANDS_RAW`, `dsp-engine.h/.cpp` | Up to **64 bands**, 8 RBJ filter types, L/R/Both targeting, Float64 biquads. |
| 12 | AutoEQ | **SAME** | `music/src/main/assets/profiles/` (13 `.txt` profiles), `ImportEqualizerPreset.kt`, `PEQFileParser` | Bundled + custom `.txt` import supported. |
| 13 | Per-Output EQ | **SAME** | `OutputProfileManager.kt`, `OutputProfilePreferences.kt` | Independent profiles for Speaker, Wired, Bluetooth, USB DAC. |
| 14 | Per-Track EQ | **SAME** *(hw NOT TESTED)* | `TrackEqBindings.kt`, `PER_TRACK_EQ_BINDINGS`, `EqualizerManager.kt`, `MadMaxPlayerService.kt`, `SettingsFadeFocusRows.kt` | **Added 2026-12-28:** persistent `songHash→presetId`, non-destructive transient override/restore, Settings UI picker. |
| 15 | Bass | **SAME** | `BASS_DB`, `BASS_FREQ_HZ` (default 90 Hz), `BASS_Q_X100` (default 0.71), `BASS_ENHANCE_*` | Shelf + soft-gated harmonic Bass Enhance (BUG-10 fixed). |
| 16 | Treble | **SAME** | `TREBLE_DB`, `TREBLE_FREQ_HZ` (default 10 kHz), `TREBLE_Q_X100` (default 0.71) | Independent RBJ high shelf. |
| 17 | Tone | **SAME** | `EqualizerPreferences`, `dsp-engine.cpp`, `EffectsPreferences` (`MB_*`) | Bass/Treble shelves + 4-band Musical Balance (`Beat/Bass/Harmony/Melody`). |
| 18 | Stereo Expansion | **SAME** | `STEREO_WIDTH` (`0.0–2.0`, default `1.0`) | Mid/side matrix expansion & narrowing. |
| 19 | Mono | **SAME** | `MONO_OUTPUT`, `dsp-engine.cpp` | 20 ms glide on/off. |
| 20 | Balance | **SAME** | `BALANCE` (`−1..+1`), `BalanceLaw.kt` | Unity-center linear pan law with 20 ms glide. |
| 21 | Crossfeed | **SAME** | `CROSSFADE`/`CROSSFEED`, `dsp-engine.cpp` | Bauer/Meier 700 Hz, 0.3 ms delay, 20 ms glide. |
| 22 | Reverb | **SAME** *(updated 2026-12-28)* | `REVERB_MIX/DECAY/DAMP/SIZE`, `ReverbPresets.kt`, `SettingsFadeFocusRows.kt` | Freeverb + **7 named presets** (`Off`, `Small Room`, `Studio`, `Chamber`, `Plate`, `Concert Hall`, `Cathedral`). |
| 23 | Tempo | **PARTIAL** | `PLAYBACK_SPEED`, `SpeedStage.kt` (Media3 `SonicAudioProcessor`) | WSOLA speed `0.5×–3.0×`; no phase-vocoder / formant-preservation option yet. |
| 24 | Pitch | **PARTIAL** | `PITCH` (`−12..+12` st), `PITCH_SPEED_LOCKED`, `SpeedStage.kt` | Independent pitch & tape-lock mode via Sonic. |
| 25 | ReplayGain | **SAME** | `AUTO_REPLAY_GAIN_ENABLED`, `REPLAY_GAIN_MODE`, `REPLAY_GAIN_PREAMP`, `REPLAY_GAIN_UNTAGGED`, `REPLAY_GAIN_PEAK_PROTECTION` | Track/Album + Opus R128 + per-source mixer gain + peak guard. |
| 26 | Loudness Compensation | **SAME** | `LOUDNESS_ENABLED`, `LOUDNESS_LEVEL`, `EffectsTabRows.kt`, `dsp-engine.cpp` | ISO 226 dynamic shelves (UI exposed in BUG-12). |
| 27 | Volume Leveller | **SAME** *(acoustic NOT TESTED)* | `LEVELER_ENABLED`, `LEVELER_AMOUNT`, `LEVELER_TARGET`, `dsp-engine.cpp` | Input-gain-compensated AGC; acoustic pumping check pending on device. |
| 28 | Compressor | **SAME** | `NIGHT_MODE_ENABLED`, `COMP_THRESHOLD/RATIO/ATTACK/RELEASE/MAKEUP` | Stereo-linked DRC compressor with 20 ms glide. |
| 29 | Limiter | **SAME** | `OUTPUT_LIMITER` (default `true`), `LIMITER_CEILING` (default **`-0.3 dBFS`**), `LIMITER_RELEASE`, `PeakGuard.kt` | 1.5 ms look-ahead peak limiter + trailing `tanh` PeakGuard. |
| 30 | Resampler | **SAME** | `RESAMPLER_TYPE` (default SoX), `RESAMPLER_QUALITY`, `RESAMPLER_PHASE`, `RESAMPLER_CUTOFF` (default `0.99`) | Built-in Kaiser sinc, `libsoxr 0.1.3`, FFmpeg `libswresample`. |
| 31 | Dither | **SAME** | `DITHER` (default `true`), `DITHER_TYPE`, `jni/output/dither.h`, `OutputDither.kt` | 9 modes incl. Lipshitz, F/E-weighted, Shibata (low/std/high). |
| 32 | Gapless | **SAME** *(acoustic NOT TESTED)* | `GAPLESS_PLAYBACK` (default `true`), `SharedAudioMixer.kt`, `GAPLESS_RATE_SWITCH` | Dual-slot mixer + mixed-rate drain. |
| 33 | Gapless Smoothing | **SAME** *(default improved 2026-12-28)* | `DEFAULT_FADE_DURATION_MS = 250`, `FADE_IN/OUT/SEEK_FADE_DURATION`, `FADE_CURVE`, `TRACK_GAP_MS` | Smooth click-free play/pause/seek fades default ON (250 ms) + optional track gap ms. |
| 34 | Crossfade | **SAME** | `CROSSFADE_ENABLED`, `CROSSFADE_DURATION`, `CROSSFADE_MANUAL_SKIP`, `CROSSFADE_CURVE` | Auto & manual-skip crossfades with equal-power/S-curve options. |
| 35 | DSD / DSF / DFF / DoP | **SAME** *(DAC NOT TESTED)* | `DsdExtractor.kt`, `DsdPcmDecimator.kt`, `DopPacker.kt`, `DopRoute.kt`, `NativeDsdPacker.kt` | 9 passing engine unit test suites; real DAC validation pending. |
| 36 | Opus / TAK / MKA | **SAME** *(hw NOT TESTED)* | `FfmpegFormats.kt`, `FfmpegDemuxer.kt`, `PipelineInfo.kt`, Media3/FFmpeg ext. | All supported in code; real-file seeking matrix pending on device. |
| 37 | CUE | **PARTIAL** | `CueParser.kt`, `CueLibrary.kt`, `CueSheetIndexer.kt` | Standalone `.cue` sheets implemented & tested (`CueLibraryTest`); embedded CUE tags not separately parsed. |
| 38 | M3U / M3U8 / Radio Streams | **SAME** *(live NOT TESTED)* | `M3uParser.kt`, `M3uWriter.kt`, `PlsParser.kt`, `WplParser.kt`, `PlaylistFileParser.kt` (+ `icy://`/`icyx://`), `PlaylistDatabaseLoader.kt` | Tested in `PlaylistFileParserTest` (2026-12-28); live HTTP/ICY playback pending on device. |
| 39 | Audio Info | **SAME** *(updated 2026-12-28)* | `AudioPipelineSnapshot.kt`, `AudioPipelineDialog.kt`, `AudioInfoLabels.kt`, `StageStatus.kt`, `RequestedActual.kt` | 3-stage inspector, live L/R meters, Fidelity/DSP scores, measured latency, **multichannel layout labels**. |
| 40 | Audio Analysis | **PARTIAL** *(updated 2026-12-28)* | `AudioAnalyzer.kt`, `AudioAnalysisResult.kt`, `AudioAnalysisViewModel.kt`, `ThirdOctaveBands.kt` | LUFS/LRA/TP/DR/clipping/stereo/FFmpeg fallback + **noise floor row** + **31-band data** (`ENGINE ONLY` for 31-band bar chart UI). |
| 41 | Spectrum | **SAME** | `visualizer-fft.cpp`, `AudioPreferences.FFT_RESOLUTION` | Latency-compensated PFFFT spectrum. |
| 42 | Visualization | **SAME** *(hw NOT TESTED)* | `:milkdrop` module (`milkdrop-bridge.cpp`, `MilkdropGLRenderer.kt`), `Milkdrop.kt` | Full MilkDrop OpenGL visualizer module (`:milkdrop:compileDebugKotlin` passes). |
| 43 | Output Profiles | **SAME** | `OutputProfileManager.kt`, `OutputProfilePreferences.kt` | Saves sink, buffer, EQ, effects, headroom per category/device. |
| 44 | Headphone Profiles | **SAME** | `HeadphoneProfileMatcher.kt`, `EqualizerPresetsViewModel.kt` | Automatic suggestion matching connected BT/USB/wired name. |
| 45 | Device-Specific Configuration | **PARTIAL** | `OutputProfilePreferences.kt` (`isPerDeviceProfilesEnabled`) | Per-device hardware/EQ/output profiles implemented; **Chromecast** (`MISSING`, closed SDK) and **Per-Album/Per-Folder EQ** (`MISSING`) are not implemented. |
