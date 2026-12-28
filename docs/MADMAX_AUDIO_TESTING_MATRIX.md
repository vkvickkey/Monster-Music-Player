# MadMax — Audio Testing Matrix

**Date:** 2026-12-28 · **Current Status:** JVM unit tests passing across `:core`, `:shared`, `:preferences`, `:engine` (0 failures; new tests added for `DvcStatusLines`, `AudioInfoLabels.channelLayout`, `ThirdOctaveBands`, `TrackEqBindings`, `ReverbPresets`, `PlaylistFileParser`); physical device tests pending (`NOT TESTED` — no ADB device connected).

## 1. Automated JVM / Contract Tests (Verified)
| Module | Scope | Status |
|---|---|---|
| `:core` | `AudioInfoLabelsTest`, `MusicalBalanceTest`, `FfmpegFormatsTest`, `DecoderPolicyTest`, `CueLibraryTest`, `StageStatusTest`, `RequestedActualTest`, `RoutedDeviceTest`, `SignalAnalysisTest`, `KotlinDspSignalTest`, `DeviceChecklistParserTest` | **PASS** (320 tests, 69 suites) |
| `:preferences` | `AudioSettingsResetTest`, `OutputProfileIdTest`, `OutputSinkSelectionTest` | **PASS** (19 tests, 6 suites) |
| `:repository` | Metadata, sorting, `AudioScannerFormatsTest` (BUG-17) | **PASS** (17 tests, 5 suites) |
| `:engine` | `BitPerfectRulesTest`, `MixerFormatTest`, `DspThreadContractTest`, `RealtimeAllocationContractTest`, `OutputNativeContractTest`, `OutputBackendSupportTest`, `MadMaxAudioSinkRoutingContractTest`, `AudioChainOrderContractTest`, `AudioAutoConfigTest`, `DsdBitDecoderTest`, `DsdPcmDecimatorTest`, `NativeDsdPackerTest`, `SpeedStageTest` | **PASS** (196 tests, 40 suites) |
| `:music` (`fossDebug`) | `AudioInfoStagesTest`, UI/view-model tests | **PASS** (60 tests, 9 suites) |

*(Build note on Windows: set `JAVA_HOME=D:\22\tools\jdk-21` and pass `"-Pksp.incremental=false"`.)*

## 2. Physical Device Testing Matrix (`NOT TESTED` — Run on Connected Phone)
| Scenario | Formats / Rates | Outputs | Expected Result | Status |
|---|---|---|---|---|
| Codec playback & seeking | MP3 (CBR & VBR), AAC/M4A, ALAC, FLAC (16/24-bit), WAV, AIFF, Opus, Vorbis, WMA, APE, WavPack, TAK, TTA, MKA, DSF/DFF, AC-3/E-AC-3, MKV-DTS/TrueHD | Speaker, Wired, BT, USB DAC | Clean playback, accurate seek, accurate Audio Info bit depth/bitrate/artwork | `NOT TESTED` |
| Gapless & rate switch | 44.1→44.1, 44.1→48, 44.1→96, 96→192 kHz FLAC/MP3/APE | Wired, USB DAC | Zero silence gap on same rate; clean drain/reopen on rate change | `NOT TESTED` |
| Musical Balance & Deep Bass | Bass-heavy EDM/hip-hop, acoustic/instrumental, vocal tracks | Speaker, Wired, BT | Beat punches cleanly; Bass locks without mud/clicks; Harmony & Melody separate naturally; 0 dB = exact bypass | `NOT TESTED` |
| Loudness Compensation | Low-volume listening (level 20–50%) | Wired, Speaker | Smooth bass/treble lift with no clipping | `NOT TESTED` |
| Audio Analysis | FLAC, MP3, APE, WV, DSF | Background coroutine | Completes with LUFS, true peak, DR, bands, spectrogram; no crash on cancel | `NOT TESTED` |
| Bit-perfect & DoP / DSD | 16/44.1, 24/96, 24/192, DSD64/128, 5.1 FLAC (downmix on/off) | USB DAC (UAC1/UAC2) | Confirmed rate matches track; 5.1 refuses bit-perfect if downmix forced; DoP/DSD clean or falls back safely | `NOT TESTED` |
| Interruptions & stability | Phone call, BT disconnect/reconnect, USB unplug/replug, screen-off 60 min | All | Immediate pause, clean resume/fallback, no ANR/crash/leak | `NOT TESTED` |
| On-device `SignalTest` | Built-in `Settings → Audio → Signal test` | Offline DSP/resampler | Resampler THD+N < −90 dB, alias rejection > 90 dB, DSP flat bit-exact, Leveler preserves −20 dB | `NOT TESTED` |
| OEM / Android matrix | Android 10–16 (Qualcomm, MediaTek, Exynos, low/mid/flagship) | All | No xrun storms, acceptable CPU/battery | `NOT TESTED` |
