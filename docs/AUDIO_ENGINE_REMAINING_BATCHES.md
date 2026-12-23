# Audio Engine matrix: corrected status and build batches

This file checks the "Audio Engine, Decoding & Hi-Res Output" matrix against the code on
`feature/phase1-output-engine` (12th pass, 2026-12-23) and lists, for each item not done yet,
how it will be built.

Legend: ✅ in the app before this work · 🟡 written and built (2026-12-23), not phone-tested ·
⚠️ partial · ❌ not started · ⛔ not possible as asked (see the reason and the alternative).

Nothing in this branch has been compiled: there is no Android SDK/NDK on the machine used.
"Written" means the code exists and its pure logic passes JVM unit tests where it has any.

## Corrected status

| Feature | Matrix said | Actual | Evidence |
| --- | --- | --- | --- |
| Core pipeline | ✅ | ✅ | Media3 1.11.1, `MadMaxAudioSink.kt`, `SharedAudioMixer.kt`, native DSP |
| MP3/AAC/FLAC/Opus/Vorbis/WAV/AIFF/ALAC | ✅ | ✅ | Media3 + `AiffExtractor.kt` + FFmpeg decoder |
| MKA scan | 🟡 | 🟡 | `AudioScanner.kt` (`mka`) |
| APE / WMA / TAK playback | ❌ "critical bug" | 🟡 **out of date** | FFmpeg demuxer (`ffmpeg_demux.cpp`, `FfmpegDemuxer.kt`, `FfmpegExtractor.kt`), registered in `AppExtractorsFactory`; built by `scripts/build-ffmpeg-android.sh` and CI. Built into both debug APKs on 2026-12-23, not yet played on a phone |
| WavPack / Musepack / TTA | ❌ | 🟡 **out of date** | Same demuxer; `wv`, `mpc`, `mp+`, `mpp`, `tta` scanned (`FfmpegFormats.kt`) |
| DSD (DSF/DFF) | 🟡 PCM + DoP written | 🟡 PCM + DoP written | 13th pass: PCM at 176.4/88.2 kHz via `DsdPcmDecimator`; DoP via `DsdDopExtractor` + mixer guard. Native DSD ❌. Built, not device-tested |
| Tracker formats | ❌ | ❌ | batch D |
| Gapless rate switch | 🟡 | 🟡 | `SharedAudioMixer.kt` |
| Follow track rate, allowed rates, base-rate | 🟡 | 🟡 | `SampleRatePolicy.kt` (now shown from `SettingsAudioEnginePanel.kt`) |
| Auto-Configure audio | 🟡 | 🟡 | `AudioAutoConfig.kt`, `AudioAutoConfigurator.kt` |
| Bit-perfect | 🟡 | 🟡 | `BitPerfectController.kt` |
| OutputDriver abstraction | ❌ | ❌ | batch B (after the first successful build) |
| Per-output sample format | ⚠️/🟡 | ⚠️/🟡 | batch A2 |
| USB Exclusive in release builds | ⚠️ | 🟡 **done (12th pass)** | Debug-only gate removed in `SettingsAudioEnginePanel.kt`; labelled experimental |
| USB warm-up / release on pause / USB 1.1 / restore volume | ❌ | ❌ | batch A3 |
| 64-bit pipeline | ❌ | ❌ | batch E |
| DSD remastering (PCM → DSD) | 🟡 written | 🟡 written | 14th pass: DSD64/DSD128 as DoP over the USB driver (`DsdRemaster.kt`). No 48 kHz-family DSD, no gain setting. Built, not device-tested |
| Resampler choice (SoXR / SWR) | ⚠️ | ⚠️ | batch A4 |
| Dither types | ❌ | 🟡 **done (12th pass)** | `core/dsp/Dither.kt` (4 tests), native `applyDither` in `dsp-engine.cpp`, Settings > Audio > Dither Type |
| BT codec control | ⚠️ | ⚠️ / ⛔ | No public API; see batch F |
| Chromecast | 🚫 | ⛔ | Licence conflict; see batch F |

