# MadMax Music Player: Audio Engine, Decoding and Hi-Res Upgrade Plan

**Repo:** https://github.com/vkvickkey/Monster-Music-Player (MadMax Music Player; a modified version of Hamza417's AGPL-3.0 music player, see README → License and credits)
**Goal:** reach Poweramp-level features in the audio engine, decoding, Hi-Res/bit-perfect output, the Audio Info screen and the settings. Each step lists the exact files to change or create.
**Reference:** the feature map from the Poweramp build-1039 analysis (`D:\22\code\zmax\apk\AUDIO-ENGINE-DEEP-DIVE.md`).

> ⚠️ **Clean-room rule.** Use Poweramp only as a *feature checklist*. Do not copy its decompiled code, strings, assets
> (`auto_eq.db`, Milk presets) or native libraries into this repo. Poweramp is proprietary, and this repo is AGPL.
> Build everything here from scratch, or with open-source libraries whose licences are compatible with AGPL
> (FFmpeg LGPL, SoXR LGPL, libebur128 MIT, libopenmpt BSD, Oboe Apache-2.0, libusb LGPL, AutoEq data MIT).
> Keep the original author's copyright notice, the credits in README/NOTICE, and the AGPL licence.

---

## Implementation status (updated 2026-12-23, branch `feature/phase1-output-engine`, committed in 21aa9c6, not pushed)

**Legend**
- ✅ **Tested**: pure-Kotlin logic compiled and its JUnit tests run and passing (159 tests, run with Gradle 9.8.1 / Kotlin 2.4.20 on 2026-12-23).
- 🟡 **Built, not device-tested**: code compiles with Gradle and the debug APKs build (2026-12-23), but it has **not been run on a phone**. Needs on-device testing.
- 🔵 **Already in repo**: existed before this plan; no work needed.
- ⬜ **Not started**.

**Nothing is marked done until it builds and plays on a device.** The 🟡 items are the next thing to verify:

```
cd D:\22\code\zmax\repos\Monster-Music-Player
.\gradlew :engine:testDebugUnitTest :music:testDebugUnitTest :music:assembleDebug
```

