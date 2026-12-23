# Poweramp vs MadMax: feature-by-feature, with file names

Checked against the code on branch `feature/phase1-output-engine` on 2026-12-23. Every MadMax claim
names the file it comes from. Paths are shortened: `engine/…` means
`engine/src/main/java/com/madmax/player/engine/…`, `music/…` means
`music/src/main/java/com/madmax/player/…`, `jni/…` means `engine/src/main/jni/…`.

**Status labels**
- ✅ **Have**: in the original code, used by the app today.
- 🟡 **Built, not phone-tested**: added in this branch; compiles with Gradle and its unit tests pass
  (2026-12-23), but it has not been tried on a phone yet.
- ⚠️ **Partial / hidden**: exists but limited, or switched off for users.
- ❌ **Missing**.

Poweramp's own capabilities also depend on the Android version, phone and DAC. No app can promise
768 kHz or bit-perfect output on every device.

---

## Summary

| # | Feature | Poweramp | MadMax today | Verdict |
|---|---|---|---|---|
| 1 | Output drivers | AudioTrack, OpenSL, AAudio, Hi-Res, USB, Chromecast | ✅ AudioTrack, AAudio, Oboe, USB | Close. No Chromecast. |
| 2 | Automatic sample rate | Yes | 🟡 Follow Track, now also between gapless tracks | Needs device test |
| 3 | 24/32-bit output | 16/24/32/float | 🟡 USB: 16/24/32/Auto, exact conversion; ⚠️ AudioTrack: float32 or 16-bit | Integer 24/32 missing on AudioTrack |
| 4 | Bit-perfect | Yes, on supported paths | 🟡 Android 14 USB mixer + USB exclusive route | Needs device test |
| 5 | USB DAC exclusive | Yes | ⚠️ Full driver exists, **toggle hidden in release builds** | Biggest quick win |
| 6 | Native DSD / DoP | Yes | 🟡 DoP packer + DSF/DFF readers tested, not connected to playback | Needs a DSD DAC to finish |
| 7 | Formats (FLAC/ALAC/APE/Opus…) | Yes | ✅ MediaCodec + FFmpeg | Equal in principle, not audited |
| 8 | ReplayGain | Track/album/R128, preamp | ✅ track/album + 🟡 preamp, untagged, clip guard, R128 tags | Close (needs rescan) |
| 9 | Gapless | Yes | ✅ gapless + crossfade | Equal |
| 10 | Parametric EQ | Yes | ✅ up to 64 bands, 7 shapes, L/R | Equal |
| 11 | AutoEQ | Built-in database | ✅ file import | No built-in database |
| 12 | Advanced DSP | Yes | ✅ ~17 native effects | Equal or more effects; fewer dither modes |
| 13 | Resampling | SoX/SWR | ✅ own sinc, 16–128 taps | No SoXR option |
| 14 | Audio Info | Advanced | ✅ detailed + 🟡 chain, score | Close |
| 15 | LUFS / True Peak | Yes | ✅ DR/spectrum + 🟡 R128, true peak | Close (EBU-tested) |
| 16 | Per-device profiles | Full output settings | 🟡 EQ + sample rate, bit-perfect, USB bit depth | No per-device driver/buffer yet |
| 17 | Settings organisation | Deep tree | ⚠️ one screen in 8 sections | No sub-screens |

Count over the 17 rows: **9 equal or near-equal** (1, 7, 8, 9, 10, 12, 13, 14, 15), **8 written or
partial and awaiting a device test** (2, 3, 4, 5, 6, 11, 16, 17), **none missing outright**.
"Written" is not "working": nothing on this branch has been built or played on a phone yet.

## Second pass (2026-12-23): what changed, file by file

