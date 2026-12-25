# MadMax backend: what each audio function is, where its code is, and what is left (2026-12-25)

Every row of the "Poweramp vs MadMax backend" table, with MadMax's real files. MadMax's processing is
its own code, written from public sources (RBJ Audio EQ Cookbook, SoX/SoXR, FFmpeg, the USB Audio Class
specs). No Poweramp code, strings, `.so` files or assets are used.

Status words: **built** = compiled and unit-tested on the PC; **code only** = written, not built yet;
nothing here is phone-tested until `DEVICE_TESTING_CHECKLIST.md` is ticked on a phone.

Short paths: `jni/` = `engine/src/main/jni/`, `eng/` = `engine/src/main/java/com/madmax/player/engine/`,
`core/` = `core/src/main/java/com/madmax/player/core/`, `prefs/` = `preferences/src/main/java/com/madmax/player/preferences/`.

| # | Function | MadMax files | Done | Still open |
|---|---|---|---|---|
| 1 | Playback engine | `eng/audio/MadMaxAudioSink.kt` (the chain), `eng/audio/SharedAudioMixer.kt`, `eng/managers/AudioPipelineManager.kt`, `eng/managers/MediaPlaybackManager.kt`, outputs `jni/aaudio/aaudio-player.cpp`, `jni/oboe/oboe-player.cpp`, `eng/processors/AAudioOutputProcessor.kt`, `eng/processors/OboeOutputProcessor.kt`, USB `jni/usb_driver/*` | Own sink: volume → DSP → night mode → limiter/dither → peak guard → output, on AudioTrack, AAudio, Oboe, OpenSL ES or MadMax's USB driver (Batches A, D, E) | Media3 still feeds the sink (decoding, gapless, queue); phone tests |
| 2 | Decoding | `eng/factories/AppExtractorsFactory.kt`, `eng/factories/FfmpegExtractor.kt`, `eng/ffmpeg/FfmpegDemuxer.kt`, `jni/ffmpeg_demux/ffmpeg_demux.cpp`, `docs/CODEC_SUPPORT_MATRIX.md` | Android MediaCodec plus FFmpeg extractor/decoder; DSF/DFF readers in `eng/dsd/` | Decoder selection and fallback order not re-audited in this pass |
| 3 | 64-bit processing | `jni/dsp/dsp-engine.cpp` (`runEqToneFloat64`, NEON `float64x2_t`), switch `DspProcessor.setFloat64` | Every biquad computes in double; optional Float64 mode runs the whole EQ + bass/treble cascade in 64-bit and rounds once (Batch F) | The other stages (effects, limiter, resampler I/O) stay 32-bit float |
| 4 | Equalizer | `jni/dsp/dsp-engine.cpp` (RBJ peaking/shelf/pass designs, up to 64 PEQ bands), `eng/processors/DspProcessor.kt`, `eng/managers/EqualizerManager.kt`, `prefs/EqualizerPreferences.kt`, `core/dsp/EqHeadroom.kt` | Graphic and parametric modes; coefficient smoothing (30 % per block, no clicks); auto headroom; on-phone check: +6 dB at 1 kHz by sine and sweep (Batch I). **Today:** that check now lets the smoothing settle first, so it measures the EQ, not the glide | Phone run of the Signal test |
| 5 | Bass and treble | `jni/dsp/dsp-engine.cpp` (`computeLowShelf`, `computeHighShelf`, `nativeDspSetToneFrequencies` 20–1000 Hz / 1–16 kHz, `nativeDspSetToneQ` 0.3–4), `DspProcessor.setToneFrequencies/setToneQ/setBassAndTreble` | Separate shelves with frequency and Q, outside the EQ switch. **Today (code only):** `core/signal/ShelfReference.kt` (textbook RBJ shelf) + `ShelfReferenceTest`; the Signal test compares the real shelves with it at ½×, 1× and 2× the corner, Q 0.707 and 2, limit 0.1 dB | Build, then phone run |
| 6 | Resampling | `jni/resampler/native_resampler.cpp` (windowed sinc), `soxr_resampler.cpp`, `swr_resampler.cpp`, `resampler_factory.cpp`, `eng/audio/NativeResampler.kt`, `eng/output/SampleRatePolicy.kt` | Three engines, quality settings, per-output rate policy (Batch B); on-phone THD+N, alias and passband checks (Batch I) | SoX/SWR `convert` can grow a buffer on the audio thread when a block grows |
| 7 | Dither | `jni/output/dither.h` (TPDF, Lipshitz, F-weighted, SoX E-weighted/Shibata filters, LGPL credit), `core/dsp/Dither.kt`, `core/output/OutputDither.kt`, `eng/output/OutputDitherSetting.kt`, `eng/output/PcmQuantizer.kt` | Dither at the real output depth, never on 32-bit, DoP or bit-perfect (Batch F); PC tests for levels and shaping (Batch I). **Today (code only):** on-phone check that Shibata really moves noise up (≥ 10 dB more at 17–20 kHz than 2–5 kHz) and stays on the 16-bit grid | AudioTrack route: Android converts float itself, MadMax can't dither it |
| 8 | ReplayGain | `eng/audio/ReplayGainCalculator.kt`, `ReplayGainRamp.kt`, `TrackGain.kt`, tags in `repository/src/main/jni/taglib_jni.cpp` | Track/album/off, preamp, untagged fallback, peak protection, gain applied at the right track (Batch C); Opus/EBU R128 tags converted (−23 → −18 LUFS, +5 dB) | iTunes `iTunNORM` and ID3 `RVA2` tags are not read |
| 9 | DVC | `eng/managers/PlaybackVolumeManager.kt`, `eng/processors/VolumeFadeProcessor.kt`, `core/dsp/EqHeadroom.kt` | Volume in the DSP at full system volume, EQ headroom folded into it (Batch C). Volume Leveler now ignores the volume stage (commit 37418fd) | Phone listening test of the leveler fix |
| 10 | Bit-perfect | `eng/output/BitPerfectController.kt`, `BitPerfectRules.kt`, `OutputPolicy.kt`, `jni/usb_driver/uac_negotiator.cpp`, `uac_parser.cpp`, `madmax_usb_dac.cpp`, `eng/usb/UsbDacDriver.kt` | Android 14+ mixer attributes and MadMax's USB driver; every DSP stage is bypassed; rules say why it can't be bit-perfect (Batch D) | USB volume doesn't read the DAC's GET_MIN/GET_RES; USB latency is a 50 ms estimate |
| 11 | DSD | `eng/dsd/*` (`DsdBitDecoder`, `DsdPcmDecimator`, `DsdFilterDesign`, `DopPacker`, `DopRoute`, `DopRoutePolicy`, `DsdRemaster`, `NativeDsdPacker`) | DSF/DFF to PCM with a designed filter, DoP to USB DACs, native DSD where the DAC allows, PCM → DSD remastering (Batch G) | Phone tests with a DoP DAC |

