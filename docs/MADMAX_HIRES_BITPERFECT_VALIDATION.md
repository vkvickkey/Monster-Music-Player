# MadMax — Hi-Res and Bit-Perfect Validation Status

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

## Verified in Code & JVM Tests
- **Follow Track Sample Rate:** `OUTPUT_SAMPLE_RATE = 0` + `SampleRatePolicy.choose()` + `GAPLESS_RATE_SWITCH`.
- **Base-Rate Scaling:** `PREFER_BASE_RATE` (default `true`) keeps `44.1 / 88.2 / 176.4` and `48 / 96 / 192 / 384` families aligned.
- **DSP / Gain / Downmix Bypass:** `BitPerfectRules.channelRefusal()` refuses silent stereo downmix while claiming bit-perfect; mixer skips ReplayGain & software volume when bit-perfect is active.
- **Format Negotiation:** `OutputPcmFormat` (`FLOAT`, `16`, `24`, `32`) falls back cleanly to float if refused; Audio Info reports `actual` vs `requested`.
- **DSD / DoP / Native DSD / Remastering:** `DsdExtractor`, `DsdPcmDecimator`, `DopPacker`, `DopRoute`, `DopRoutePolicy`, `NativeDsdPacker`, `DsdRemaster` (9 passing test suites; remaster gain fixed at `0.5` / `−6 dB` SACD reference).
- **64-bit Processing Scope:** `DSP_FLOAT64` runs the EQ/Tone biquad cascade in Float64 (NEON `float64x2_t`). Mixer and non-biquad effects run in Float32.

## Not Verified (No Hardware Attached)
- Real Android HAL output rates (`44.1–384 kHz`), integer 24/32-bit acceptance, USB DAC UAC1/UAC2 exclusive operation, DoP/native DSD locking, and loopback bit-exact null tests are all **`NOT TESTED`** until a physical phone and USB DAC are connected.
