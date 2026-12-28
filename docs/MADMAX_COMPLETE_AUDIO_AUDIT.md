# MadMax — Complete Audio Engine Deep Audit

**Date:** 2026-12-28  
**Repository:** `vkvickkey/Monster-Music-Player` (branch `feature/phase1-output-engine`)  
**License:** AGPL-3.0 (origin: Felicity Music Player; `NOTICE` documents FFmpeg LGPL-2.1+, libsoxr 0.1.3 LGPL-2.1+, libopenmpt 0.8.11 BSD-3-Clause)  
**Target Device Verification:** `NOT TESTED` — `adb devices -l` returned no connected Android device and no emulator is installed in `D:\22\tools\android-sdk`.

---

## 1. Repository Module Map (Verified Paths)

Note: Older references use `FelicityPlayerService.kt` / `FelicityAudioSink.kt`; in this repository they are:
- **Player Service:** `engine/src/main/java/com/madmax/player/engine/services/MadMaxPlayerService.kt`
- **Exclusive Audio Router & Post-Mix Chain:** `engine/src/main/java/com/madmax/player/engine/audio/MadMaxAudioSink.kt`
- **Shared Mixer & Crossfade:** `engine/src/main/java/com/madmax/player/engine/audio/SharedAudioMixer.kt`, `VirtualAudioSink.kt`, `CrossfadePlayerManager.kt`
- **Native DSP Engine:** `engine/src/main/jni/dsp/dsp-engine.h`, `dsp-engine.cpp`, `visualizer-fft.cpp`
- **Resamplers:** `engine/src/main/jni/resampler/` (`native_resampler.cpp`, `soxr_resampler.cpp`, `swr_resampler.cpp`, `resampler_factory.cpp`)
- **Output Backends:** `engine/src/main/jni/aaudio/`, `engine/src/main/jni/oboe/`, `engine/src/main/jni/usb_driver/`, `engine/src/main/jni/output/` (`dither.h`, `pcm_convert.h`)
- **Decoders / Extractors:** `engine/src/main/java/com/madmax/player/engine/factories/AppExtractorsFactory.kt`, `FfmpegExtractor.kt`, `engine/src/main/jni/ffmpeg_demux/ffmpeg_demux.cpp`, `engine/src/main/java/com/madmax/player/engine/extractors/{AiffExtractor,DsdExtractor,TrackerExtractor}.kt`, `org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1`
- **Audio Info / Analysis / UI:** `engine/src/main/java/com/madmax/player/engine/services/PipelineInfo.kt`, `music/src/main/java/com/madmax/player/dialogs/app/{AudioPipelineDialog,AudioInformation,PlaybackInfo}.kt`, `music/src/main/java/com/madmax/player/analysis/AudioAnalyzer.kt`, `music/src/main/java/com/madmax/player/ui/panels/EffectsTabRows.kt`
- **Preferences & Core Rules:** `preferences/src/main/java/com/madmax/player/preferences/{AudioPreferences,EffectsPreferences,EqualizerPreferences,PlaybackPreferences,OutputProfilePreferences,AudioSettingsReset}.kt`, `core/src/main/java/com/madmax/player/core/{dsp,output,audioinfo,ffmpeg,playback,signal}/`

---

## 2. Verified Audio Signal Chain

