# Audio Info (Poweramp-style) and MusicFX — what MadMax has, what's missing, how to build it

Date: 2026-12-23 · Branch `feature/phase1-output-engine`

Built from: the 7 Poweramp Audio Info screenshots you sent, the decompiled Poweramp APK
(`D:\22\code\zmax\apk`, build 1039), the blueprint file `build-----poweramp_audio_info_and_engine_blueprint.md`,
and MadMax's real code (checked file by file, not copied from the blueprint).

**Clean-room rule:** Poweramp is a checklist only. File names below are listed so you know where
the reference lives. No Poweramp code, text, icons or `.so` libraries go into MadMax. The `.so`
files include Poweramp's licence check (`libIdentityCrisis.so`), which must never be copied or worked around.

Marks: ✅ MadMax has it · 🟡 has it partly · ❌ missing · ✖ not possible on Android.

---

## 0. Corrections to the blueprint file

The blueprint got several things wrong. Checked against the code on 2026-12-23:

| Blueprint says | Actually |
|---|---|
| FFmpeg demuxer "currently skipped… prebuilt libs missing" | **Wrong.** The prebuilt libraries are in `engine/src/main/jni/ffmpeg_demux/prebuilt/{arm64-v8a,x86_64}` and `libmadmax_ffmpeg.so` is inside both APKs. Built and unit-tested; it has not been played on a phone yet. |
| MadMax "has no MusicFX launcher" | **Partly wrong.** Settings has a **System Equalizer** row (`SettingsFadeFocusRows.kt:186`) that opens the MusicFX/OEM panel. But it passes session **0** and never announces MadMax's audio session, so the panel can't attach effects to MadMax (see §4). |
| "Optional Track Analysis dialog — create `TrackAnalyzer.kt`" | **Already exists:** `music/.../dialogs/app/AudioAnalysis.kt`, `analysis/LoudnessMeter.kt`, `TruePeakMeter.kt`, `StereoMeter.kt`, `BitDepthMeter.kt`, `SpectrogramBuilder.kt`, `decorations/.../SpectrogramView.kt`. |
| OpenSL ES output at `output/osl/OslPluginService.java` | In this build it is at `sources/com/maxmpz/audioplayer/decoder/osl/OslPluginService.java`. |
| Buffers/Latency rows "show the value" | They show a **guess**: `PipelineInfo.kt:99 computeBufferInfo()` uses AudioTrack's minimum buffer × 2 + 15 ms. It ignores the real output (AAudio, Oboe, OpenSL ES, USB) and the Output buffer setting. The "visualizer latency" row repeats that same guess instead of showing the delay setting. |

---

## 1. Poweramp's Audio Info — how it works