| Item | Status | What exists |
|---|---|---|
| P1.1 Output driver interface | ⬜ | Not started. Large refactor of `MadMaxAudioSink.kt`, not safe without a build. |
| P1.2 Capability probe + detection log | 🟡 | `engine/.../output/AudioCapabilityProbe.kt` (`OutputCapabilities` is inside it). Log shown in Audio Info (tap "Output Detection Log"). No separate screen yet. |
| P1.3 Sample-rate policy | ✅ logic / 🟡 wiring | `output/SampleRatePolicy.kt` + `SampleRatePolicyTest.kt` (11 tests pass). Wired via `output/OutputPolicy.kt` into `SharedAudioMixer.kt` (`hardwareRateFor`). `getDeviceSampleRate()` now uses the policy, and Audio Info reports the mixer's real rate (`SharedAudioMixer.hardwareSampleRate`). Prefs `output_sample_rate`, `allowed_sample_rates`, `prefer_base_rate`. Settings: Output Sample Rate popup, Base-Rate Scaling switch. **Fixed (2nd pass):** Follow Track used to apply only to the first track, after a skip or after a seek, because the mixer never reopened the output while audio was flowing. `SharedAudioMixer.kt` now plays out the old track and reopens at the next track's rate on gapless changes (`wantsRateSwitch`, `beginRateSwitch`, `hardwareDrained`, `finishRateSwitch`; pref `gapless_rate_switch`, switch "Switch Rate Between Tracks"). Not during a crossfade. Allowed Sample Rates presets added in the 3rd pass. |
| P1.4 Output sample format (24/32-bit) | 🟡 USB only | **USB route:** bit depth now comes from pref `usb_bit_depth` (Auto/16/24/32; Auto = deepest the DAC has) instead of the mixer encoding (`MadMaxAudioSink.usbRequestBitDepth`). The mixer always writes float to USB. `uac_negotiator.cpp` now prefers the deepest alt-setting when no exact match exists. `usb_iso_stream.cpp` `convertAndPack` now rounds exactly (it used `×(2^(N-1)−1)` and truncation, which moved most samples by one step); same formulas in `output/PcmQuantizer.kt` + `PcmQuantizerTest.kt` (5 tests, every 16- and 24-bit value). **AudioTrack/AAudio/Oboe:** still float (Hi-Res on) or 16-bit; float carries 24-bit audio exactly. Integer 24/32 there is not started. **Missing:** reading the negotiated USB format back into Audio Info. |
| P1.5 Bit-perfect | 🟡 | `output/BitPerfectController.kt` (API 34 `setPreferredMixerAttributes`, USB only). While active: DSP bypass (`NativeDspAudioProcessor.isBypassedForBitPerfect`), unity gain and no soft clip in the mixer. Pref `bit_perfect`, settings switch (shown on every Android version since the 13th pass: the platform mixer part needs 14+, the USB driver part does not). **Limit:** only engages when the DAC offers the exact format the mixer writes (float with Hi-Res on, else 16-bit). Needs P1.4 for 24/32-bit integer. Not checked with `dumpsys media.audio_flinger`. **2nd pass:** bit-perfect now also engages on the USB exclusive route (unity gain, no soft clip, DSP bypassed; volume stays on the DAC), and the output is reopened when a USB DAC is attached or removed (`OutputPolicy.needsReconfigure`). Fixed a bug in the 16-bit bit-perfect write path, which never set the buffer limit (`SharedAudioMixer.writeOutput`). |
| P1.6 Per-output profiles | 🟡 | Per-output profiles (`preferences/.../OutputProfilePreferences.kt`) now also save and restore output sample rate, base-rate scaling, bit-perfect, gapless rate switching and USB bit depth per output (speaker / wired / Bluetooth / USB). Older profiles without these keys leave the current values alone. **Missing:** per-device driver, buffer, "no EQ"; a per-output settings screen. |
| P1.7 DVC | ⬜ | Not started. |
| P2 USB DSD / DoP / quirks | 🟡 building blocks | `engine/.../dsd/DopPacker.kt` (DoP v1.1: 0x05/0xFA markers, 16 DSD bits per 24-bit frame, rate = DSD/16) with tests proving DoP passes bit-exactly through the float mixer and the USB 24-bit conversion. **13th pass: connected.** `DsdDopExtractor` sends DSF/DFF as DoP when `DopRoutePolicy` allows it (setting DSD output = DoP, USB driver active, Bit-Perfect on, 24/32-bit USB, no crossfade/speed/pitch/karaoke/night mode/mono/downmix/skip silence). `SharedAudioMixer.guardDop` recognises DoP blocks (`DopDetector`) and silences them unless they pass untouched and the DAC really runs at the DoP rate with ≥ 24 bits (`UsbDacDriver.activeFormat()` → new JNI `nativeGetActiveFormat`). Still needs a real DSD DAC to confirm. Quirks table, raw DSD and release-on-pause not started. |
| P3 Float decoding | 🔵 partial | FFmpeg/sink float output already follows Hi-Res Output (`setEnableFloatOutput(hiresEnabled)`). Not made unconditional (untestable here). |
| P3 FFmpeg format audit | ⬜ | Not started. |
| P3 DSD extractors / routing | 🟡 building blocks | `engine/.../dsd/DsdFormat.kt`: DSF and DSDIFF (uncompressed) header parsing, DSF block de-interleaving and LSB→MSB bit reversal; `DsdTest.kt` (13 tests incl. DoP). **13th pass:** Media3 extractor `extractors/DsdDopExtractor.kt` (DoP, no FFmpeg needed) placed first by `AppExtractorsFactory` when DoP is chosen; otherwise FFmpeg decodes to PCM and `DsdPcmDecimator` brings it to 176.4/88.2 kHz (DSD256/512 now accepted). |
| P3 ReplayGain | ✅ logic / 🟡 wiring | 🔵 Track/album RG from tags already existed. Added `engine/.../audio/ReplayGainCalculator.kt` + `ReplayGainCalculatorTest.kt` (11 tests pass): parsing, track/album fallback, preamp, untagged default, peak protection, R128 Q7.8 → RG2 conversion. Service uses it (`computeReplayGainDb`). New prefs `eq_replay_gain_preamp`, `eq_replay_gain_untagged`, `eq_replay_gain_peak_protection` with settings controls. **2nd pass:** `repository/src/main/jni/taglib_jni.cpp` (`getR128AsReplayGain`) now converts `R128_TRACK_GAIN` / `R128_ALBUM_GAIN` to ReplayGain values at scan time when no `REPLAYGAIN_*` tag exists, so no database change is needed; existing libraries need a rescan. Not compiled (no NDK here). |
| P3 Gapless rate-change warning, libopenmpt, CUE | ⬜ | Not started. |
| P4 64-bit path, dither modes, SoXR | ⬜ | Not started (native). |
| P4 Custom band count, per-band type + channel, AutoEq import | 🔵 | Already in repo: up to 64 PEQ bands (`kDspMaxEqBands`), filter shapes and L/R/both channel (`ParsedBand.packType`, `kPeqType*`), AutoEq / Equalizer APO / GraphicEQ / JSON / CSV import (`shared/.../utils/PEQFileParser.kt`, `ImportEqualizerPreset.kt`). The parser's KDoc note "every band is treated as peaking" is out of date. |
| P4 Tempo range 0.5–3.0× | ⬜ | Current range is 0.5–2.0×. |
| P5.1 Chain view + fidelity score | ✅ logic / 🟡 wiring | `engine/.../model/FidelityScore.kt` + `FidelityScoreTest.kt` (6 tests pass). `NativeDspAudioProcessor.activeEffectNames()`. Audio Info shows Chain, Fidelity Score (with deductions), Rate decision, Bit-Perfect status. **Missing:** separate DSP/output latency fields. |
| P5.2 Track analysis | ✅ logic / 🟡 wiring | `music/.../analysis/LoudnessMeter.kt` (BS.1770 K-weighting, gated integrated LUFS, LRA, max momentary/short-term), `TruePeakMeter.kt` (4× polyphase), `StereoMeter.kt` (correlation, side/mid, identical/inverted, leading/trailing silence). `LoudnessMeterTest.kt` (13 tests pass): K-weighting matches the BS.1770 48 kHz table; EBU Tech 3341 cases 1–4 within ±0.1 LU; Tech 3342 LRA cases within ±1 LU. Wired into `AudioAnalyzer.kt` / `AudioAnalysisResult.kt` / `AudioAnalysisViewModel.kt` (new rows incl. PLR, suggested RG, "likely upsampled from"). **Missing:** band energy, padded-bit-depth check, spectrogram view. |
| P6 Settings tree | 🟡 partial | The Audio Engine screen already has sections (Decoder, Output, Audio Quality, Crossfade, Visualizer, Playback, ReplayGain); added a "Sample Rate & Bit-Perfect" section with the new switch, and "USB DAC Bit Depth" next to the USB DAC switch (debug builds only, like that switch). Separate sub-screens not started. |
| Auto-Configure (3rd pass) | ✅ logic / 🟡 wiring | `engine/.../output/AudioAutoConfig.kt` + `AudioAutoConfigTest.kt` (8 tests), `AudioAutoConfigurator.kt`. Button "Auto-Configure Audio" and switch "Auto-Configure New Outputs" (each new output device is set up once). Also added: Allowed Sample Rates presets, Resume On Wired Headphones / Bluetooth, Pause On USB DAC Connection (`MadMaxPlayerService.applyConnectionRules`). Key-by-key Poweramp mapping: [POWERAMP_FEATURE_GAP_ANALYSIS.md](POWERAMP_FEATURE_GAP_ANALYSIS.md); phone tests: [DEVICE_TESTING_CHECKLIST.md](DEVICE_TESTING_CHECKLIST.md). |
| Housekeeping: README rename | ✅ | Done (see §6). |