```text
Source File (MP3/FLAC/ALAC/WAV/AIFF/APE/WV/TAK/TTA/MPC/WMA/MKA/DSF/DFF/MOD...)
  → Reader / Extractor (Media3 DefaultExtractorsFactory w/ CBR seek, AiffExtractor,
      DsdExtractor [PCM or DoP], TrackerExtractor [libopenmpt], FfmpegExtractor [FFmpeg n7.1.1])
  → Decoder (Media3 FFmpeg ext. libffmpegJNI.so [preferred] ↔ Android MediaCodec [fallback];
      FfmpegExtractor/DsdExtractor/TrackerExtractor emit audio/raw PCM directly)
  → VirtualAudioSink (one per crossfade slot A/B; byte-swap & PCM → float32)
  → SharedAudioMixer (ITU surround downmix if enabled, Built-in/SoX/SWR resampler,
      per-source ReplayGain [skipped if bitPerfect], software volume [1f if bitPerfect],
      crossfade gain envelope sum → float32; 16-bit only for engaged AudioTrack bit-perfect)
  → MadMaxAudioSink.runChain (once per block; retained across write retries in ProcessedBlock):
      [Skipped if DoP or bit-perfect]
      VolumeFadeProcessor (DVC / fades / ducking / No-DVC headroom)
      → KaraokeProcessor (mid/side vocal remover)
      → NativeDspAudioProcessor → dsp-engine.cpp:
          EQ (5/10/15/31 graphic or ≤64-band PEQ, Float64 biquad cascade)
          → Tone (Bass 90 Hz / Treble 10 kHz shelves, adjustable freq & Q)
          → Stereo Width (M/S) → Balance (unity-center linear law, 20 ms glide)
          → Tape Saturation (algebraic soft clip)
          → Bass Enhance → Loudness (ISO 226 shelves) → Clarity (dynamic exciter)
          → Spatial Audio → 4-band Musical Balance (Beat/Bass/Harmony/Melody)
          → Volume Leveler (levelerInputGain-compensated AGC)
          → Reverb (Freeverb) → Crossfeed → Channel Swap → Mono Mix
      → NightModeProcessor (stereo-linked DRC compressor, 20 ms glide)
      → Look-ahead Peak Limiter (1.5 ms look-ahead) → Output Meter
      → PeakGuard (tanh above −0.18 dBFS only; bit-exact below)
      → VisualizerProcessor feed → SpeedStage (Media3 Sonic) → trailing PeakGuard
  → Output Sink (exclusive route):
      • USB DAC direct (libusb 1.0.30, UAC1/UAC2, read-back rate verify, DoP/native DSD, dither, measured buffered latency)
      • Oboe → OpenSL ES Output (default Android output; dither via pcm_convert.h)
      • AAudio / Oboe-AAudio (selectable when supported via OutputBackendSupport; API 26+ & native lib)
      • DefaultAudioSink / AudioTrack (selectable fallback; bit-perfect int16 passthrough only)
  → Android Audio HAL / USB Endpoint → DAC
```

**Three Distinct Format Layers Reported in Audio Info (`AudioInfoStages` / `RequestedActual`):**
1. **Source / File Quality:** Container/codec, bit depth (falls back to library `bitPerSample`), sample rate, bitrate (falls back to library `bitrate` / `estimateAverageBitrateBps`), channels, artwork (TagLib first).
2. **Internal Processing Quality:** Float32 mixer, Float64 EQ/tone cascade, active resampler engine & rate delta, ReplayGain & headroom, active DSP effects (including Musical Balance & Loudness).
3. **Actual Hardware Output Quality:** Negotiated stream rate, actual format (`sinkStats.streamBits` / `usbFormat.bitResolution` / `audioTrackBits`), device route source (`RoutedDevice`), underruns, latency, requested-vs-actual mismatches.

---

## 3. Category-Wise Status (All 20 Audit Areas)

