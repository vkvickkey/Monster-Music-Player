# MadMax — Audio Gap Analysis

**Date:** 2026-12-28 · **Reference:** Poweramp behavioral checklist (no proprietary code/assets copied).

| Priority | Gap | Category | Impact | Current State | Recommended Fix |
|---|---|---|---|---|---|
| **P0** | Real-device validation (phone, BT, wired, USB DAC) | B/C/H/P/R | Critical | `NOT TESTED` (no ADB device connected) | Execute `docs/MADMAX_AUDIO_TESTING_MATRIX.md` on physical devices across Android 10–16. |
| **P0** | Output backend device validation | B/O | High | **FIXED in code** (BUG-15/18/19/20 + DVC status): `OpenSL ES`, `AAudio`, `Oboe`, `AudioTrack` unlocked & gated via `OutputBackendSupport` (`OpenSL ES` default); `DvcStatusLines` now reflects active backend, untouched-output skip & No-DVC headroom | Verify switching, DVC behavior & stability on physical devices across Android 10–16. |
| **P1** | Per-track automatic bit-depth on Android outputs | C | Medium | `OutputPcmFormat` is fixed (default `FLOAT`); USB exclusive auto-negotiates | Add optional "Follow source bit depth" mode for integer AAudio/Oboe routes. |
| **P1** | Standalone raw `.dts` / `.thd` / `.truehd` extractors | A | Low–Med | **Mitigated** (BUG-17): excluded from scanner; containerized MKV/MP4/TS streams remain indexed | Rebuild static FFmpeg with `dts`/`dca`/`truehd` demuxers/decoders if standalone raw playback is needed. |
| **P1** | USB DAC real buffer latency validation | J/K | Medium | **FIXED in code** (BUG-16): `UsbIsoStream::getBufferedLatencyUs()` measures ring buffer + in-flight URB frames | Validate reported latency against real USB DAC hardware. |
| **P1** | Source channel layout labels in Audio Info | K | Low | **FIXED in code** (2026-12-28): `AudioInfoLabels.channelLayout()` formats `Mono`/`Stereo`/`2.1`/`3.0`/`3.1`/`Quad`/`5.0`/`5.1`/`6.1`/`7.1` in `AudioPipelineDialog` | Verify multichannel metadata display on physical devices. |
| **P2** | 20-band graphic EQ layout | D | Low | **FIXED in code** (2026-12-28): Added `BANDS_20` (ISO 1/2-octave, Q 2.87) to `GraphicEqLayout` | Verify slider layout ergonomics on narrow screens. |
| **P2** | Per-track EQ preset assignment | D | Medium | **FIXED in code** (2026-12-28): `TrackEqBindings` + `EqualizerPreferences` persistence + `EqualizerManager` / `MadMaxPlayerService.onMediaItemTransition` + Settings UI picker row (`eq_per_track_preset`) | Verify end-to-end switching on physical device. |
| **P2** | Studio modulation & room-correction FX | E | Low–Med | Reverb, Bass Enhance, Clarity, Spatial, Musical Balance, Crossfeed active | Add stereo/ping-pong delay, chorus/flanger/phaser, optional FIR convolution engine, and configurable FX order only after P0/P1 device validation. |
| **P2** | Formant & transient preservation for speed/pitch | M | Low | Uses Media3 `SonicAudioProcessor` (WSOLA) | Evaluate phase-vocoder / Rubber Band / Signalsmith Stretch (verify AGPL-3.0 compatibility). |
| **P2** | 31-band analysis bar chart & file noise-floor metric | L | Low | **FIXED in data layer** (2026-12-28): `ThirdOctaveBands` computes 31 ISO 1/3-octave dBFS bands + quietest-block RMS noise floor in `AudioAnalyzer` / `AudioAnalysisResult` | Add UI bar chart & noise-floor row in the Audio Analysis dialog. |
| **P2** | Corrupt-file fuzzing & C++ sanitizers | A/Q/S/T | Medium | Runtime error guards exist; no ASan/UBSan or fuzz CI job | Add host-side C++ sanitizer test harness + malformed file fixtures (`Aiff`, `Dsd`, `FfmpegFormats`). |
| **P2** | Automated CVE / dependency check | T | Low | Manual `NOTICE` tracking | Add Gradle dependency-check / OSV scan in GitHub Actions. |
| **✖** | Chromecast, vendor Direct HD, forced BT codecs | B/J/O | N/A | Closed SDK / hidden APIs / system-app-only | Documented as out of scope for standard AGPL-3.0 builds. |
