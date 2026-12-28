# MadMax vs Poweramp — Consolidated Audio Parity Audit

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`  
See also:
- [POWERAMP_1039_MADMAX_AUDIO_SETTINGS_COMPARISON.md](POWERAMP_1039_MADMAX_AUDIO_SETTINGS_COMPARISON.md)
- [POWERAMP_MADMAX_FEATURE_COMPARISON.md](POWERAMP_MADMAX_FEATURE_COMPARISON.md)
- [MADMAX_DVC_AND_VOLUME_AUDIT.md](MADMAX_DVC_AND_VOLUME_AUDIT.md)
- [MADMAX_HIRES_BITPERFECT_VALIDATION.md](MADMAX_HIRES_BITPERFECT_VALIDATION.md)
- [MADMAX_OUTPUT_PROFILE_DESIGN.md](MADMAX_OUTPUT_PROFILE_DESIGN.md)

All audio preferences trace through UI → `preferences/` → `core/` policy → `engine/` service/sink/mixer → native C++ (`dsp-engine.cpp`, `dither.h`, `resampler/`, `usb_driver/`) with zero confirmed UI-only settings. Remaining items are physical-device/DAC validation (`NOT TESTED`), optional full-chain Float64 beyond EQ/Tone, optional non-USB reconfiguration delay, embedded CUE tags, Per-Album/Per-Folder EQ, and Chromecast (out of scope, closed SDK).