| # | Area | Status | Key Evidence & Notes |
|---:|---|---|---|
| 1 | Audio decoding & codec support | **PASS** *(BUG-17 mitigated, hw NOT TESTED)* | FFmpeg n7.1.1 + `libffmpegJNI.so` + MediaCodec + AIFF + DSD + OpenMPT; CBR seeking fixed; raw `.dts`/`.thd`/`.truehd` excluded from scanner (containerized streams remain). |
| 2 | Audio output engine | **PASS** *(hw NOT TESTED)* | Selectable `OpenSL ES` (default), `AAudio`, `Oboe`, `AudioTrack` gated by `OutputBackendSupport`; fallback type/label bugs fixed (BUG-15/18/19/20); HDMI priority `50`. |
| 3 | Hi-Res & bit-perfect output | **PARTIAL** | True DSP/RG/volume/channel-downmix bypass verified (`BitPerfectRules.channelRefusal` added). Physical rates, DoP & native DSD are `NOT TESTED`. |
| 4 | Equalizer & DSP | **PASS** *(1 PARTIAL, 1 MISSING)* | 5/10/15/31 graphic + 64-band PEQ (8 shapes, Float64), Loudness UI exposed. Missing: 20-band option, per-track EQ. |
| 5 | Advanced audio effects | **PARTIAL** | Reverb, Bass Enhance (soft-gated), Clarity, Spatial, Crossfeed, Musical Balance (Beat/Bass/Harmony/Melody). Missing: delay/chorus/flanger/phaser/FIR room-correction/FX order. |
| 6 | Resampler & dithering | **PASS** | Built-in Kaiser sinc, `libsoxr 0.1.3`, `libswresample`, 9 dither/noise-shaping modes incl. Shibata. No linear/cubic options. |
| 7 | Audio mixer & routing | **PASS** | Float32 mixer, ITU downmix, `ProcessedBlock` prevents double processing, Float64 EQ cascade, unity-center balance. |
| 8 | Playback quality & stability | **NOT TESTED** | Code has refcounted recovery, fades, seqlock, mutex-free DSP. Needs physical device long-duration/BT/glitch testing. |
| 9 | Volume & gain management | **PASS** | DVC, No-DVC `-6.0 dB` / auto headroom, `DvcSmoothEq`, ReplayGain + R128 + peak guard, `levelerInputGain` fix, USB HW/SW/Fixed volume modes (no transient 0 dB jump). |
| 10 | USB DAC & external devices | **PASS** *(hw NOT TESTED)* | `libusb 1.0.30`, UAC2 `0x01` read-back verify, async feedback clock, deferred attach/detach swaps, per-device profiles, measured `getBufferedLatencyUs()` (BUG-16 fixed). |
| 11 | Audio Info & signal-chain inspector | **PASS** | `AudioInfoStages`, `RequestedActual`, `StageStatus`, `RoutedDevice`, live L/R meter, Fidelity/DSP scores. Minor: channel layout text shows count only. |
| 12 | Audio analysis & measurements | **PASS** *(1 PARTIAL)* | EBU R128 LUFS/LRA, BS.1770 true peak, DR, clipping, stereo correlation, polarity, FFT spectrum, spectrogram. `FfmpegDemuxer` fallback added! No 31-band bar chart or file THD. |
| 13 | Playback speed & pitch | **PARTIAL** | `SpeedStage` (`0.5×–3.0×`, `-12..+12` st, lock toggle, trailing `PeakGuard`). Missing: formant & transient preservation modes. |
| 14 | Queue & playback transitions | **PASS** *(acoustic NOT TESTED)* | Gapless, crossfade curves, rate-switch drain, decoder error recovery, state persistence. |
| 15 | Audio settings | **PASS** *(hw NOT TESTED)* | Complete `AudioSettingsReset`, migrations, per-device profiles (`"effects_"` includes Musical Balance), selectable output backend popup gated by `OutputBackendSupport`. |
| 16 | Android device compatibility | **NOT TESTED** | `minSdk 29` (Android 10) – `targetSdk 37`. Requires physical OEM/SoC matrix testing. |
| 17 | Native C/C++ engine quality | **PASS** | Zero hot-path allocations (`RealtimeAllocationContractTest`), seqlock `eqSeq`, NEON `float64x2_t`, denormal flush (`<1e-20`), refcounted teardown. No ASan/UBSan CI job yet. |
| 18 | CPU, memory & battery | **NOT TESTED** | Structural bypasses exist; on-device profiling required. |
| 19 | Audio testing & validation | **PASS** *(hw NOT TESTED)* | **612 JVM unit tests** (129 suites, 0 failures), `SignalTest` on-device toolkit, `DeviceTestingFragment`. Missing: corrupt-file fuzzing, physical loopback tests. |
| 20 | Security & reliability | **PASS** *(2 PARTIAL)* | Bounds checks, caps (`MAX_ID3_BYTES`, `MAX_COMM_CHUNK_SIZE`, `kDspMaxEqBands`), minimal permissions, read-only playback paths. No automated CVE scan in CI. |