| Part | Poweramp reference file (`D:\22\code\zmax\apk\`) | What it does |
|---|---|---|
| Screen host | `sources/com/maxmpz/audioplayer/dialogs/AudioInfoActivity.java` (23 lines) | Opens Audio Info as a dialog, from Settings > Audio or the player menu |
| Layout | `resources/res/layout/dialog_content_audio_info.xml` (21 lines) | Icon column with arrows, a text column, and the score row |
| Text and links | `sources/com/maxmpz/widget/player/InfoTextView.java` (197 lines) | Builds each stage's text; **underlined parts are links** that open the matching setting |
| Scores | `sources/com/maxmpz/widget/player/DSPScoreLayout.java` (1,043 lines) | **Fidelity** (how close to the source) and **DSP** (how much processing changes the sound) |
| Track analysis | `widget/AudioAnalysisLayout.java` (551), `decoder/AudioAnalysis.java` (107), `widget/SpectrogramView.java` (347) | Loudness, peaks, spectrum |
| Settings gear | top-right of the dialog | Opens Settings > Audio |

### The stages shown in your screenshots, top to bottom

**Library** (`All Songs - 1 / 111`) → **Track** (`Flac 24 bit 88.2 kHz 2823 kbps`, `2 Channels`, link `Gapless`)
→ **Decoder** (`… FFmpeg Decoder`) → **Resampler** (link; `SoX - very high quality…` or `SW - high quality`,
`Cutoff: 97%`, `88.2 kHz → 192 kHz`, or `No Resampling`) → **DSP** (`Float64/32 bit`, `192 kHz`) with sub-rows:

- **Equalizer:** mode link (`graphic` / `parametric`), bands link (`10 (31 - 16K, Q: 1.50)`), `Equ Off`, `Limiter, Stereo Expand (40%), Balance (0%)`
- **Tone:** `Tone Off`, or links `Bass 90, Q: 0.80 (27%)` and `Treble 10.0K, Q: 0.60 (68%)`
- **Preamp:** `0.0dB` · **RG preamp:** `0.0dB` (link)
- **Volume Control:** link `DVC` / `No DVC` / `No DVC for Bluetooth Absolute Volume` / `Compensate DVC Volume`
- **Crossfade:** links `No fading` / `All songs` / `Shuffled songs`, then `Short crossfade`
- **Buffers:** link `2x (80ms, 15376 audioframes)` · **Latency:** `160ms`
- **Preset:** the per-device settings profile in use (e.g. `Sony WH-1000XM5`)

→ **Output** (link): the driver (`AAudio Output`, `OpenSL ES Output`, `Hi-Res Output` + variant `Direct HD` / `Samsung UHQA PCM`),
bits (`24 bit`, or `32 bit → 16 bit`), rate. Then **Flags** (e.g. `0x6270 ALWAYS_UNITY_GAIN NO_HEADROOM_GAIN NO_EQU SEEK_FAST_VOLUME TRACK_PLAYBACK PIPELINE64`),
output **Latency**, and the link `Visualization/Lyrics Delay: 300ms`.

→ **Output Device** (link): name (`LinkBuds S`, `FIIO KA17`, `Speaker`), bits, rate chain
(`44.1 kHz → Android → 48 kHz → 44.1 kHz`, `32 bit → 16 bit`), and **Codec** (`LDAC 32 bit 96 kHz`, `AAC 16 bit 44.1 kHz`),
plus the link `Set BT Codec Parameters`.

→ **Fidelity** score and **DSP** score, each with an ⓘ explanation.

---

## 2. Row by row: Poweramp vs MadMax, and how to close each gap

MadMax's Audio Info lives in:
- `engine/.../model/AudioPipelineSnapshot.kt`: the data (116 lines)
- `engine/.../services/MadMaxPlayerService.kt:~1880-2080`: fills the data
- `engine/.../services/PipelineInfo.kt`: helpers (buffers, Bluetooth transport)
- `music/.../dialogs/app/AudioPipelineDialog.kt`: shows it (377 lines)
- `music/src/main/res/layout/dialog_audio_state_snapshot.xml`: the layout (522 lines)

| # | Row | MadMax today | Mark | What to build | Files |
|---|---|---|---|---|---|
| 1 | Library (list + position) | not shown | ❌ | Source list name + "n / total" from the queue | snapshot `libraryLabel`, `MediaPlaybackManager` |
| 2 | Track summary line | 5 separate rows (format, bits, rate, bitrate, channels) | 🟡 | One line `Flac 24 bit 88.2 kHz 2823 kbps` + `2 Channels` | dialog + layout |
| 3 | Gapless link | not shown | ❌ | `Gapless` when on → opens Fade sub-screen | `AudioSubPanel.SECTION_FADE` |
| 4 | Decoder | `valueDecoderName` ("MadMax Native FFmpeg Decoder", `c2.…` codec name) | ✅ | Friendlier names: `Android (hardware)`, `Android (software)`, `FFmpeg`, `DSD (DoP)` | `MadMaxPlayerService.kt:1890` |
| 5 | Resampler + link | type, quality, cutoff, rates on 4 rows | 🟡 | One block: `Built-in sinc – high quality`, `Cutoff: 97%`, `44.1 kHz → 96 kHz` or `No resampling`; header links to Resampler sub-screen | dialog |
| 6 | DSP format | `Float32` / `16-bit` + rate | ✅ | Becomes `Float64/32` only after the 64-bit path exists (not planned yet) | — |
| 7 | Equalizer mode link | ❌ | ❌ | `Graphic` / `Parametric` from `EqualizerPreferences.isParametricEqMode()`; link opens the EQ | snapshot `eqMode` |
| 8 | Bands link `10 (31-16K, Q 1.50)` | ❌ | ❌ | Band count, first/last frequency, Q from the active EQ | snapshot `eqBandsLabel` |
| 9 | `Equ On/Off` | preset name or "disabled" | 🟡 | `Equ Off` when `isEqEnabled()` is false | snapshot `eqEnabled` |
| 10 | Limiter, Stereo Expand %, Balance % | stereo expand only | 🟡 | Add limiter state and `getBalance()` | snapshot `dspEffectsLabel` |
| 11 | Tone (bass/treble Hz, Q, %) | ❌ | ❌ | `Tone Off`, or `Bass 90 Hz, Q 0.80 (+3 dB)` from `getBassDb/FreqHz/Q`, `getTreble…` | snapshot `toneLabel` → link `SECTION_TONE` |
| 12 | Preamp | ❌ (only applied RG gain) | ❌ | `getPreampDb()` | snapshot `preampDb` |
| 13 | RG preamp link | applied RG + tag values | 🟡 | Add `getReplayGainPreamp()` row, link to RG sub-screen | `SECTION_RG` |
| 14 | Volume Control link | ❌ | ❌ | `DVC` / `No DVC` / `No DVC (Bluetooth absolute volume)` / `USB DAC volume` from `PlaybackPreferences.isDvcEnabled()`, `isDvcBluetoothEnabled()`, `UsbQuirks` mode | snapshot `volumeControlLabel` → `SECTION_DVC` |
| 15 | Crossfade link | ❌ | ❌ | `No fading` / `Crossfade 5 s` (+ `manual skips too`) from `AudioPreferences.isCrossfadeEnabled()`, `getCrossfadeDuration()`, `isCrossfadeManualSkipEnabled()` | snapshot `crossfadeLabel` → `SECTION_FADE` |
| 16 | Buffers link | **guess** from AudioTrack min buffer | 🟡 wrong for AAudio/Oboe/OpenSL/USB | **Real values** from the running output: buffer count × ms and frames (§3) | native getters + `SinkStats` |
| 17 | DSP latency | **guess** | 🟡 | Real: decode-ahead + processing | `SinkStats` |
| 18 | Preset (per-device profile) | ❌ | ❌ | Name of the per-output profile in use (Speaker / Wired / Bluetooth "LinkBuds S" / USB) | `OutputProfilePreferences` |
| 19 | Output driver link | `valueAudioOutputMode` | ✅ | Use the exact names `AudioTrack`, `AAudio`, `Oboe (AAudio)`, `OpenSL ES (Oboe)`, `USB DAC (MadMax driver)`; link to Output sub-screen | `SECTION_OUTPUT` |
| 20 | Hi-Res variant (`Direct HD`, `Samsung UHQA PCM`) | detection log has vendor hints | 🟡 | Show only what MadMax really uses: `Float output` / `Bit-perfect (Android 14 USB)` / `USB exclusive`. Vendor "Direct HD" paths use hidden APIs | ✖ for vendor paths |
| 21 | Output bits `32 bit → 16 bit` | `deviceBitDepthIn → Out` | ✅ | Keep; show the arrow only when the bits differ | — |
| 22 | Flags | ❌ | ❌ | MadMax's **own** words for what is on, not Poweramp's hex: `BIT_PERFECT`, `FLOAT`, `NO_EQ`, `NO_DVC`, `NO_DUCK`, `NO_HEADROOM_GAIN`, `LOW_LATENCY`, `SHARED`/`EXCLUSIVE`, `DOP`, `DSD_REMASTER` | new `core/output/OutputFlags.kt` (pure, unit-tested) |
| 23 | Output latency | combined into one guess | 🟡 | Separate **DSP latency** and **output latency** | `SinkStats` |
| 24 | Viz/Lyrics Delay link | shows the latency guess | 🟡 wrong value | Show `VisualizerPreferences` latency offset; link to `SECTION_VISUALIZER` | snapshot `vizDelayMs` |
| 25 | Output Device link | name + connection | ✅ | Link to the per-output settings | `SECTION_OUTPUT` |
| 26 | Rate chain `44.1 → Android → 48 → 44.1` | output-rate decision row | 🟡 | Show the steps: MadMax output rate → Android mixer rate (`AudioManager.getProperty(PROPERTY_OUTPUT_SAMPLE_RATE)`, or the bit-perfect mixer attributes on 14+) → device rate | `PipelineInfo.kt` |
| 27 | Codec (`LDAC 32 bit 96 kHz`) | inside the connection text; needs Bluetooth permission (tap to grant) | ✅ | Its own **Codec** row | dialog |
| 28 | Set BT Codec Parameters link | ✖ apps can't set the codec | ✖ | Link opens Developer options (already used by the DVC Bluetooth row) | `SettingsFadeFocusRows.kt` |
| 29 | Fidelity score | `FidelityScore.kt` | ✅ | Big-number style like the screenshot | dialog |
| 30 | DSP score | ❌ | ❌ | New pure `core/dsp/DspScore.kt` (0-100, how much processing changes the sound: EQ, tone, stereo, limiter, resampling, gain), with tests | core + dialog |
| 31 | Settings gear | ❌ | ❌ | Opens Settings > Audio | dialog header |
| 32 | Arrows and stage icons | text sections | 🟡 | MadMax's own icons plus a vertical arrow column (`PipelineArrowView.kt` already exists) | layout |
| 33 | Detection log, signal meters, bit-perfect status | ✅ (MadMax only) | ✅ | Keep, under the scores | — |

### How the links work (one helper)
`AudioPipelineDialog.bindLink(view, section)` dismisses the dialog and opens
`AudioSubPanel.newInstance(section)` (sections already exist from the Audio menu commit `3f04b32`:
`fade`, `rg`, `focus`, `tone`, `resampler`, `dvc`, `output`, `decoder`, `visualizer`, `headset`, `playback`).
The equalizer links open the equalizer screen. Links are underlined text in the accent colour, at least 48 dp tall to tap.

---

## 3. Real buffer and latency numbers (the most important fix)

Today both numbers come from `AudioTrack.getMinBufferSize`, so they are wrong for 4 of the 5 outputs.

| Output | Where the real numbers come from | File |
|---|---|---|
| AudioTrack | `AudioTrack.getBufferSizeInFrames()`, `getBufferCapacityInFrames()`, and `AudioTimestamp` for latency | `MadMaxAudioSink.kt` |
| AAudio | `AAudioStream_getBufferSizeInFrames`, `getFramesPerBurst`, `getBufferCapacityInFrames`, timestamp latency | `jni/aaudio/aaudio-player.cpp` + JNI getter |
| Oboe / OpenSL ES | `getBufferSizeInFrames()`, `getFramesPerBurst()`, `calculateLatencyMillis()` | `jni/oboe/oboe-player.cpp` + JNI getter |
| USB DAC | iso packets queued × packet duration | `jni/usb_driver/usb_iso_stream.cpp` |

New `engine/.../output/SinkStats.kt`: `data class SinkStats(bufferCount, bufferMs, bufferFrames, outputLatencyMs)`,
filled by whichever output is active. `computeBufferInfo` stays only as the fallback.
The Buffers row then reads like Poweramp's, e.g. `2x (80 ms, 7680 frames)`.

---

## 4. MusicFX (Android's system equalizer and Dolby/OEM effects)

### What it is
MusicFX is Android's built-in effects panel. Phone makers replace it with their own: Dolby Atmos,
Samsung SoundAlive, Dirac, and others, and apps like Wavelet or Viper hook into the same system.
A music app takes part by **announcing its audio session**. The effects app then attaches
EQ/bass/virtualizer to that session. Poweramp has a setting for this (`allow_platform_fx` in `resources/res/xml/audio_tweaks.xml`).

### What MadMax has
The **System Equalizer** row (`SettingsFadeFocusRows.kt:186`) opens the panel with session **0**
(global). MadMax never sends the "session opened/closed" broadcasts, so per-app effects apps
can't find MadMax. On many phones the panel opens but changes nothing for MadMax.

### How to build it
1. **Setting:** `AudioPreferences.ALLOW_SYSTEM_EFFECTS = "allow_system_effects"`, default **off**.
   System effects change the sound and can force Android's mixer to 48 kHz/16-bit, which goes
   against Hi-Res and bit-perfect output.
2. **Helper:** new `engine/.../effects/SystemEffectsBridge.kt`:
   - `openPanel(context, sessionId)`: `AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL` with `EXTRA_AUDIO_SESSION`, `EXTRA_PACKAGE_NAME`, `EXTRA_CONTENT_TYPE = CONTENT_TYPE_MUSIC`
   - `announceOpen(context, sessionId)` / `announceClose(context, sessionId)`: broadcasts `ACTION_OPEN_AUDIO_EFFECT_CONTROL_SESSION` / `ACTION_CLOSE_AUDIO_EFFECT_CONTROL_SESSION` with the same extras
3. **Service** (`MadMaxPlayerService.kt`): when the setting is on, announce the open on the player's
   audio session id, and announce the close (then open again) when the session id changes, when playback stops,
   and when the service is destroyed. Media3 provides the session id (`ExoPlayer.audioSessionId`, `onAudioSessionIdChanged`).
4. **Settings row:** the System Equalizer row passes the real session id. A new "Allow system
   effects (MusicFX, Dolby)" switch shows a one-line warning.
5. **Which outputs it works with:**

   | Output | System effects apply? |
   |---|---|
   | AudioTrack | yes, through Android's mixer |
   | AAudio / Oboe shared mode | usually yes; depends on the phone |
   | AAudio / Oboe exclusive (MMAP) | no: bypasses the mixer |
   | USB DAC (MadMax driver), bit-perfect | no, by design |

   Audio Info shows a `SYSTEM_FX` flag when effects are allowed and the output passes through the mixer.
6. **Tests:**
   - unit: the helper builds intents with the right action and extras (Robolectric is not in the project; keep intent building in a pure function and test that)
   - phone: with Dolby or Wavelet installed, its EQ changes MadMax's sound on AudioTrack and not on the USB DAC

### If you meant "MusicX" (the player app), not MusicFX
Its main features already map to MadMax:

| Feature | MadMax |
|---|---|
| Synced lyrics | `LrcLineView`, LRC files and server |
| Smart mixes | `OfflineRecommendationEngine`, up to 200 songs |
| Gradient themes | backdrop blur + `soft_accent` |
| Sleep timer, equalizer | already in place |

Missing are SYLT lyrics in MP3 tags and more theme packs, both listed in `POWERAMP_VS_MADMAX_STATUS.md`.

---

## 5. Engine, decoding and Hi-Res file map (checked)

| Area | Poweramp reference (`D:\22\code\zmax\apk\sources\com\maxmpz\audioplayer\`) | MadMax | Mark |
|---|---|---|---|
| Pipeline | `processing/Pipeline2.java` · `libpowerampcore.so` (4.7 MB) | Media3 ExoPlayer + `engine/.../services/MadMaxPlayerService.kt`, `audio/SharedAudioMixer.kt` | ✅ |
| Resampler | `plugin/resampler3/Resampler3PluginService.java` | `engine/src/main/jni/resampler/` (built-in sinc, 16–128 taps) | ✅ / SoX ❌ |
| Decoder: Android | `decoder/amedia/AmediaPluginService.java` | Media3 + MediaCodec, Automatic default | ✅ |
| Decoder: FFmpeg | `decoder/ffmpeg/FfmpegPluginService.java` · `libffmpeg_neon.so` | `jni/ffmpeg_demux/` + `libmadmax_ffmpeg.so` (in the APK) | 🟡 not phone-tested |
| Decoder: tracker | `decoder/mod/ModPluginService.java` | — | ❌ |
| Output: AudioTrack | `output/at/AtPluginService.java` | `MadMaxAudioSink.kt` | ✅ |
| Output: OpenSL ES | `decoder/osl/OslPluginService.java` | Oboe with OpenSL forced (`jni/oboe/oboe-player.cpp`) | 🟡 |
| Output: AAudio | `output/aa/AaPluginService.java` | `jni/aaudio/aaudio-player.cpp`, `AAudioOutputProcessor.kt` | 🟡 |
| Output: Hi-Res direct | `output/athd/AthdPluginService.java`, `player/AudioPlatform.java` | float output, Android 14 bit-perfect, `AudioCapabilityProbe.kt` | 🟡 / vendor paths ✖ |
| Output: USB exclusive | `output/usbx/UsbxPluginService.java` | `jni/usb_driver/` (libusb) | 🟡 |
| Output: Chromecast | `output/cc/…` | ✖ (needs Google's closed SDK) | ✖ |
| Track analysis | `decoder/AudioAnalysis.java`, `widget/AudioAnalysisLayout.java` | `music/.../analysis/*`, `dialogs/app/AudioAnalysis.kt` | ✅ |

---

## 6. Build order

**Status 2026-12-23:** steps 1–5 and 7 are built and unit-tested (commits `9d6c671` and the review fixes after it).
Step 6 (icon column) is not done: the screen keeps MadMax's existing section layout.
Correction to §4: in this build system effects reach the **AudioTrack output only**. AAudio and Oboe
streams are not given MadMax's session (that would turn off their low-latency path), so the
`SYSTEM_FX` flag only shows on AudioTrack. Nothing here is phone-tested yet.

| Step | What | Size | Tests |
|---|---|---|---|
| 1 | **Real buffers and latency** (`SinkStats`, native getters for AAudio/Oboe/USB, AudioTrack values) | medium | unit: formatting; phone: numbers change with Output buffer Normal/Low latency |
| 2 | **New rows:** library, gapless, EQ mode/bands/on-off, limiter/balance, tone, preamp, RG preamp, volume control, crossfade, preset, codec, viz delay | medium | unit: pure label builders in `core/audioinfo/AudioInfoLabels.kt` |
| 3 | **Links** to the Audio sub-screens and the equalizer; settings gear | small | phone: every link opens the right screen |
| 4 | **Flags** (`OutputFlags.kt`) and the **rate chain** row | small | unit: flag sets from settings |
| 5 | **DSP score** (`DspScore.kt`) and the big-number score row | small | unit: no processing = 0, heavy EQ + resampling > 50 |
| 6 | **Layout:** icon column with arrows, Poweramp-like spacing, MadMax icons | medium | phone: readable on small screens and in the light theme |
| 7 | **MusicFX bridge** (§4) | small | unit: intents; phone: Dolby/Wavelet changes the sound on AudioTrack |

Each step: build, unit tests, then the phone checks added to `DEVICE_TESTING_CHECKLIST.md`.
Nothing counts as ✅ until it is seen working on a phone.
