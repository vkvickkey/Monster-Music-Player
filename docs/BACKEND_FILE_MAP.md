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
| 12 | Output routing | `eng/output/OutputPolicy.kt`, `eng/output/AudioAutoConfigurator.kt`, `eng/managers/OutputProfileManager.kt`, `core/audioinfo/RoutedDevice.kt`, `eng/audio/MadMaxAudioSink.kt` (route choice) | AudioTrack, AAudio, Oboe, OpenSL ES, USB; per-output and per-device profiles applied when the output changes (Batch H) | Phone tests per output |
| 13 | Output sample rate | `eng/output/SampleRatePolicy.kt`, `eng/output/AudioCapabilityProbe.kt`, `jni/usb_driver/uac_negotiator.cpp` | Follow track / fixed rate, rates the output really supports, USB clock set from the DAC's list (Batches B, D) | Same as row 10: USB volume range and latency |
| 14 | Crossfade | `eng/managers/CrossfadePlayerManager.kt`, `eng/audio/SharedAudioMixer.kt`, `eng/audio/VirtualAudioSink.kt` | Automatic and manual-skip crossfade with separate durations, two players mixed in float | Phone listening test |
| 15 | Gapless and silence | `eng/audio/VirtualAudioSink.kt`, `eng/audio/SharedAudioMixer.kt`, `eng/processors/SilenceTrimmingProcessor.kt`, `prefs/AudioPreferences.kt` (`TRACK_GAP_MS`, `SKIP_SILENCE`, `SKIP_SILENCE_THRESHOLD_DB`) | Gapless hand-over in the mixer, adjustable track gap. **Today (code only):** skip silence was cutting every quiet block anywhere in a song; now it cuts only the start and end of each track and shortens gaps over 2 s, keeps rests and quiet passages, and a seek never skips a rest. New "Silence level" slider (−80 to −40 dB, default −60). Media3's speech-style silence skipping is kept off. `SilenceTrimmingProcessorTest` (6 tests) | Build, then phone test |
| 16 | Effects chain order and bypass | `eng/audio/MadMaxAudioSink.kt` (`runChain`), `eng/audio/DspBypassFade.kt`, `core/audioinfo/StageStatus.kt`, `jni/dsp/dsp-engine.cpp` | Fixed order: volume/DVC → karaoke → EQ, tone, width, balance, saturation, effects → night mode → limiter, dither → peak guard → visualizer → speed. DSP bypass, bit-perfect and DoP skip all of it (Batches A, E). Audio Info shows what ran | Phone tests |
| 17 | Audio focus | `eng/managers/AudioFocusController.kt`, `prefs/PlaybackPreferences.kt`, `music/.../activities/BaseActivity.kt`, `eng/services/MadMaxPlayerService.kt` (headset/Bluetooth resume), `eng/services/SystemEventReceiver.kt` | Calls, transient loss, ducking or pause, resume after call / after loss / on headset / on Bluetooth / on storage mount. **Today (code only):** "Resume on app start" now also plays when the app is reopened while the service kept a paused queue (never on a rotation) | Phone test |
| 18 | Tempo and pitch | `core/playback/SpeedScale.kt`, `eng/audio/SpeedStage.kt` (Sonic), `music/.../dialogs/app/VolumeKnob.kt`, `prefs/EqualizerPreferences.kt` | **Already 0.5–3.0×** at every layer (knob, saved setting, player, speed stage), on every output. With pitch locked to speed the top is 2.0×, because pitch is limited to ±1 octave. Two comments that still said 2.0 are corrected | — |
| 19 | Audio analysis | `music/.../analysis/AudioAnalyzer.kt`, `LoudnessMeter.kt`, `TruePeakMeter.kt`, `StereoMeter.kt`, `BitDepthMeter.kt`, `SpectrogramBuilder.kt`, `AudioAnalysisResult.kt` | Integrated / momentary / short-term LUFS, loudness range, true peak, suggested gain, PLR, DR, clipping, DC offset, L/R correlation, side/mid, polarity, leading/trailing silence, upsampling and fake-bit-depth detection, spectrum, spectrogram | Nothing missing found |
| 20 | Output capability detection | `eng/output/AudioCapabilityProbe.kt`, `eng/output/AudioAutoConfig.kt`, `eng/usb/UsbDacManager.kt`, `jni/usb_driver/uac_parser.cpp` | Rates, encodings and channel counts per output from Android and from the DAC's own descriptors; shown in Audio Info (Batches D, H) | Same as row 10 |

## The development-area status table, checked against the code