### Fixed along the way (12th pass)

`PcmUtils.writeFloat` wrote 16/24-bit samples with a scale of 32767 / 8388607 while
`readFloat`, the USB path and `PcmQuantizer` use 32768 / 8388608. Every integer sample that
went through the DSP, karaoke, downmix, night-mode or fade processors lost ~0.0003 dB and
codes above half scale came out one step low, so the chain was not bit-transparent. Now both
directions use 2^15 / 2^23.

## Dither types (12th pass, written)

| Type | What it does |
| --- | --- |
| Rectangular | ±0.5 LSB uniform noise |
| Triangular (default) | ±1 LSB triangular noise (what MadMax had before) |
| Triangular (high-pass) | Triangular noise with less low-frequency content |
| Noise shaped (Lipshitz) | 5-tap error feedback, Lipshitz, Vanderkooy & Wannamaker, JAES 1991 |
| Noise shaped (F-weighted) | 9-tap error feedback, Wannamaker, JAES 1992 |

The dither stage now also quantizes (the output lies exactly on the 16/24-bit grid), which
noise shaping needs. Shaped types fall back to triangular above 50 kHz, where their filters
(designed for 44.1/48 kHz) do not fit. In the unit test both shaped types cut the 1.5–5 kHz
noise of a quiet 1 kHz tone to under half of plain triangular dither.

Not included: Poweramp's "Shibata" curves. Those are per-rate tables from SoX; MadMax uses
the published coefficient sets above instead of copying them.

## 15th pass: full matrix recheck

The wider "UPDATED vs NOT UPDATED" matrix (audio, Audio Info, library, general/UI) was rechecked in
`docs/MATRIX_RECHECK_15TH_PASS.md`. Audio items written there: settings rows for 13 hidden settings,
crossfade curve in the mixer, manual-skip crossfade length, decode buffer, silence between tracks,
bass/treble Q, EQ labels / auto-save / reset presets, resume and pause options, headset extras,
USB negotiated format, DSP/output scores and padded bit-depth detection, custom volume-key steps.
It also found that the DVC/fade/ducking stage and the manual audio-focus controller had never been
connected; both are now wired (see the matrix file, section 2). Still open from that
matrix on the audio side: spectrogram, smooth EQ near max volume, per-output DVC.

## Remaining batches

Order matters: batch A works without a build; batches B–E need the build to work first so
each step can be checked on a phone.

### A. Output options (next)

| # | Item | Plan | Files |
| --- | --- | --- | --- |
| A2 | Per-output sample format | Setting per output category (speaker, wired, Bluetooth, USB): Auto / 16 / 24 / 32-bit / Float. The sink asks the device for supported encodings and falls back to the nearest one. Dither follows the chosen word length | `MadMaxAudioSink.kt`, `OutputProfileManager.kt`, `AudioPreferences.kt`, `SettingsAudioEnginePanel.kt` |
| A3 | USB quirks | Warm-up (send N ms of silence before the first track), Release on pause (close the USB stream after X seconds paused), Force USB 1.1 (full-speed alt-settings only), Restore DAC hardware volume on release (read UAC feature unit volume at open, write back at close) | `engine/src/main/jni/usb_driver/*`, `UsbDacManager.kt`, `UsbDacDriver.kt` |
| A4 | Resampler choice | Add FFmpeg `libswresample` (LGPL, already built with FFmpeg) as a second resampler with its own cutoff/filter-size options; keep MadMax's windowed sinc as default. SoXR (LGPL) after that, as a separate native library | `scripts/build-ffmpeg-android.sh`, new `engine/src/main/jni/resampler_swr/`, `ResamplerChooser.kt` |

### B. OutputDriver abstraction

Split `MadMaxAudioSink.kt` (1,264 lines) into an `OutputDriver` interface with
`AudioTrackDriver`, `AAudioDriver`, `OboeDriver` and `UsbExclusiveDriver`. Pure refactor; do
it only once the app builds, and compare Audio Info before/after on each output.