New strings: `shared/src/main/res/values/strings_output.xml`, `shared/src/main/res/values/strings_audio_engine.xml` (English only).

---

## 0. What the repo already has (baseline)

| Area | Current implementation | Files |
|---|---|---|
| Player core | Media3 ExoPlayer service | `engine/src/main/java/com/madmax/player/engine/services/MadMaxPlayerService.kt` (2,504 lines) |
| Decoders | Android MediaCodec, or the FFmpeg extension (`org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1`), toggle `AUDIO_DECODER` (LOCAL_DECODER / FFMPEG) | `MadMaxPlayerService.kt:458` (`EXTENSION_RENDERER_MODE_PREFER`), `engine/.../extractors/AiffExtractor.kt`, `engine/.../factories/AppExtractorsFactory.kt` |
| Audio sink | Custom sink with 4 sink types: `DEFAULT` (AudioTrack), `AAUDIO`, `OBOE`, `USB` | `engine/.../audio/MadMaxAudioSink.kt` (1,264 lines, `enum class SinkType` at line 643) |
| Mixer / crossfade | Shared mixer with native resampler; two-player crossfade | `engine/.../audio/SharedAudioMixer.kt`, `VirtualAudioSink.kt`, `managers/CrossfadePlayerManager.kt` |
| Native DSP | C++ DSP: 10-band EQ plus PEQ (RBJ biquads, **double** coefficients), bass, treble, preamp, balance, stereo width, tape saturation, reverb, crossfeed, limiter, loudness, clarity, spatial, leveler, mono, dither (xorshift) | `engine/src/main/jni/dsp/dsp-engine.cpp` (2,776 lines), `dsp-engine.h`; Kotlin bridge `engine/.../processors/NativeDspAudioProcessor.kt`, `DspProcessor.kt` |
| Other processors | Downmix, Karaoke, Night mode, Silence trim, Volume fade, Visualizer | `engine/.../processors/*.kt` |
| Resampler | Own windowed-sinc resampler, quality 16/32/64/128 taps, cutoff 0.80–0.995 | `engine/src/main/jni/resampler/native_resampler.cpp/.h/_jni.cpp`, `engine/.../audio/NativeResampler.kt` |
| Low-latency output | AAudio and Oboe players | `engine/src/main/jni/aaudio/aaudio-player.cpp`, `jni/oboe/oboe-player.cpp`, `processors/AAudioOutputProcessor.kt`, `OboeOutputProcessor.kt` |
| USB DAC (exclusive) | libusb driver: UAC descriptor parser, alt-setting negotiator, isochronous stream, ring buffer, hardware volume | `engine/src/main/jni/usb_driver/*` (`madmax_usb_dac.cpp`, `uac_parser.cpp`, `uac_negotiator.cpp`, `usb_iso_stream.cpp`, `usb_ring_buffer.h`), Kotlin `engine/.../usb/UsbDacDriver.kt`, `UsbDacManager.kt`, `UsbDacReceiver.kt` |
| Output profiles | Saves EQ per output category | `engine/.../managers/OutputProfileManager.kt`, `preferences/.../OutputProfilePreferences.kt` |
| Bluetooth codec | Reads the active codec | `engine/.../utils/BluetoothCodecReader.kt` |
| Audio Info | Pipeline snapshot dialog plus a Kotlin analyzer (peak, RMS, DC, DR, clipping, spectrum, bandwidth, verdict) | `engine/.../model/AudioPipelineSnapshot.kt`, `music/.../dialogs/app/AudioPipelineDialog.kt`, `music/.../analysis/AudioAnalyzer.kt` (561 lines), `AudioAnalysisResult.kt`, `Fft.kt`, `music/.../dialogs/app/AudioAnalysis.kt` |
| Settings | Preference keys in `AudioPreferences.kt` (`hires_output`, `output_sink`, `resampler_quality`, `dither`, `gapless_playback`, `crossfade_*`, …). UI in `music/.../ui/preferences/main/AudioEngine.kt` | `preferences/src/main/java/com/madmax/player/preferences/AudioPreferences.kt`, `EqualizerPreferences.kt` |