| Area | Table says | What the code really has | Files | Left |
|---|---|---|---|---|
| Playback engine | Developed | Own sink and chain on every output | rows 1, 16 | Media3 still decodes and queues |
| Audio decoder | Developed | MediaCodec + FFmpeg | row 2 | Decoder fallback order not re-audited |
| Native DSP | Developed | Yes | `jni/dsp/dsp-engine.cpp` | Signal test on a phone |
| 64-bit pipeline | Missing | **Partial, not missing:** every biquad computes in double; the Float64 option runs the whole EQ + bass/treble cascade in 64-bit | row 3 | Effects, limiter and resampler I/O are 32-bit float |
| Equalizer | Developed | Yes, with an on-phone accuracy check | row 4 | Phone run |
| Resampler | Implemented | Three engines, quality settings, signal tests | row 6 | Audio-thread buffer growth in SoX/SWR |
| Dithering | Implemented | TPDF, Lipshitz, F-weighted, E-weighted, three Shibata curves; noise-shaping check on the phone | row 7 | AudioTrack route can't be dithered by MadMax |
| ReplayGain | Implemented | Track/album, preamp, fallback, peak protection, R128 | row 8 | `iTunNORM` / `RVA2` tags |
| DVC | Implemented | Yes; leveler fix | row 9 | Phone listening test |
| Bit-Perfect | Partial | Android 14+ and USB paths, bypass rules | row 10 | Phone tests per DAC |
| DSD | Partial | DSF/DFF → PCM, DoP, native DSD, PCM → DSD remastering | row 11 | Phone test with a DoP DAC |
| USB audio | Partial | Own UAC1/UAC2 driver. **Today (code only):** hardware volume now reads the DAC's own range (UAC1 GET_MIN/GET_MAX/GET_RES, UAC2 RANGE) and fits the value into it, so a DAC whose top is below 0 dB gets its top instead of refusing | `jni/usb_driver/uac_negotiator.cpp` (`read_volume_range`, `uac_fit_volume`, `uac_set_volume`) | USB latency is a 50 ms estimate |
| Crossfade / Gapless | Developed | Yes; skip silence now keeps pauses inside songs | rows 14, 15 | Phone test |
| Audio Focus | Partial | Calls, ducking, resume after call/loss/headset/Bluetooth/mount/app start and reopen. **Today (code only):** when the card or USB drive with the current song is ejected or pulled out, playback stops cleanly (queue and position kept) and "Wait for storage" resumes it when the drive comes back | `eng/services/SystemEventReceiver.kt`, `StorageEjectTest` | Phone test with a card or USB drive |
| Audio analysis | Partial | **Complete in code:** every metric in row 19 | row 19 | — |
| Tracker formats | Missing | **Code written (2026-12-25, not built):** MOD, S3M, XM, IT, MPTM and about 40 more through libopenmpt's C API. Rendered to 48 kHz float stereo, then MadMax's normal chain. Library entries with title, artist, length and the format as genre; files libopenmpt can't open (camcorder `.mod` videos) stay out. Audio Info says "Tracker module". Memory: the input moves through the file in step with the rendered time, so only the normal buffer is rendered ahead | `engine/src/main/jni/openmpt/openmpt_jni.cpp`, `README.madmax.md`, `jni/CMakeLists.txt` (optional block), `core/openmpt/OpenMptNative.kt`, `OpenMptSupport.kt`, `TrackerFormats.kt`, `eng/extractors/TrackerExtractor.kt`, `eng/factories/TrackerMediaSourceFactory.kt`, `AppExtractorsFactory.kt`, `CrossfadePlayerManager.kt`, `repository/.../metadata/TrackerLoader.kt`, `MetaDataHelper.kt`, `AudioScanner.kt`, `core/audioinfo/AudioInfoLabels.kt`, `PipelineInfo.kt`; tests `TrackerFormatsTest`, `OpenMptJniContractTest` | libopenmpt 0.8.11 source is in `engine/src/main/jni/openmpt/libopenmpt/` (2026-12-25); the CMake list matches the release's own Android build (149 files). Not built yet: the first build compiles it |
| Chromecast | Missing | **Missing.** No Cast code or dependency | — | Needs Media3 Cast + Google Play services, Play flavour only (FOSS can't use Google services): a new dependency |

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

## Drag to queue (2026-12-25, code only: not built, not phone-tested)

Touch a song and drag it right; the "Add to queue" target slides in from the right edge;
release on it and the song goes to the end of the queue ("Added to queue"). The playing song
and its position don't change. No long press, menu, button or swipe-to-add is involved.

| Part | Where |
|---|---|
| Gesture and drop-zone rules (pure, unit-tested) | `music/.../utils/queuedrag/QueueDragGesture.kt` |
| What a row adds (song, playlist, or album/artist/folder/genre/year/composer by path, sorted like its page) | `QueueDragItem.kt` (`QueueDragItem`, `QueueDragSource`) |
| List touch handling: takes the touch only on a clear rightward move, which cancels the row's tap and long press; starts Android drag and drop with the row as the picture | `QueueDragController.kt` |
| Full-screen drop layer during a drag only; refuses drops off the target (the row animates back, nothing changes) | `QueueDropTargetView.kt` |
| Attached to every list of every screen; the drop calls `MediaPlaybackManager.addToQueue` / `addAllToQueue` (same as the menus) | `extensions/fragments/MediaFragment.kt` (`addDraggedToQueue`) |
| Drag sources | `AdapterSongs`, `Favorites`, `RecentlyAdded`, `Selections`, `MostPlayed`, `MostSkipped`, `RecentlyPlayed`, `SongsWithStat`, `Bookmarks`, `Search`, `FolderHierarchy`, `Albums`, `Artists`, `AlbumArtists`, `Composers`, `Playlists`, `Folders`, `Genres`, `Year`, `ui/page/PageAdapter` (album, artist, folder, genre, year, playlist and composer pages) |
| Not drag sources | the playing queue (own reorder/swipe), home carousels (they scroll sideways) |
| Tests | `music/src/test/.../utils/queuedrag/QueueDragGestureTest.kt`, `QueueDragWiringTest.kt` |

## Balance fix (2026-12-25, code only: not built, not phone-tested)

Balance at centre was −3.01 dB on both channels: the native setter used a constant-power
law (cos/sin of (pan + 1)·π/4, i.e. 0.707 at centre), and `NativeDspAudioProcessor.pushAllParameters()`
always pushes the balance, so every stereo track (not bit-perfect, not bypassed) played 3 dB
quieter. Found in the audio-engine analysis (`D:\22\code\zmax\analysis\audio-engine-comparison`, roadmap R0/R1).

| Part | Where |
|---|---|
| The law: centre = 1.0/1.0; far channel 1 − \|pan\|; near channel never raised | `core/.../dsp/BalanceLaw.kt` (+ `BalanceLawTest`, which also checks the native setter's source) |
| Native: targets set from the UI thread as atomics; the audio thread glides to them over 20 ms (`applyBalanceGlide`, StageRamp step); skipped at centre; `resetState` snaps to the target | `engine/src/main/jni/dsp/dsp-engine.h` (`balanceTargetLeft/Right`), `dsp-engine.cpp` (`nativeDspSetBalance`, stage 4 of `processMain`) |
| On-device checks "Balance" and "Balance change glides" | `engine/.../diagnostics/SignalTest.kt` |
| Comments that said "constant-power" | `DspProcessor.kt`, `NativeDspAudioProcessor.kt`, `AudioProcessorManager.kt`, `VolumeKnob.kt` |

## No allocation on the mixer thread (2026-12-25, roadmap R2, code only: not built, not phone-tested)

Steady playback used to create objects or native copies on every block. Each site now uses a
buffer made once (at stream create or format change) and only grows past it.

| Was, per block | Now | Where |
|---|---|---|
| `buffer.slice()` + `asFloatBuffer()` views; `chainInput` reallocated whenever the size changed | absolute reads (`PcmUtils.readFloatAt`); `chainInput` grow-only, 16 384 samples up front | `MadMaxAudioSink.toChainInput`, `utils/PcmUtils.kt` |
| AudioTrack route: `asFloatBuffer()` view per block; direct buffer first made during playback | one cached view; buffer made in `configure` (room for the slowest speed) | `MadMaxAudioSink.DefaultSinkWrapper` |
| Speed stage: two `asFloatBuffer()` views per call | cached input view; absolute reads of Sonic's output | `audio/SpeedStage.kt` |
| Mixer: source block, `ready` and channel-map arrays grew on the first blocks; `sources.none {}` made an Iterator every cycle | block presized for 1024 frames × 8 ch; `ready`/`mapped` sized for their worst case in `reconfigure`; index loop | `audio/SharedAudioMixer.kt` (`Source`, `presizeReady`, `anySourceActive`) |
| SoX / SWR: `std::vector` growth while warming up or on a bigger burst | `reserve()` in the constructors (2048-frame blocks + 4096-frame burst) | `jni/resampler/buffered_resampler.h`, `soxr_resampler.cpp`, `swr_resampler.cpp` |
| DoP remaster check: JNI `IntArray` + `ActiveFormat` per USB block | `UsbDacDriver.activeFormat()` cached; init, negotiate, idle and release bump a generation counter | `usb/UsbDacDriver.kt` |
| AAudio / Oboe write: `GetFloatArrayElements` (ART copies a movable array into new memory each call) | `GetFloatArrayRegion` into a reused, preallocated `inputBuffer`; conversion buffer preallocated for integer streams | `jni/aaudio/aaudio-player.*`, `jni/oboe/oboe-player.*` |
| USB push and visualizer FFT: same `GetFloatArrayElements` copy | `GetPrimitiveArrayCritical` (pinned; nothing inside blocks or calls JNI) | `jni/usb_driver/madmax_usb_dac.cpp`, `jni/dsp/visualizer-fft.cpp` |
| Stats every 500 ms: new `IntArray` + two `SinkStats` | native fills a reused `IntArray` (`readBufferInfo`); `SinkStats.reuseOrNew` keeps an unchanged object | `MadMaxAudioSink.sinkStats`, `AAudioOutputProcessor`/`OboeOutputProcessor`, `core/.../audioinfo/SinkStats.kt` |

Tests: `RealtimeAllocationContractTest` (reads the sources; fails if a removed allocation comes back),
`PcmUtilsReadAtTest`, `SinkStatsTest` (reuse). `SpeedStageTest` covers the speed stage.

Still allocating or blocking (not in R2): locks on the mixer thread (`VirtualAudioSink.read`,
the native streams' timed mutex, the visualizer frame lock) → R4; resampler construction on the
mixer thread → R3; SharedPreferences reads per block; Sonic's own buffers inside Media3 (not checked);
the visualizer's legacy listener path (one `FloatArray` per window, only without the direct view);
a new `SinkStats` when a number really changes (the latency estimate can move).

## Native DSP used by one thread only (2026-12-25, roadmap R4, code only: not built, not phone-tested)

The UI thread used to call the native DSP setters directly. Most are plain field writes the
mixer thread reads mid-block, and the mixer thread frees and recreates the context on a format
change, so a UI call could write into freed memory.

| Part | Where |
|---|---|
| UI-facing setters (EQ, PEQ, tone, width, balance, saturation, reverb, Float64, output latency, bass enhance, loudness, clarity, spatial, leveler) only store their fields and mark a group bit; the audio thread sends marked groups once per block, before processing (`syncUserParams`, next to the existing `syncOutputStages`). Mono, swap, limiter, crossfeed and dither already worked this way | `engine/.../processors/NativeDspAudioProcessor.kt` |
| The bits: lock-free, allocation-free, last value always arrives | `core/.../dsp/DirtyBits.kt` (+ `DirtyBitsTest`, 8 writer threads × 20 000 changes) |
| PEQ arrays swapped as one object (four separate arrays could be read half old, half new, of different lengths) | `NativeDspAudioProcessor.PeqSet` |
| Signal meters: the native read-and-reset runs on the audio thread when Audio Info asks; Audio Info gets the latest copy (one refresh behind) | `NativeDspAudioProcessor.readMeters` / `serviceMeters` |
| The DSP no longer keeps the visualizer's FFT pointer: the visualizer frees that context when its resolution changes or it resets, and the DSP wrote into it every block (its own spectrum had no reader) | `engine/src/main/jni/dsp/dsp-engine.cpp` (`nativeDspCreate`) |
| `nativeHandle` volatile; thread contract written down | `engine/.../processors/DspProcessor.kt` |
| Source checks: no UI-facing setter calls native code; every group is marked and sent | `engine/src/test/.../processors/DspThreadContractTest.kt` |

Not covered: locks the mixer thread still takes (`VirtualAudioSink.read`, the native streams' timed
mutex, the visualizer's frame lock), and the USB / AAudio / Oboe handles' own lifetimes.

## Resamplers built off the mixer thread; Bluetooth rate shown honestly (2026-12-25, roadmap R3 part, code only: not built, not phone-tested)

| Part | Where |
|---|---|
| SoX / SWR resampler for the next track built on the player's thread when its format arrives, handed to the mixer through one atomic slot; the one the mixer stops using is freed off the mixer thread at the next track. If nothing matching was prepared (output rate or a setting changed), the mixer builds it itself as before. The built-in resampler keeps its table prewarm | `engine/.../audio/ResamplerHandoff.kt`, `SharedAudioMixer.prewarmResampler` / `Source.reconfigure`, `VirtualAudioSink.configure` (+ `ResamplerHandoffTest`) |
| Audio Info, Resampler stage: over Bluetooth, "Android resamples 44.1 kHz → 48 kHz (Bluetooth link)" when the phone lets apps read the codec rate. Connection line no longer shows MadMax's own rate as the link rate when the codec is hidden ("sent at … (codec not readable)") | `MadMaxPlayerService.bluetoothLinkRate`, `PipelineInfo.describeOutputConnection` |

Still on the mixer thread: SharedPreferences reads in `reconfigure` (a lock inside Android), and building the resampler in the cases the handoff can't cover.