| Problem | Fix | Files |
|---|---|---|
| Follow Track only worked for the first track, after a skip or after a seek: the mixer never reopened the output while audio flowed, so gapless tracks at another rate were resampled | Play out the old track, then reopen at the new rate (pref "Switch Rate Between Tracks", on by default; never during a crossfade) | `engine/audio/SharedAudioMixer.kt`, `preferences/…/AudioPreferences.kt` (`gapless_rate_switch`) |
| USB DAC got 16-bit whenever Hi-Res Output was off, even for 24-bit tracks | USB bit depth from pref "USB DAC Bit Depth" (Auto = deepest); mixer always sends float to USB | `engine/audio/MadMaxAudioSink.kt` (`usbRequestBitDepth`), `SharedAudioMixer.kt` (`wantFloat`), `AudioPreferences.kt` (`usb_bit_depth`) |
| USB float→integer conversion was off by one step on most samples, so USB was never bit-perfect | Exact `round(x·2^(N−1))` with clamping, mirrored and tested in Kotlin | `jni/usb_driver/usb_iso_stream.cpp` (`convertAndPack`), `engine/output/PcmQuantizer.kt`, `PcmQuantizerTest.kt` |
| Negotiator could pick a 16-bit alt-setting over 24-bit when the asked depth was missing, or the wrong rate over the right one | Rank deeper formats first; rate match now outweighs bit-depth mismatch | `jni/usb_driver/uac_negotiator.cpp` (`score_alt_setting`) |
| Bit-perfect never engaged on the USB exclusive route | Engages there: unity gain, no soft clip, DSP bypassed; reconfigures when a DAC is plugged in or out | `engine/output/OutputPolicy.kt` |
| 16-bit bit-perfect write path pushed the whole buffer (no limit set) | Sets the limit | `SharedAudioMixer.kt` (`writeOutput`) |
| Opus R128 gain tags ignored | Converted to ReplayGain at scan time (rescan needed) | `repository/src/main/jni/taglib_jni.cpp` |
| No DSD-over-PCM | DoP packer and DSF/DFF readers, tested; not connected to playback until tried on a DSD DAC | `engine/dsd/DopPacker.kt`, `engine/dsd/DsdFormat.kt`, `DsdTest.kt` |
| Profiles kept only EQ | Profiles also keep sample rate, base-rate, bit-perfect, rate switching, USB bit depth | `preferences/…/OutputProfilePreferences.kt` |
| Settings | New "Sample Rate & Bit-Perfect" section, two new controls | `music/extensions/fragments/BasePreferenceFragment.kt`, `shared/src/main/res/values/strings_audio_engine.xml` |

---

## 1. Output drivers — ✅ close

- **MadMax has:** four output routes chosen in one sink.
  - `engine/audio/MadMaxAudioSink.kt`: `enum class SinkType { DEFAULT, AAUDIO, OBOE, USB }` (line 643), route creation (`createSink`, ~line 1073).
  - AudioTrack: Media3 `DefaultAudioSink`, wrapped by `DefaultSinkWrapper` in the same file.
  - AAudio: `jni/aaudio/aaudio-player.cpp`, `engine/processors/AAudioOutputProcessor.kt`.
  - Oboe: `jni/oboe/oboe-player.cpp`, `engine/processors/OboeOutputProcessor.kt`.
  - USB: see §5.
  - Setting: "Output Sink" popup in `music/extensions/fragments/BasePreferenceFragment.kt` (`sinkPopup`).
- **Missing:** Chromecast output; a common `OutputDriver` interface (plan P1.1). OpenSL is obsolete on modern Android, so it isn't worth adding.

## 2. Automatic sample rate — 🟡 written

- **Before this branch:** the mixer opened the output at the **first** track's rate and resampled every later track (`engine/audio/SharedAudioMixer.kt`; `setTargetSampleRate` was never called).
- **Now:**
  - `engine/output/SampleRatePolicy.kt`: Follow Track, fixed rate, allowed rates, base-rate (44.1/48 family) scaling. 11 tests pass (`engine/src/test/…/output/SampleRatePolicyTest.kt`).
  - `engine/output/OutputPolicy.kt`, called from `SharedAudioMixer.hardwareRateFor()` when the output opens.
  - `engine/output/AudioCapabilityProbe.kt` reads what each device supports.
  - Prefs in `preferences/…/AudioPreferences.kt`: `output_sample_rate`, `allowed_sample_rates`, `prefer_base_rate`.
