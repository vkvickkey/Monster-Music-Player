# MadMax — Audio Device Test Report

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

## Physical Device Status
- **Connected devices (`adb devices -l`):** None.
- **Emulators installed:** None.
- **Physical-device result:** **`NOT TESTED`**. All hardware/acoustic scenarios in `docs/MADMAX_AUDIO_TESTING_MATRIX.md` remain pending real Android phones, Bluetooth headsets, and USB DACs.

## Automated JVM Test Runs (Verified in This Session)
- `:core:testDebugUnitTest` — **PASS** (baseline 71 suites / 328 tests + new `DvcPolicyTest`, `PlaylistFileParserTest`, `ReverbPresetsTest`, `ThirdOctaveBandsTest`, `TrackEqBindingsTest`, updated `DvcStatusLinesTest`, `AudioInfoLabelsTest`; **0 failures**)
- `:shared:testDebugUnitTest` — **PASS** (incl. `GraphicEqLayoutTest` covering `5/10/12/15/16/20/24/31/32` bands; **0 failures**)
- `:preferences:testDebugUnitTest` — **PASS** (6 suites, 19 tests; **0 failures**)
- `:engine:testDebugUnitTest` — **PASS** (40 suites, 196 tests; **0 failures**)
- `:milkdrop:compileDebugKotlin` — **PASS**
