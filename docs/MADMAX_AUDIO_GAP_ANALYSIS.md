# MadMax — Audio Gap Analysis

**Date:** 2026-12-28 · **Reference:** Poweramp behavioral checklist (no proprietary code/assets copied).

| Priority | Gap | Category | Impact | Current State | Recommended Fix |
|---|---|---|---|---|---|
| **P0** | Real-device validation (phone, BT, wired, USB DAC) | B/C/H/P/R | Critical | `NOT TESTED` (no ADB device connected) | Execute `docs/MADMAX_AUDIO_TESTING_MATRIX.md` on physical devices across Android 10–16. |
| **P0** | Output backend locked to `OpenSL ES Output` | B/O | High | `AudioPreferences.getOutputSink()` always returns `SINK_OPENSL`; `AudioTrack` & `AAudio` unreachable | Expose selectable `OpenSL ES` / `AAudio` / `Oboe` / `AudioTrack` (keep `OpenSL ES` as safe default) so low-latency `EXCLUSIVE` mode works on supported phones. |
| **P1** | Per-track automatic bit-depth on Android outputs | C | Medium | `OutputPcmFormat` is fixed (default `FLOAT`); USB exclusive auto-negotiates | Add optional "Follow source bit depth" mode for integer AAudio/Oboe routes. |
| **P1** | Standalone raw `.dts` / `.thd` / `.truehd` extractors | A | Low–Med | Decoded inside MKV/MP4/TS only | Add lightweight Media3 extractor wrappers or route raw extensions through `FfmpegExtractor` (rebuild static FFmpeg with `dts`/`truehd` demuxers if needed). |
| **P1** | USB DAC real buffer latency reporting | J/K | Medium | `MadMaxAudioSink.getAudioTrackBufferSizeUs()` returns `200 ms` estimate | Report measured ring-buffer fill + URB latency from `usb_iso_stream.cpp` into `SinkStats`. |
| **P1** | Source channel layout labels in Audio Info | K | Low | Shows `Mono` / `N Channels` | Map channel masks to `5.1 (FL/FR/FC/LFE/BL/BR)` / `7.1` labels. |
| **P2** | 20-band graphic EQ layout | D | Low | Supports `5, 10, 15, 31` bands | Add `BANDS_20` (ISO 1/2-octave) to `GraphicEqLayout` if desired. |
| **P2** | Per-track EQ preset assignment | D | Medium | Only global & per-output/per-device profiles exist | Store optional `songHash → presetId` binding and apply seamlessly in `onMediaItemTransition`. |
| **P2** | Studio modulation & room-correction FX | E | Low–Med | Reverb, Bass Enhance, Clarity, Spatial, Musical Balance, Crossfeed active | Add stereo/ping-pong delay, chorus/flanger/phaser, optional FIR convolution engine, and configurable FX order only after P0/P1 device validation. |
| **P2** | Formant & transient preservation for speed/pitch | M | Low | Uses Media3 `SonicAudioProcessor` (WSOLA) | Evaluate phase-vocoder / Rubber Band / Signalsmith Stretch (verify AGPL-3.0 compatibility). |
| **P2** | 31-band analysis bar chart & file noise-floor metric | L | Low | Uses FFT curve + 5-band `BandEnergyMeter` + `BitDepthMeter` | Add 1/3-octave bin integrator over `spectrumDb` and quietest-block RMS noise floor estimate. |
| **P2** | Corrupt-file fuzzing & C++ sanitizers | A/Q/S/T | Medium | Runtime error guards exist; no ASan/UBSan or fuzz CI job | Add host-side C++ sanitizer test harness + malformed file fixtures (`Aiff`, `Dsd`, `FfmpegFormats`). |
| **P2** | Automated CVE / dependency check | T | Low | Manual `NOTICE` tracking | Add Gradle dependency-check / OSV scan in GitHub Actions. |
| **✖** | Chromecast, vendor Direct HD, forced BT codecs | B/J/O | N/A | Closed SDK / hidden APIs / system-app-only | Documented as out of scope for standard AGPL-3.0 builds. |