- **USB route:** already follows the track rate (`MadMaxAudioSink.kt` ~line 1113, `driver.negotiateFormat(sr, bitDepth, ch)`).
- **Missing:** allowed-rates picker in settings; a short fade when the rate changes between gapless tracks.

## 3. 24/32-bit output — ⚠️ partial

- **AudioTrack/AAudio/Oboe:** `SharedAudioMixer.configureHardware()` writes **Float32** when Hi-Res Output is on, otherwise **16-bit** with soft clipping. Float32 keeps full precision, but there is no `PCM_24BIT_PACKED` / `PCM_32BIT` integer output.
- **USB:** `engine/usb/UsbDacDriver.kt` `negotiateFormat(sampleRate, bitDepth, channels)` asks the DAC for 16/24/32-bit; alt-setting scoring in `jni/usb_driver/uac_negotiator.cpp`.
- **Missing:** integer 24/32 output with dither on the AudioTrack path (plan P1.4).

## 4. Bit-perfect — 🟡 written

- `engine/output/BitPerfectController.kt`: Android 14+ `setPreferredMixerAttributes(… MIXER_BEHAVIOR_BIT_PERFECT)` for USB devices; cleared on stop.
- While active: whole DSP bypassed (`engine/processors/NativeDspAudioProcessor.kt` `isBypassedForBitPerfect`), unity gain and no soft clip in `SharedAudioMixer.kt`.
- Setting "Bit-Perfect (USB)", Android 14+ only, in `BasePreferenceFragment.kt`; status shown in Audio Info.
- **Limits:**
  - Only engages if the DAC offers the exact format the mixer writes (float or 16-bit), which ties it to §3.
  - The USB exclusive route still runs the DSP (`MadMaxAudioSink.kt` lines 249, 403, 544 call `nativeDsp.processInPlace`), so it is bit-perfect only when every effect is off.
  - Not yet confirmed with `adb shell dumpsys media.audio_flinger`.

## 5. USB DAC exclusive — ⚠️ built but hidden