**Current "Hi-Res" behaviour:** `hires_output` only switches the mixer to float output (`SharedAudioMixer.kt:48`) and
uses larger ExoPlayer buffers (`MadMaxPlayerService.kt:464–476`). There is **no** follow-track sample rate, no
bit-perfect mode, no output format choice, and no DSD passthrough.

---

## 1. Gap analysis: Poweramp vs Monster

| Poweramp feature | Monster now | Gap | Phase |
|---|---|---|---|
| Output drivers: AudioTrack, OpenSL, AAudio, Hi-Res Direct, USB Exclusive, Chromecast | AudioTrack, AAudio, Oboe, USB | Need a proper driver interface; Chromecast optional | P1 |
| Follow track sample rate + allowed rates + base-rate (44.1/48 family) scaling | No | **Missing** | P1 |
| Sample format choice: 16 / 24 / 32 / Float32 | Float or 16 only | Add 24-bit packed / 32-bit int | P1 |
| Bit-perfect (no DSP, no software volume) | No | **Missing**: Android 14 `MIXER_BEHAVIOR_BIT_PERFECT` plus USB path | P1 |
| Per-output profiles (driver, rate, format, DVC, no-EQ) | EQ only | Extend to output settings | P1 |
| Output detection log | Partial (snapshot) | Add a capability probe screen | P1 |
| DVC (Direct Volume Control) | Volume manager plus USB hardware volume | Formalise DVC mode and headroom | P1 |
| USB: up to 768 kHz, 32-bit, DoP, native DSD, warm-up, quirks, release on pause | PCM only | **DSD / quirks missing** | P2 |
| DSD decode (DSF/DFF) to PCM | Yes, via FFmpeg | — | — |
| DSD bit-perfect output | No | Raw DSD extractor + DoP packer | P2/P3 |
| Float decoder output (no truncation to 16 bit) | Depends | Make sure FFmpeg outputs float/S32 | P3 |
| WavPack, Musepack, APE, TTA, Opus, ALAC | Yes, via FFmpeg | Verify the formats are enabled in the AAR | P3 |
| Tracker formats (MOD/XM/IT/S3M) | No | Optional libopenmpt | P3 |
| ReplayGain + R128 tags | Partial (EQ prefs) | Full track/album/peak-protect + R128/Opus gain | P3 |
| 64-bit pipeline | Double coefficients, float buffers | Optional double processing path | P4 |
| Resampler SoX/SWR + 9 dither / noise-shaping modes | Own sinc, dither on/off | Add dither types; optional SoXR | P4 |
| Variable band count, AutoEq import | 10 bands + PEQ | Custom bands, AutoEq CSV import | P4 |
| DSD remastering (PCM to DSD) | 🟡 written (14th pass): DSD64/128 as DoP over the USB driver, `engine/dsd/DsdRemaster.kt` | Built, not device-tested | P6 |
| Audio Info: chain view, latency, DSP/Fidelity score | Basic snapshot | Expand | P5 |
| Analysis: LUFS, LRA, true peak, PLR, correlation, side/mid, upsampling/lossy detection, silence/gaps, spectrogram | Peak/RMS/DR/clip/spectrum | **Add R128 + true peak + stereo + source checks** | P5 |
| Full settings tree (Audio → Outputs → per-device…) | Single AudioEngine screen | Restructure | P6 |

---

## 2. Target architecture

