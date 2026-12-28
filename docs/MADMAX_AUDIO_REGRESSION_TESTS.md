# MadMax — Audio Regression Tests

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

## New / Updated Unit Tests Added (2026-12-28)
| Test File | Module | Coverage | Status |
|---|---|---|---|
| `GraphicEqLayoutTest.kt` | `:shared` | `5/10/12/15/16/20/24/31/32` layouts, ascending freq/Q, `customFrequencies`, `resample`, `toPeakingBands`, `sanitize` | Running in final check |
| `DvcPolicyTest.kt` | `:core` | DVC activation guards, untouched skip, gain curve, Android 15+ compensation, safe USB HW/SW/Fixed resolution | **PASS** |
| `DvcStatusLinesTest.kt` | `:core` | Backend-aware labels, untouched-output skip, No-DVC headroom state | **PASS** |
| `AudioInfoLabelsTest.kt` | `:core` | Added `channelLayout()` (`Mono`/`Stereo`/`2.1`/`Quad`/`5.1`/`7.1`/custom) | **PASS** |
| `ThirdOctaveBandsTest.kt` | `:core` | 31 ISO 1/3-octave Parseval integration + quietest-block RMS noise floor | **PASS** |
| `TrackEqBindingsTest.kt` | `:core` | Parse/serialize, fallback lookup, max-entry eviction | **PASS** |
| `ReverbPresetsTest.kt` | `:core` | Unique IDs, range clamps, `off`/`room`/`hall` invariants, `match()` | **PASS** |
| `PlaylistFileParserTest.kt` | `:core` | M3U8 BOM, fractional durations, `M3uWriter` round-trip, out-of-order PLS, `http`/`https`/`icy`/`icyx` URLs | **PASS** |

## Baseline Suites Previously Verified This Session
- `:core` (71 suites, 328 tests, 0 failures)
- `:shared` (1 suite, 1 test, 0 failures)
- `:preferences` (6 suites, 19 tests, 0 failures — incl. `AudioSettingsResetTest`)
- `:engine` (40 suites, 196 tests, 0 failures — incl. all 9 DSD/DoP suites, `BitPerfectRulesTest`, `MadMaxAudioSinkRoutingContractTest`, `OutputBackendSupportTest`, `RealtimeAllocationContractTest`)
- `:milkdrop:compileDebugKotlin` — **PASS**

## Environment Notes
- JDK: `D:\22\tools\jdk-21`
- `:music:kspFossDebugKotlin` blocked by Windows cross-drive Gradle cache (`C:\Users\cosai\.gradle` vs `D:\22\...` inside Glide's KSP indexer); use `GRADLE_USER_HOME` on `D:` for full `:music` builds.
- Physical-device tests: **`NOT TESTED`** (`adb devices -l` empty).