- **Driver (libusb, bypasses Android's mixer):**
  - `jni/usb_driver/madmax_usb_dac.cpp`, `madmax_usb_dac.h`
  - `uac_parser.cpp` (USB Audio Class descriptors), `uac_negotiator.cpp` (alt-setting choice)
  - `usb_iso_stream.cpp` (isochronous streaming), `usb_ring_buffer.h`
  - Kotlin: `engine/usb/UsbDacDriver.kt`, `UsbDacManager.kt`, `UsbDacReceiver.kt`
  - Hardware volume control included.
- **The catch:** the on/off control is added only in debug builds:
  `BasePreferenceFragment.kt:1464` `if (BuildConfig.DEBUG) { preferences.add(usbDacControl) }`.
  Release users never see it.
- **Missing:** per-DAC quirks table, release the DAC while paused, DSD (§6). Must be tested on real DACs before un-hiding.

## 6. Native DSD / DoP — ❌ missing

- DSD files are recognised: the scanner accepts `dsf`/`dsd` (`music/viewmodels/panels/PathPickerViewModel.kt:33`, `repository/…/constants/FileConstants.kt`).
- They are decoded **to PCM** by the FFmpeg extension, if its build includes the DSD decoders; this is not audited.
- **Missing:** raw DSD extractors (DSF/DFF), DoP packer, native DSD over USB (plan P2 + P3). Needs a DSD-capable DAC to test.

## 7. Formats — ✅ broad, not audited

- Decoders: Android MediaCodec, or FFmpeg `org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1` (`engine/build.gradle:44`), switchable, with software fallback.
- Extra extractor: `engine/extractors/AiffExtractor.kt`, registered in `engine/factories/AppExtractorsFactory.kt`.
- Scanned extensions: mp3, flac, ogg, opus, wav, aac, m4a, m4b, wma, ape, tak, alac, aiff/aif/aifc, dsf, dsd, mka, webm, 3gp, amr, mid/midi, xm, mod, s3m, it (`PathPickerViewModel.kt:33`).
- **Missing:** a check of which codecs the FFmpeg AAR really contains (tracker formats and TAK are likely unsupported); CUE sheets.

## 8. ReplayGain — ✅ + 🟡

- ✅ Tags read during scanning: `repository/src/main/jni/taglib_jni.cpp` (`REPLAYGAIN_TRACK/ALBUM_GAIN/PEAK`).
- ✅ Track/album mode and on/off: `preferences/…/EqualizerPreferences.kt`; applied per track in `engine/services/MadMaxPlayerService.kt` (`resolveReplayGainLinear`) and `engine/managers/CrossfadePlayerManager.kt`.
- 🟡 `engine/audio/ReplayGainCalculator.kt`: preamp, gain for untagged files, peak protection, R128 conversion. 11 tests pass. Three new settings.
- **Missing:** reading `R128_TRACK/ALBUM_GAIN` and Opus output gain (needs a database column and a `taglib_jni.cpp` change).

## 9. Gapless — ✅ equal

- Gapless switch: `MadMaxPlayerService.configureGaplessPlayback()` (Media3 gapless with encoder delay/padding).
- Crossfade: `engine/managers/CrossfadePlayerManager.kt`, two players mixed in `engine/audio/SharedAudioMixer.kt` through `engine/audio/VirtualAudioSink.kt`.
- Silence trimming and fades: `engine/processors/SilenceTrimmingProcessor.kt`, `VolumeFadeProcessor.kt`.
- **Missing:** warning/fade when gapless tracks change sample rate.

## 10. Parametric EQ — ✅ equal

- Up to 64 bands (`kDspMaxEqBands` in `jni/dsp/dsp-engine.h`); shapes peak, low/high shelf, low/high pass, band pass, notch; per band left/right/both (`shared/…/models/ParsedBand.kt`, `kPeqType*` / `kPeqChannel*`).
- Managed in `engine/managers/EqualizerManager.kt`, applied by `NativeDspAudioProcessor.setPeqBands()`.
- Plus a 10-band graphic EQ with preamp.

## 11. AutoEQ — ✅ import, no database

- `shared/…/utils/PEQFileParser.kt` reads AutoEq `ParametricEQ.txt`, Equalizer APO `GraphicEQ`, JSON and CSV.
- UI: `music/dialogs/player/ImportEqualizerPreset.kt`, `music/ui/subpanels/EqualizerPresets.kt`.
- **Missing:** a bundled headphone database (AutoEq's data is MIT-licensed, so it can be shipped) and suggesting a preset per Bluetooth/USB device.

## 12. Advanced DSP — ✅ equal or more

- Native engine `jni/dsp/dsp-engine.cpp` (2,776 lines), double-precision coefficients:
  - 10-band EQ, PEQ, bass, treble, preamp, balance, stereo width
  - tape saturation, reverb, crossfeed, limiter, loudness, clarity, spatial, leveler, mono
  - dither (on/off), level meters
- Kotlin processors in `engine/processors/`: `KaraokeProcessor.kt` (vocal removal), `NightModeProcessor.kt` (compressor), `DownmixProcessor.kt`.
- Speed/pitch through Media3 `PlaybackParameters` (0.5–2.0×).
- **Missing:** dither types / noise shaping, optional 64-bit path, 3.0× speed.

## 13. Resampling — ✅ good, no SoXR

- Own windowed-sinc resampler, 16/32/64/128 taps, cutoff 0.80–0.995: `jni/resampler/native_resampler.cpp`, `native_resampler_jni.cpp`, `engine/audio/NativeResampler.kt`.
- Settings "Resampler Quality" and "Cutoff" in `BasePreferenceFragment.kt`.
- **Missing:** optional SoXR "very high" mode (LGPL, can be added).

## 14. Audio Info — ✅ + 🟡

- ✅ `engine/model/AudioPipelineSnapshot.kt` + `music/dialogs/app/AudioPipelineDialog.kt` (layout `music/src/main/res/layout/dialog_audio_state_snapshot.xml`): format, bit depth, rate, bitrate, decoder, resampler, DSP format, EQ, buffers, latency, ReplayGain, output mode, device, Bluetooth codec (`engine/utils/BluetoothCodecReader.kt`), live signal meters.
- 🟡 Added: one-line chain + fidelity score (`engine/model/FidelityScore.kt`, 6 tests), rate decision, bit-perfect status, Output Detection Log (`engine/output/AudioCapabilityProbe.kt`). DSP effect list from `NativeDspAudioProcessor.activeEffectNames()`.
- **Missing:** separate DSP vs output latency.

## 15. LUFS / True Peak — ✅ + 🟡

- ✅ `music/analysis/AudioAnalyzer.kt`: sample peak, RMS, DC offset, DR value, clipping, FFT spectrum (`Fft.kt`), bandwidth, transcode / fake hi-res verdict.
- 🟡 Added:
  - `music/analysis/LoudnessMeter.kt`: integrated LUFS, LRA, max momentary/short-term (ITU-R BS.1770 / EBU R128)
  - `TruePeakMeter.kt`: dBTP, 4× oversampling
  - `StereoMeter.kt`: correlation, side/mid, mono/inverted channels, leading/trailing silence
  - PLR, suggested ReplayGain, "likely upsampled from"
  - 13 tests pass, including the official EBU Tech 3341 / 3342 cases.
- **Missing:** spectrogram view, band energy, "16-bit padded to 24" check.

## 16. Per-device profiles — ⚠️ EQ only

- `engine/managers/OutputProfileManager.kt`, `preferences/…/OutputProfilePreferences.kt`: separate EQ for speaker, wired, Bluetooth, USB; switches automatically.
- **Missing:** per-device driver, sample rate, format, bit-perfect, buffer, "no EQ" (plan P1.6).

## 17. Settings organisation — ⚠️ flat

- All engine options are one long list built in `BasePreferenceFragment.createEnginePanel()`, shown by `music/ui/preferences/main/AudioEngine.kt`.
- **Missing:** sub-screens (Output devices, Bit-perfect, ReplayGain, Resampler & dither…) (plan P6).

---

## MadMax features beyond the comparison table

Each item ships in the code today:
- **Local server mode:** stream your library to other devices over Wi-Fi: `music/server/MusicHttpServer.kt`, `ServerModeService.kt`.
- **Lyrics tools:** LRC editor (`music/ui/subpanels/LrcEditor.kt`), lyrics search/download (`LyricsSearch.kt`), word-by-word LRC.
- **Tag editing:** `music/ui/subpanels/MetadataEditor.kt`, online lookup `MetadataSearch.kt`; tags written by `repository/src/main/jni/taglib_jni.cpp`.
- **Milkdrop visualizer** (`milkdrop/` module) and a native FFT visualizer.
- **Karaoke (vocal removal)** and **night mode** processors.
- **Multiple queues, bookmarks, playlists (m3u/pls/wpl).**
- **Open source (AGPL-3.0):** every part above can be changed.

## What closes the gap fastest

1. **Build and test this branch on a phone** (sample rate, bit-perfect, Audio Info, analysis). Most 🟡 rows become ✅.
2. **Test the USB driver on 2–3 DACs, then remove the `BuildConfig.DEBUG` gate** (`BasePreferenceFragment.kt:1464`). This is the largest feature already written but hidden.
3. **Integer 24/32-bit output** (plan P1.4). This also lets bit-perfect engage on more DACs.
4. **Skip the DSP on the USB route when bit-perfect is on** (`MadMaxAudioSink.kt` lines 249/403/544).
5. Then: R128 tags, per-device profiles, settings sub-screens, DSD/DoP, SoXR.

Full step list with files: [AUDIO-ENGINE-UPGRADE-PLAN.md](AUDIO-ENGINE-UPGRADE-PLAN.md).