```
Media3 ExoPlayer
 ├─ Extractors (Media3 + AiffExtractor + NEW DsfExtractor/DffExtractor)
 ├─ Decoders  (MediaCodec | FFmpeg ext.; float/S32 output)
 └─ MadMaxAudioSink
      ├─ PipelineController (NEW)  ── decides: rate, format, bit-perfect, DSP on/off
      ├─ DSP chain (dsp-engine.cpp): PreAmp/RG → PEQ/EQ → Tone → FX → Limiter → Volume(DVC) → Dither
      ├─ Resampler (native_resampler.cpp | SoXR)
      └─ OutputDriver (NEW interface)
           ├─ AudioTrackDriver   (+ Android 14 bit-perfect mixer attributes)
           ├─ AAudioDriver / OboeDriver
           └─ UsbExclusiveDriver (libusb; PCM / DoP / native DSD)
```

**New package:** `engine/src/main/java/com/madmax/player/engine/output/`

---

## 3. Phases, with files

### PHASE 1: Output engine and Hi-Res (highest value)

**1.1 Output driver abstraction**
- **Create:**
  - `engine/.../output/OutputDriver.kt`: interface with `open(format)`, `write(float[] or ByteBuffer)`, `pause`, `flush`, `close`, `capabilities()`, `latencyMs()`
  - `engine/.../output/AudioTrackDriver.kt`
  - `engine/.../output/AAudioDriver.kt`
  - `engine/.../output/OboeDriver.kt`
  - `engine/.../output/UsbExclusiveDriver.kt` (wraps the existing `UsbDacDriver.kt`)
- **Modify:** `engine/.../audio/MadMaxAudioSink.kt`. Replace the `SinkType` `when` branches (the write paths around lines 249, 403 and 544) with a single `OutputDriver` call.
- **Done when:** all four sinks play through the interface, and switching driver needs no change in the sink.

**1.2 Device capability probe ("Output Detection Log")**
- **Create:** `engine/.../output/AudioCapabilityProbe.kt`. Use only public APIs:
  - `AudioManager.getDevices(GET_DEVICES_OUTPUTS)`, `AudioDeviceInfo.sampleRates/encodings/channelCounts`
  - API 31+: `AudioDeviceInfo.audioProfiles`
  - API 33+: `AudioManager.getDirectProfilesForAttributes()`, `AudioTrack.isDirectPlaybackSupported()`
  - API 34+: `AudioManager.getSupportedMixerAttributes(device)` (bit-perfect support)
- **Create:** `engine/.../output/OutputCapabilities.kt` (data class: rates, formats, `supportsBitPerfect`, `supportsDirect`, `hasHwVolume`)
- **UI:** `music/.../ui/preferences/sub/OutputDetectionLog.kt` (text log, shareable)

**1.3 Sample-rate policy (Follow Track / Allowed Rates / Base-rate)**
- **Create:** `engine/.../output/SampleRatePolicy.kt`
  1. If the user set a fixed rate, use it.
  2. In Follow Track mode: use the exact track rate if the device supports it and it's allowed.
  3. Otherwise, with Base-Rate on: use the lowest **integer multiple in the same family** (44.1k gives 88.2/176.4/352.8, 48k gives 96/192/384).
  4. Otherwise use the next higher allowed rate. Never pick a lower one unless nothing is higher.