## The features in Poweramp's own list, and MadMax's version

| Feature | MadMax files | Notes |
|---|---|---|
| Stereo expand (width), mono, balance, channel swap, crossfeed | `jni/dsp/dsp-engine.cpp`, `DspProcessor.setStereoWidth/setBalance/setMonoOutput/setChannelSwap/setCrossfeed` | M/S width 0–2, 20 ms glides |
| Tempo / speed | `eng/audio/SpeedStage.kt` | Last stage of the chain |
| Reverb | `jni/dsp/dsp-engine.cpp` (`initReverb`), Effects tab `EffectsTabRows.kt` | |
| Five effects + Volume Leveler | `jni/dsp/dsp-engine.cpp` (`applyLeveler` etc.), `eng/managers/EffectsManager.kt`, `prefs/EffectsPreferences.kt` | Clarity, Reverb, Spatial Audio, Volume Leveler, Bass Enhance |
| System MusicFX | `eng/effects/SessionAnnouncer.kt`, `eng/effects/SystemEffectsBridge.kt` | Off by default; only announced when "Allow system effects" is on |
| Per-output options | `eng/managers/OutputProfileManager.kt`, `eng/output/AudioAutoConfig*.kt` | Profiles per speaker / wired / Bluetooth / USB (Batch H) |
| Detailed audio info | `core/audioinfo/*` (`AudioInfoLabels`, `StageStatus`, `RequestedActual`, `DspScore`, `SinkStats`) | Shows what really ran, from the sink (Batch H) |
| Signal test | `core/signal/*`, `eng/diagnostics/SignalTest.kt` | Settings › Audio › Signal test (Batch I) |
