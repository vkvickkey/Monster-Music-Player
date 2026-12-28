# MadMax — Audio Improvement Roadmap (Phased)

**Guiding Principle:** Verify and stabilize the real signal path before adding extra effects. Keep all hot-path DSP real-time safe (zero allocations, zero blocking locks). Preserve AGPL-3.0 compliance and never copy proprietary Poweramp code/assets.

---

## Phase 1 — Audio Correctness & Stability (P0)
- **Already Completed (2026-12-28):**
  - CBR seeking enabled (`AppExtractorsFactory.kt`), preserving VBR Xing/VBRI tables.
  - Real `bitDepth` / `bitrate` / TagLib artwork fallbacks (`MadMaxPlayerService.kt`, `AudioInformationViewModel.kt`, `PipelineInfo.kt`, `AudioInfoLabels.kt`).
  - `PlaybackInfo.kt` `lastPlayed == 0` relative-time bug fixed.
  - `AudioAnalyzer.kt` FFmpeg fallback + expanded `LOSSLESS_MIMES`.
  - `applyBassEnhance` soft fade gate across `[1e-5, 1e-4]` (`dsp-engine.cpp`).
  - AAudio/Oboe disconnect-recovery refcounting, USB attach/detach thread deferral, transient USB 0 dB jump removal, `MediaMetadataLoader` leak fix.
- **Next:** Run physical-device smoke tests (speaker, wired, BT, USB DAC) and log any glitches, pops, stalls, or underruns into `MADMAX_AUDIO_BUG_REGISTER.md`.

## Phase 2 — Decoder & Output Engine (P0/P1)
- **Already Completed (2026-12-28):**
  - Unlocked selectable output drivers (`OpenSL ES`, `AAudio`, `Oboe`, `AudioTrack`) gated by `OutputBackendSupport` while preserving `OpenSL ES` as safe default (BUG-15).
  - Fixed fallback sink type derivation, hardcoded Audio Info labels, and stale route flags on backend switch (BUG-18/19/20).
  - Excluded unsupported standalone raw `.dts` / `.thd` / `.truehd` files from `AudioScanner` while keeping containerized streams indexed (BUG-17).
- **Next:** Validate backend switching and HDMI / HDMI ARC routing on real hardware; rebuild static FFmpeg with `dts`/`dca`/`truehd` if standalone raw support is required.

## Phase 3 — Hi-Res & Bit-Perfect Audio (P1)
- **Already Completed:** `BitPerfectRules.channelRefusal()` + `OutputPolicy` / `SharedAudioMixer` guard preventing silent stereo downmixing while claiming bit-perfect.
- **Next:** Add optional per-track follow-source bit-depth mode on Android integer routes; hardware-verify `44.1–384 kHz`, DoP, and opt-in native DSD (`DSD_U32_BE`) on real USB DACs.

## Phase 4 — Advanced DSP & Equalizer (P1)
- **Already Completed:** Native real-time **4-band Musical Balance** (`Beat / percussion`, `Bass`, `Harmonic filler`, `Melody / lead`), **Loudness Compensation** UI exposed in `EffectsTabRows.kt`.
- **Next:** Per-track EQ preset binding, optional 20-band graphic EQ layout, optional studio FX (stereo/ping-pong delay, chorus, phaser) and FIR room correction only if CPU/battery budgets pass Phase 7.

## Phase 5 — USB DAC & Output Profiles (P1)
- **Already Completed (2026-12-28):** Replaced hardcoded 200 ms / 50 ms USB latency estimates with measured `UsbIsoStream::getBufferedLatencyUs()` ring-buffer + in-flight URB telemetry (BUG-16).
- **Next:** Validate USB DAC latency telemetry and quirk matrix (warm-up, full-speed cap, idle release, HW/SW/Fixed volume modes) across multiple dongles/desktop DACs.

## Phase 6 — Audio Info & Analysis (P2)
- Add descriptive channel layout labels (`5.1`, `7.1`), 31-band analysis bar chart, and quietest-block noise-floor metric.

## Phase 7 — Performance Optimization (P2)
- On-device CPU, native heap, callback time, thermal, and battery profiling across low/mid/flagship SoCs (Qualcomm, MediaTek, Exynos).
- Add explicit ARM/x86 denormal flush mode (FTZ/DAZ) where safe and benchmark SoX vs SWR vs built-in sinc.

## Phase 8 — Device Testing & Regression Validation (P2)
- Add malformed/corrupt file fixtures & host-side ASan/UBSan test harness.
- Execute full `MADMAX_AUDIO_TESTING_MATRIX.md` and run loopback bit-perfect null tests.