### C. DSD

1. **C1 DSD playback — 🟡 written (13th pass), built, not device-tested.**
   - PCM: the FFmpeg build already had the `dsd_*` decoders. `FfmpegExtractor` now runs their
     DSD rate / 8 output through `DsdPcmDecimator` (Kaiser-windowed low-pass, 16 taps per factor)
     to 176.4 or 88.2 kHz, and the native demuxer accepts DSD codecs up to 2.8224 MHz, so
     DSD256/512 play.
   - DoP: `DsdDopExtractor` (no FFmpeg needed) reads DSF/DFF with `DopStreamReader` and packs
     with `DopPacker` into 24-bit PCM at DSD rate / 16. `DopRoutePolicy` lets it claim a file
     only with the USB driver, Bit-Perfect, 24/32-bit USB and no sample-changing feature;
     `SharedAudioMixer.guardDop` re-checks every DoP block (found by `DopDetector`) against the
     format the DAC really negotiated and outputs silence instead of noise when it fails.
   - Still open: native DSD over USB (vendor-specific formats); DSD512 DoP (1.4 MHz PCM,
     past the 768 kHz limit).
2. **C2 DSD remastering — 🟡 written (14th pass), built, not device-tested.**
   - `engine/dsd/DsdRemaster.kt`: linear ×16 upsampling, then a 5th-order 1-bit sigma-delta
     modulator (error-feedback form). The NTF has five zeros spread over 0–20 kHz, and Butterworth
     poles set for a peak gain of 1.5. It was designed and simulated in Python: 120 dB SNR in
     0–20 kHz at half scale, stable up to 55 % modulation. Input is ×0.5 (SACD 0 dB reference)
     and clamped, with a runaway reset. The output is packed as DoP, one DoP frame per PCM frame.
   - Wiring:
     - `OutputPolicy.resolveRate` opens the USB DAC at 176.4 kHz (DSD64) or 352.8 kHz (DSD128),
       so the mixer resamples every track to it.
     - `MadMaxAudioSink.UsbNativeSink` remasters after the DSP, so EQ and effects still apply,
       and lets blocks that are already DoP through untouched.
     - `DopRoute.shouldRemaster` checks the DAC's negotiated rate and bits on every block.
   - Still open:
     - 48 kHz-family DSD (DSD64 at 3.072 MHz) and a remastering gain setting.
     - A native (C++) modulator if the Kotlin one costs too much battery.
     - A flush or seek briefly sends PCM silence (the ring buffer's zeros), which some DACs answer
       with a click while they switch out of DSD mode.

### D. Tracker formats (MOD/S3M/XM/IT)

Build `libopenmpt` (BSD licence) for the 4 Android ABIs next to FFmpeg, add a Media3
extractor that renders it to PCM, scan `mod`, `s3m`, `xm`, `it`, `mptm`.

### E. 64-bit processing

Move the EQ/tone biquads and the resampler accumulators to `double` sample processing
(the coefficients already are), keep 32-bit float between stages. Check CPU cost on a
low-end phone before making it the default.

### F. Not possible as asked

- **Bluetooth codec control.** Android has no public API for apps to change the Bluetooth
  codec or its sample rate (`BluetoothA2dp.setCodecConfigPreference` is a system API that
  needs a permission normal apps cannot get). What MadMax can do: keep showing the active
  codec (already done), add a button that opens Developer options where the user can
  change it, and optionally try the hidden method by reflection, clearly marked as
  "may not work" — newer Android versions block it.
- **Chromecast.** Casting needs Google's Cast SDK, which is closed source. MadMax is
  AGPL-licensed (inherited from Felicity), and shipping a closed library with it breaks the
  licence terms and builds without Google Play Services. Open alternative: a DLNA/UPnP
  output (open protocols, works with many smart speakers and TVs). Plan it as its own
  feature if wanted.