- **Modify:** `MadMaxPlayerService.kt`, `getDeviceSampleRate()` (line 2138). It currently picks the highest rate ≤ source, used for the Audio Info snapshot (line 1836). Make it call `SampleRatePolicy` so the reported rate matches what the output actually opens.
- **Modify:** `SharedAudioMixer.kt`: reconfigure the output when the track rate changes (gapless across rate changes needs a short fade; show a warning like Poweramp's).
- **Prefs** (`AudioPreferences.kt`): `output_sample_rate` (0 = follow track), `allowed_sample_rates` (bitmask 44.1…768k), `prefer_base_rate`.
- **Tests:** `engine/src/test/.../SampleRatePolicyTest.kt` (table-driven: 44.1k→88.2k, 96k→96k, 22.05k→44.1k, …)

**1.4 Output sample format**
- **Modify:** `SharedAudioMixer.kt` and `MadMaxAudioSink.kt`: support `ENCODING_PCM_16BIT`, `ENCODING_PCM_24BIT_PACKED` (API 31+), `ENCODING_PCM_32BIT`, `ENCODING_PCM_FLOAT`, chosen from the probe results.
- **Modify:** `engine/.../utils/PcmUtils.kt`: float → S24 packed and float → S32 writers with dither applied before quantising.
- **Prefs:** `output_sample_format` (auto / 16 / 24 / 32 / float). Retire `hires_output`, or map it to `auto(best)`.

**1.5 Bit-perfect mode**
- **Create:** `engine/.../output/BitPerfectController.kt`
  - **Android 14+ (API 34), USB devices:** `AudioManager.setPreferredMixerAttributes(attrs, device, AudioMixerAttributes.Builder(format).setMixerBehavior(MIXER_BEHAVIOR_BIT_PERFECT).build())`. Clear it on stop with `clearPreferredMixerAttributes`.
  - **USB Exclusive driver:** already bit-perfect if the DSP is bypassed.
  - When active: skip the DSP chain, software volume, resampler and dither. Use the track's own format and rate. Volume goes to the DAC hardware (`uac_set_volume`, already present).
- **Modify:** `engine/.../processors/NativeDspAudioProcessor.kt`: `isActive()` returns false in bit-perfect mode.
- **Prefs:** `bit_perfect` (global + per output).
- **Done when:** `adb shell dumpsys media.audio_flinger` shows the track rate/format with no mixer resampling.

**1.6 Per-output profiles (extend existing)**
- **Modify:** `engine/.../managers/OutputProfileManager.kt` and `preferences/.../OutputProfilePreferences.kt`. Besides EQ, store: `driver`, `sample_rate`, `allowed_rates`, `sample_format`, `bit_perfect`, `no_dvc`, `no_eq`, `buffer_ms`, `no_duck`, `ignore_audio_focus`.
- Category keys: headset, speaker, BT (+ codec name from `BluetoothCodecReader.kt`), USB (+ VID:PID), cast.

**1.7 DVC (Direct Volume Control)**
- **Modify:** `engine/.../managers/PlaybackVolumeManager.kt`: two modes:
  - DVC: system volume at max, volume applied inside the DSP, so EQ boosts get headroom.
  - System: normal Android volume.
- **Modify:** `dsp-engine.cpp`: final gain stage after the limiter and before dither. Automatic headroom = −(max positive EQ gain) when DVC is off and "No headroom" isn't set.
- **Prefs:** `dvc_enabled`, `no_dvc_bt_absvol`, `no_dvc_preamp_mb`.

---

### PHASE 2: USB DAC (DSD and robustness)

| Task | File |
|---|---|
| Parse UAC2 format types including `FORMAT_TYPE_I` with `PCM8/PCM/IEEE_FLOAT/DSD` bits, and rate ranges up to 768 kHz | `engine/src/main/jni/usb_driver/uac_parser.cpp`, `uac_descriptors.h` |
| Pick the alt setting by (format, bit depth, rate) and prefer `DSD raw`, then DoP, then PCM | `uac_negotiator.cpp` (scoring near line 216–270) |
| **DoP packer** (DSD-over-PCM: 16 DSD bits per 24-bit frame with alternating 0x05/0xFA markers, rate = DSD/16) | **Create** `engine/src/main/jni/usb_driver/dsd_dop_packer.cpp/.h` |
| Native raw DSD write path (bit order and byte grouping per DAC) | `usb_iso_stream.cpp`, `madmax_usb_dac.cpp` |
| Quirks table by VID:PID (warm-up silence, set rate after alt-setting, force full-speed, Apple dongle) | **Create** `usb_driver/usb_quirks.cpp/.h` |
| Release the DAC while paused (optional) | `engine/.../usb/UsbDacManager.kt` |
| Report the final rate/format back to Audio Info | `UsbDacDriver.kt` → `AudioPipelineSnapshot.kt` |
| **Tests:** DoP marker alternation and bit packing | `engine/src/test/.../DopPackerTest` (via a JNI test harness or a Kotlin port of the packer) |

---

### PHASE 3: Decoding

| Task | Files |
|---|---|
| Make FFmpeg output **float or S32**, not S16, so 24-bit sources keep full precision. Check how the Jellyfin decoder is built in `buildAudioSink(…, enableFloatOutput, …)`, and pass `enableFloatOutput = true` | `MadMaxPlayerService.kt:284`, `CrossfadePlayerManager.kt:197` |
| Check FFmpeg AAR formats: alac, ape, tta, wavpack, mpc, opus, vorbis, flac, dsd_lsbf/msbf, wma, truehd. Show a "supported formats" list in About | `engine/build.gradle` (consider your own FFmpeg build if some are missing) |
| **Raw DSD extractors** for bit-perfect DSD: `DsfExtractor.kt` (DSF chunks), `DffExtractor.kt` (DSDIFF, uncompressed). They output DSD bytes with a custom MIME type (`audio/x-dsd`) | **Create** `engine/.../extractors/DsfExtractor.kt`, `DffExtractor.kt`; register in `factories/AppExtractorsFactory.kt` |
| DSD routing: if the output supports DSD (USB DoP/raw) and bit-perfect is on, send raw DSD to `UsbExclusiveDriver`. Otherwise FFmpeg decodes DSD to PCM (current behaviour) | `MadMaxAudioSink.kt`, `PipelineController.kt` (new) |
| ReplayGain: read `REPLAYGAIN_TRACK/ALBUM_GAIN/PEAK`, `R128_TRACK/ALBUM_GAIN`, Opus output gain. Modes: off / track / album / album-then-track, with peak protection. RG preamp and default gain for untagged files | **Create** `engine/.../managers/ReplayGainManager.kt`; modify `EqualizerPreferences.kt` (`eq_replay_gain_mode` exists) and `dsp-engine.cpp` (pre-gain stage) |
| Gapless: keep Media3 gapless (encoder delay/padding). Add "preload next" timing and a warning when the rate changes | `SharedAudioMixer.kt`, `CrossfadePlayerManager.kt` |
| (Optional) Tracker formats via **libopenmpt** (BSD) as a Media3 `Decoder` | **Create** `engine/src/main/jni/openmpt/*`, `engine/.../decoders/OpenMptDecoder.kt` |
| CUE sheet tracks | `core/` (check whether cue parsing exists; there are m3u/pls/wpl parsers in `core/.../m3u/`) |

---

### PHASE 4: DSP precision and features

| Task | File |
|---|---|
| Optional **64-bit processing path** (double buffers through EQ/tone; coefficients are already double) | `dsp-engine.cpp/.h`; pref `pipeline64` |
| Dither modes: none, rectangular, triangular (TPDF), TPDF high-pass, plus noise-shaped (e.g. F-weighted / Shibata-style FIR error feedback written from scratch), applied only when quantising to 16/24 bit | `dsp-engine.cpp` (dither state around line 437 of the header), `NativeDspAudioProcessor.kt` (`applyDitherBits`), pref `dither` from Boolean to Int |
| Resampler: keep the sinc resampler and add an optional **SoXR** (LGPL) "very high" mode | `engine/src/main/jni/resampler/`, `CMakeLists.txt` |
| Custom EQ band count (5–31), first and last frequency, ISO spacing | `EqualizerManager.kt`, `dsp-engine.cpp`, `decorations/.../equalizer/MadMaxEqualizer.kt` |
| Per-band filter type (peak / low-shelf / high-shelf / LP / HP / BP) and per-channel (L/R/both) | `setPeqBands()` exists in `NativeDspAudioProcessor.kt:629`; add a channel mask |
| **AutoEq import**: parse AutoEq `ParametricEQ.txt` / GraphicEQ CSV files that the user picks; suggest a preset per BT/USB device | **Create** `engine/.../managers/AutoEqImporter.kt`, `music/.../dialogs/player/AutoEqDialog.kt` |
| Tempo / pitch: Media3 `PlaybackParameters` already exists (`MadMaxAudioSink.kt:984`); add range 0.5–3.0x in the UI | `music/.../ui/panels/Equalizer.kt` |

---

### PHASE 5: Audio Info screen

**5.1 Processing chain view** (Source → Decoder → DSP → Resampler → Output)
- **Modify:** `engine/.../model/AudioPipelineSnapshot.kt`. Add fields:
  - `decoderName` (MediaCodec name / FFmpeg)
  - `decodedEncoding`
  - `dspActive` + list of active effects
  - `resampler` (none / sinc-q / SoXR) and in/out rates
  - `outputDriver`, `outputDevice`, `outputRate`, `outputEncoding`
  - `bitPerfect` (bool), `dvc` (bool)
  - `latencyDspMs`, `latencyOutputMs`
  - `btCodec`
- **Modify:** `music/.../dialogs/app/AudioPipelineDialog.kt` and `music/src/main/res/layout/dialog_audio_state_snapshot.xml`: show the chain as rows, e.g. `24/96 FLAC → FFmpeg (S32) → DSP: EQ, Limiter → Resampler: none → USB Exclusive 24/96 ✓ Bit-perfect`.
- **Create:** `engine/.../model/FidelityScore.kt`. Your **own** simple scoring, for example:
  - points off for each resampling stage, lossy source, 16-bit truncation, DSP on, BT lossy codec
  - "DSP amount" = number of active effects weighted by gain

**5.2 Track analysis upgrade** (`music/.../analysis/AudioAnalyzer.kt`, `AudioAnalysisResult.kt`)

| Metric | How |
|---|---|
| Integrated loudness (LUFS), LRA, Max Momentary (400 ms), Max Short-Term (3 s) | EBU R128 / ITU-R BS.1770: K-weighting + gating. Write from the spec, or use **libebur128 (MIT)** via JNI: **create** `engine/src/main/jni/analysis/loudness.cpp` |
| True Peak (dBTP) | 4× oversampling (polyphase FIR) peak per BS.1770 |
| PLR | true peak − LUFS |
| Suggested RG gain | −18 LUFS reference (RG2) − integrated loudness, clamped by true peak |
| Stereo correlation, Side/Mid ratio, identical channels, reversed polarity | Running sums of L·R, L², R², (L−S)², (L+S)² |
| Leading/trailing silence, internal gaps | Threshold on block RMS (e.g. −60 dBFS) |
| Lossy / upsampled detection | Existing `bandwidthHz` + `sharpCutoff`; add "likely upsampled from X kHz" when the cutoff is near 22.05/24 kHz but the rate is higher |
| Band energy (subsonic, bass, mid, treble, ultrasonic) | From the existing FFT (`Fft.kt`) |
| Padded bit depth ("16-bit in 24") | Check the low bits of the integer samples |
| Spectrogram view | **Create** `music/.../decorations/.../SpectrogramView.kt` (STFT image) |

- **UI:** `music/.../dialogs/app/AudioAnalysis.kt`, `music/src/main/res/layout/dialog_audio_analysis.xml`, `viewmodels/dialogs/AudioAnalysisViewModel.kt`
- **Tests:** compare against the EBU Tech 3341/3342 test signals (expected LUFS ±0.1).

---

### PHASE 6: Settings tree (Poweramp-style structure, your own wording)

Create sub-screens under `music/src/main/java/com/madmax/player/ui/preferences/sub/` and link them from `ui/preferences/main/AudioEngine.kt`:

```
Audio
├─ Audio Info                         → AudioPipelineDialog
├─ Crossfade, Fade & Gapless          → sub/FadeGapless.kt        (crossfade_*, gapless_playback, preload, fade on pause/seek)
├─ ReplayGain                         → sub/ReplayGain.kt         (mode, source, preamp, default gain, peak protect)
├─ Audio Focus                        → sub/AudioFocus.kt         (exists in AudioFocusController.kt; expose prefs)
├─ Equalizer                          → sub/EqualizerSettings.kt  (bands, custom bands, AutoEq, smooth gains)
├─ Resampler & Dither                 → sub/ResamplerSettings.kt  (quality, cutoff, dither type)
├─ Volume (DVC)                       → sub/VolumeSettings.kt
├─ Bit Perfect                        → sub/BitPerfect.kt         (64-bit pipeline, follow track SR, bit-perfect)
├─ Output Devices                     → sub/OutputDevices.kt
│   ├─ Wired / Speaker / Bluetooth / USB DAC / Other  → sub/OutputDeviceOptions.kt (per-profile)
│   │     driver, sample rate, allowed rates, base-rate, format, bit-perfect, DSD DoP/raw,
│   │     buffer ms, no DVC, no EQ, no duck, ignore audio focus, BT codec params
│   └─ Advanced → Output Detection Log (AudioCapabilityProbe)
└─ Advanced Tweaks                    → sub/AudioTweaks.kt (decoder: MediaCodec/FFmpeg, SW fallback, FFT resolution, reset presets)
```
All keys go in `preferences/src/main/java/com/madmax/player/preferences/AudioPreferences.kt`. Use a
`OutputDevicePreferences.kt` keyed by profile ID for the per-device values.

---

## 4. Suggested order and effort

| Order | Work | Effort | Why first |
|---|---|---|---|
| 1 | P1.1 driver interface + P1.2 probe | M | Everything else builds on these |
| 2 | P1.3 sample-rate policy + P1.4 formats | M | Biggest audible Hi-Res gain |
| 3 | P1.5 bit-perfect (API 34 + USB) | M | Headline feature |
| 4 | P5.1 Audio Info chain | S | Lets you check the steps above |
| 5 | P3 float decoding + ReplayGain | M | Quality and loudness |
| 6 | P1.6 profiles + P1.7 DVC + P6 settings | M | Usability |
| 7 | P5.2 R128/true-peak analysis | M | Audio Info parity |
| 8 | P2 USB DSD (DoP → raw) + P3 DSD extractors | L | Hardest; needs a DSD DAC to test |
| 9 | P4 64-bit / noise shaping / SoXR / AutoEq | M | Polish |
| 10 | DSD remastering (sigma-delta) | XL | Optional |

(S ≈ 1–3 days, M ≈ 1 week, L ≈ 2–3 weeks, XL ≈ a month or more)

## 5. How to verify each step
- **Rates and formats:** `adb shell dumpsys media.audio_flinger`. Check the output thread's sample rate, format and "bit-perfect" flag (Android 14+).
- **USB:** DAC display/LED for rate and DSD; `adb logcat -s MadMaxUsbDac` for alt-setting selection.
- **DSP off in bit-perfect:** a null test. Record the digital output from a USB loopback/recorder, invert it against the source, and expect silence.
- **Loudness:** EBU test vectors. **Resampler:** sweep and spectrum (no aliasing above the cutoff).
- **Regression:** gapless album playback; crossfade across rate changes; BT absolute volume with DVC on and off.

## 6. Housekeeping
- ✅ README renamed to MadMax (2026-12-23), with the attribution and the AGPL licence kept. Publishing modified AGPL code means you must offer its source.
- The latest commit `4a4a1d5` already touched `dsp-engine.cpp` (+1,332 lines), `VolumeFadeProcessor.kt`, `PlaybackVolumeManager.kt` and `AudioAnalyzer.kt`. Build and smoke-test it before starting Phase 1.
