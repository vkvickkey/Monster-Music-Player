# Poweramp audio settings vs MadMax: key-by-key gap analysis

**Reference:** Poweramp `build-1039-uni` (package `com.maxmpz.audioplayer`, version code 1039009), decompiled in
`D:\22\code\zmax\apk`. Every Poweramp row below comes from the settings XML in
`apk/resources/res/xml/` (titles resolved from `res/values/strings.xml`). Hint and info rows (`*_hint`,
`*_static`, `RawTextPreference`) are left out. Poweramp is used only as a **feature checklist**: no code,
strings or assets were copied. MadMax implements each feature its own way.

**Scope:** audio settings only (15 screens). The player UI, library, lyrics, widgets and skins are not
covered here.

**MadMax status**
- ✅ **Have**: was in the repo before this upgrade, used by the app.
- 🟢 **Tested**: added in this upgrade; the logic passes unit tests on the JVM (67 tests).
- 🟡 **Written**: added in this upgrade, not yet compiled for Android or run on a phone.
- ⚠️ **Partial**: exists but more limited than Poweramp.
- ❌ **Missing**.
- 🚫 **Platform**: needs hidden vendor parameters, Shizuku, Chromecast SDK or similar; not planned.

Paths are shortened: `engine/…` = `engine/src/main/java/com/madmax/player/engine/…`,
`prefs/…` = `preferences/src/main/java/com/madmax/player/preferences/…`,
`settings` = `music/src/main/java/com/madmax/player/extensions/fragments/BasePreferenceFragment.kt`.

---

## Summary

| Poweramp screen | Where MadMax stands |
|---|---|
| Audio (root) | Every sub-screen has a MadMax counterpart except Chromecast |
| Per-output options | Sample rate, allowed rates, base-rate, bit-perfect, USB bit depth, EQ per output are covered; DSD remastering, USB warm-up/quirks, buffer and delay settings, per-output driver are missing |
| Outputs: Advanced Tweaks | Detection log covered; vendor Hi-Res workarounds not applicable |
| Bit Perfect | Follow Track and bit-perfect covered; 64-bit pipeline and DSD remastering missing |
| DVC | Core DVC covered; Shizuku options not planned |
| Resampler | Covered except dither types and a SoXR option |
| Equalizer | Bands, PEQ, AutoEq import covered; tone frequency/Q, AutoEq suggestions, preset tools missing |
| Replay Gain | Fully covered |
| Crossfade, Fade, Gapless | Covered except an adjustable silence between tracks and a separate short manual crossfade |
| Audio Focus | Covered except resume on start/reopen and wait for storage |
| Advanced Tweaks (audio) | Not covered (volume panel and levels, MusicFX, tracker decoder, preset resets) |
| Headset / Bluetooth | Resume on reconnect and pause on USB connect added; button mapping, beeps, Bluetooth command filters missing |

The most important gaps for sound quality are now closed or written. Most remaining gaps are convenience
options (headset buttons, beeps, volume panel) and features that need native code or hardware to test
(DSD output, 64-bit pipeline, dither types).

---

## 1. Audio (root screen, `audio.xml`)

| Poweramp | Key | MadMax | Status | Files |
|---|---|---|---|---|
| Audio Info | `audio_info` | Audio Info dialog: chain, fidelity score, rate decision, bit-perfect, detection log | ✅ + 🟡 | `engine/model/AudioPipelineSnapshot.kt`, `music/.../dialogs/app/AudioPipelineDialog.kt` |
| Crossfade, Fade, and Gapless | `fade` | Crossfade + Playback sections | ✅ | `settings` (`createEnginePanel`) |
| Replay Gain | `rg` | ReplayGain section | ✅ + 🟢 | `engine/audio/ReplayGainCalculator.kt` |
| Audio Focus | `audio_focus` | Audio focus options | ✅ | `engine/managers/AudioFocusController.kt`, `prefs/PlaybackPreferences.kt` |
| Equalizer | — | Equalizer panel | ✅ | `engine/managers/EqualizerManager.kt` |
| Resampler | `audio_resampler` | Resampler quality/cutoff, dither | ✅ | `engine/audio/NativeResampler.kt` |
| Direct Volume Control | `audio_dvc` | DVC | ✅ | `prefs/PlaybackPreferences.kt` (`dvc_*`), `engine/managers/PlaybackVolumeManager.kt` |
| Audio Outputs | `audio_outputs2` | Output section, per-output profiles | ⚠️ | see §2 |
| Bit Perfect | `audio_bit_perfect` | Sample Rate & Bit-Perfect section | 🟡 | see §4 |
| Advanced Tweaks | `audio_tweaks` | — | see §10 | |
| (Chromecast) | — | — | 🚫 | |

## 2. Per-output options (`audio_output_device_opts.xml`) and outputs list (`audio_outputs2.xml`)

Poweramp opens these per output: Wired, Speaker, Bluetooth, USB, Chromecast, Other. MadMax keeps one global
set of output settings and, with **Separate settings per output** on, saves and restores them per output
category (speaker / wired / Bluetooth / USB) in `prefs/OutputProfilePreferences.kt` 🟡.

| Poweramp | Key | MadMax | Status | Files |
|---|---|---|---|---|
| Per-output buttons | `output_headset/speaker/bt/usb/other` | Per-output profiles (4 categories), switched automatically | 🟡 | `engine/managers/OutputProfileManager.kt`, `prefs/OutputProfilePreferences.kt` |
| Chromecast output | `output_chromecast` | — | 🚫 | |
| EQ preset per output | `eq_preset` | EQ saved per output | ✅ | `prefs/OutputProfilePreferences.kt` |
| Output Driver | `output_api` | Output Sink: AudioTrack / AAudio / Oboe; USB exclusive (debug builds) | ⚠️ global, not per output | `engine/audio/MadMaxAudioSink.kt` |
| Sample Rate | `sample_rate` | Output Sample Rate (Follow Track or fixed), per output | 🟢 logic, 🟡 wiring | `engine/output/SampleRatePolicy.kt`, `OutputPolicy.kt` |
| Allowed Sample Rates | `allowed_srs` | **New:** Allowed Sample Rates presets (all / ≤384 / ≤192 / ≤96 / 44.1+48 only) | 🟡 | `settings` (`allowedRatesPopup`) |
| Base-Rate Synchronous Scaling | `prefer_base_rate` | Base-Rate Scaling | 🟢 / 🟡 | `SampleRatePolicy.kt` |
| Set BT Codec Parameters | `set_codec_sr` | Bluetooth codec is read and shown, not set | ⚠️ (setting needs hidden APIs) | `engine/utils/BluetoothCodecReader.kt` |
| Sample Format | `sample_fmt` | USB: Auto/16/24/32 (**new**); AudioTrack/AAudio/Oboe: float or 16-bit | ⚠️ | `MadMaxAudioSink.kt` (`usbRequestBitDepth`), `SharedAudioMixer.kt` |
| Float32 Sample Format | `float` | Hi-Res Output (float32) | ✅ | `prefs/AudioPreferences.kt` (`hires_output`) |
| 64-bit Audio Pipeline | `pipeline64` | Double-precision filter coefficients only | ⚠️ | `jni/dsp/dsp-engine.cpp` |
| DSD Remastering (+ rate, 48k, gain) | `dsd_remaster*` (4) | DSD Remastering: Off / DSD64 / DSD128 (14th pass) | 🟡 rate only; 48k family and gain ❌ | `engine/dsd/DsdRemaster.kt` |
| Perfect Bit Perfect | `perfect_bit_perfect` | Bit-Perfect: Android 14 USB mixer and USB exclusive route; DSP, volume, soft clip bypassed | 🟡 | `engine/output/BitPerfectController.kt`, `OutputPolicy.kt` |
| Volume Type | `volume_type` | DVC on/off (global) | ⚠️ | `prefs/PlaybackPreferences.kt` |
| Synchronize Hardware Volume | `sync_hw_volume` | USB driver follows system volume onto the DAC | ✅ (USB route) | `engine/usb/UsbDacDriver.kt` |
| Restore HW Volume On Release | `restore_hw_volume` | — | ❌ | |
| Buffer Size | `buffer_size` | Fixed sizes (larger with Hi-Res) | ⚠️ no setting | `engine/services/MadMaxPlayerService.kt` (load control) |
| Reconfiguration Delay | `reconfig_delay_ms` | — | ❌ | |
| Visualization/Lyrics Delay | `vis_latency_ms` | — | ❌ | |
| Release USB DAC while paused | `pause_usb_release` | — | ❌ | `engine/usb/UsbDacManager.kt` |
| Play silence in background | `play_silence_in_background` | — | ❌ | |
| Allow DSD DOP | `allow_dsd_dop` | DoP packer + DSF/DFF readers, **not connected to playback** | 🟢 building blocks | `engine/dsd/DopPacker.kt`, `DsdFormat.kt` |
| Prefer DSD Raw | `prefer_dsd_raw` | — | ❌ | |
| USB DAC Warmup / PCM-DSD Warmups | `warmup`, `pcm_dsd_extra_warmup` | — | ❌ | `jni/usb_driver/` |
| USB DAC Sample Rate Quirk | `target_alt_sr_quirk` | — | ❌ | `jni/usb_driver/uac_negotiator.cpp` |
| Force USB 1.1 | `force_usb_full_speed` | — | ❌ | |
| Chromecast album art / meta | `cc_force_aa`, `cc_show_meta` | — | 🚫 | |
| No DVC (per output) | `no_dvc` | DVC for Bluetooth on/off only | ⚠️ | `prefs/PlaybackPreferences.kt` (`dvc_bluetooth`) |
| Allow DVC via Shizuku | `shizuku_absvol` | — | 🚫 | |
| No Headroom Gain Reduction | `no_headroom` | — | ❌ | |
| No Equ/Tone (per output) | `no_equ` | EQ on/off is saved per output, which gives the same result | ✅ (via profiles) | `prefs/OutputProfilePreferences.kt` |
| No Duck / Ignore Audio Focus (per output) | `no_duck`, `no_af` | Global only | ⚠️ | `prefs/PlaybackPreferences.kt` |
| **(MadMax only)** Auto-Configure Audio | — | **New:** picks rate, allowed rates, Hi-Res, dither, bit-perfect for the current output from what it reports | 🟢 logic (8 tests), 🟡 wiring | `engine/output/AudioAutoConfig.kt`, `AudioAutoConfigurator.kt`, `settings` |
| **(MadMax only)** Auto-Configure New Outputs | — | **New:** each new output device is set up once; later changes are kept | 🟡 | `AudioAutoConfigurator.onOutputChanged`, `MadMaxPlayerService.kt` |
| **(MadMax only)** Switch Rate Between Tracks | — | Reopens output at the next gapless track's rate | 🟡 | `engine/audio/SharedAudioMixer.kt` |

## 3. Outputs: Advanced Tweaks (`audio_outputs_tweaks.xml`)

| Poweramp | Key | MadMax | Status |
|---|---|---|---|
| Show app for USB DACs | `usb_activity` | USB attach receiver exists for the driver | ⚠️ (`engine/usb/UsbDacReceiver.kt`) |
| Force Speaker Off (Hi-Res) | `force_no_speaker` | — | 🚫 vendor Hi-Res paths |
| Emulate Media Stream | `use_stream3_player` | — | ❌ (not needed without vendor paths) |
| Audio Outputs Detection Log | `audio_platform_log` | Output Detection Log in Audio Info | 🟡 (`engine/output/AudioCapabilityProbe.kt`) |

## 4. Bit Perfect (`audio_bit_perfect.xml`)

| Poweramp | Key | MadMax | Status |
|---|---|---|---|
| 64-bit Audio Pipeline | `global_pipeline64` | — | ❌ (native) |
| Follow Track Sample Rate | `global_follow_sr` | Output Sample Rate = Follow Track | 🟢 / 🟡 |
| DSD Remastering | `global_dsd_remaster` | DSD Remastering (Settings > Audio) | 🟡 |
| Perfect Bit Perfect | `global_perfect_bit_perfect` | Bit-Perfect (USB, Android 14+ or USB exclusive) | 🟡 |

## 5. Direct Volume Control (`audio_dvc.xml`)

| Poweramp | Key | MadMax | Status |
|---|---|---|---|
| Enable DVC | `dvc_enabled` | `dvc_enabled` | ✅ |
| No DVC for BT Absolute Volume | `no_dvc_bt_absvol` | `dvc_bluetooth` | ✅ |
| Allow DVC via Shizuku (×2) | `peq_shizuku_absvol`, `shizuku_absvol` | — | 🚫 |
| No DVC preamp reduction | `no_dvc_gain_mb` | DVC max boost (`dvc_max_boost_db`) is related, not the same | ⚠️ |
| Compensate DVC Volume | `compensate_dvc_vol` | — | ❌ |

## 6. Resampler (`audio_resampler.xml`)

| Poweramp | Key | MadMax | Status |
|---|---|---|---|
| Resampler Type | `resampler_type` | Resampler Quality 16/32/64/128 taps (own sinc) | ✅ (no SoXR option) |
| Cutoff Frequency Ratio | `resampler_cutoff` | Resampler Cutoff 0.80–0.995 | ✅ |
| Dither | `dither` | On/off only; Poweramp lists several types | ⚠️ |

## 7. Equalizer (`audio_equ.xml`, `peq_equ_bands.xml`, `peq_equ_tone.xml`)

| Poweramp | Key | MadMax | Status |
|---|---|---|---|
| Number of Bands | `equ_bands_num` | Graphic band count setting (`eq_graphic_band_count`) | ✅ |
| Custom bands / count / first / last frequency | `equ_custom_bands*` (4) | Parametric EQ up to 64 bands with free frequencies covers it | ⚠️ |
| Bass/Treble frequency and Q | `_bassFreq`, `_bassQ`, `_trebleFreq`, `_trebleQ` | Bass/Treble gain only | ❌ |
| Equalizer / Tone value labels | `eq_labels`, `tone_labels` | — | ❌ |
| Auto Save preset | `_autosave` | — | ❌ |
| Smooth EQ/Tone gains near max volume | `dsp_border_gain` | Limiter (`output_limiter`) protects instead | ⚠️ |
| Suggest AutoEq presets per device | `suggest_autoeq` | — | ❌ |
| Import AutoEq presets | `_import_autoeq` | AutoEq / APO / GraphicEQ / JSON / CSV import | ✅ (`shared/.../utils/PEQFileParser.kt`) |
| Reset disabled AutoEq suggestions | `_clear_autoeq_known_devices` | — | ❌ |
| Export presets to the vendor's EQ app | `_presets_to_peq` | — (not applicable) | ❌ |
| Restore Equalizer Presets | `reset_eq_presets` | — | ❌ |

## 8. Replay Gain (`rg.xml`)

| Poweramp | Key | MadMax | Status |
|---|---|---|---|
| Replay Gain on/off | `rg_type` | `eq_auto_replay_gain_enabled` | ✅ |
| Source (track/album) | `rg_source` | `eq_replay_gain_mode` track/album with fallback | ✅ |
| RG preamp | `rg_preamp_mb` | `eq_replay_gain_preamp` | 🟢 / 🟡 |
| Preamp for songs without RG | `rg_default_mb` | `eq_replay_gain_untagged` | 🟢 / 🟡 |
| (R128 tags) | — | Opus `R128_*` converted at scan time | 🟡 (`repository/src/main/jni/taglib_jni.cpp`) |

## 9. Crossfade, Fade, and Gapless (`fade.xml`)

| Poweramp | Key | MadMax | Status |
|---|---|---|---|
| Auto-advance fading | `crossfade_auto_advance` | Crossfade on/off + curve (`crossfade_curve`) | ✅ |
| Manual track change fading | `fade_manual_advance` | Crossfade on manual skip | ✅ |
| Fade Play/Pause/Stop + length | `fade_play_pause`, `fade_short_ms` | Fade in/out durations + curve | ✅ |
| Fade on Seek + length | `fade_seek`, `fade_seek_ms` | Seek fade duration | ✅ |
| Crossfade Length | `crossfade_length_ms` | Crossfade duration | ✅ |
| Short manual crossfade length | `fade_short_xfade_ms` | Same length as automatic | ⚠️ |
| Preload Gapless Tracks | `gapless_preload_ms` | Media3 handles preloading, no setting | ⚠️ |
| Silence Between Tracks | `track_end_silence_ms` | Fixed 800 ms gap only when gapless is off | ❌ adjustable |

## 10. Audio Focus (`audio_focus.xml`)

| Poweramp | Key | MadMax | Status |
|---|---|---|---|
| Resume After Call | `resume_after_call` | `resume_after_call` | ✅ |
| Resume On Start / On Reopen | `resume_on_start`, `resume_on_resume` | — | ❌ |
| Wait For Storage | `resume_on_mount` | — | ❌ |
| Short focus change / calls | `af_short` | Handled; `resume_after_transient_loss` | ✅ |
| Pause In Call | `pause_in_call` | Always pauses | ✅ |
| Resume On Focus Gain | `resume_on_focus` | `resume_after_transient_loss` | ✅ |
| Duck Volume | `af_short_duck` | `pause_on_duck`, `duck_level_percent` | ✅ |
| Permanent focus change | `af_permanent` | Always pauses; `ignore_audio_focus` overrides | ✅ |
| Chromecast warning | `cc_af_warning` | — | 🚫 |

## 11. Advanced Tweaks (`audio_tweaks.xml`)

| Poweramp | Key | Status |
|---|---|---|
| Volume Levels, Volume Panel, Pause/Resume on Volume 0 | `volume_levels`, `volume_popup`, `pause_on_volume` | ❌ |
| MusicFX button | `allow_platform_fx` | ❌ |
| Force Audio On Audio Focus Change | `force_audio_on_focus` | ❌ |
| Tracker decoder gain / separation / interpolation | `mod_gain_mb`, `mod_separation`, `mod_interpolation` | ❌ (no tracker decoder yet) |
| Restore EQ / reverb presets | `reset_eq_presets`, `reset_reverb_presets` | ❌ |
| Long volume press | (redirect) | 🚫 needs accessibility service |

## 12. Headset / Bluetooth (`headset.xml`)

| Poweramp | Key | MadMax | Status |
|---|---|---|---|
| Resume On Wired Headset | `resume_on_headset` | **New:** Resume On Wired Headphones (only after a disconnect pause) | 🟡 |
| Resume On Bluetooth | `resume_on_bt` | **New:** Resume On Bluetooth (only after a disconnect pause) | 🟡 |
| Pause On Headset Disconnect | `pause_on_headset` | Always on (Media3 "becoming noisy") | ✅ |
| Pause On USB DAC connection | `pause_on_usb_connection` | **New:** Pause On USB DAC Connection | 🟡 |
| Respond To Buttons, wired / BT button actions | `enable_headset_controls`, `headset_controls`, `avrcp_controls` | Media session default actions | ⚠️ |
| Strict resume/pause, ignore BT for N s, ignore repeat/shuffle | `follow_pl_exact`, `ignore_bt_sec`, `bt_ignore_repeat_shuffle` | — | ❌ |
| Beep, Beep More, Vibrate | `headset_beep`, `beep_more`, `headset_vibrate` | — | ❌ |
| Disable default long press | `no_android_long_press` | — | ❌ |
| Last processed commands | `commands_history` | — | ❌ |

New connection code: `MadMaxPlayerService.applyConnectionRules()`, prefs in `prefs/PlaybackPreferences.kt`
(`resume_on_headset`, `resume_on_bluetooth`, `pause_on_usb_connection`, all off by default).

---

## What this pass added, file by file

| File | Change |
|---|---|
| `engine/output/AudioAutoConfig.kt` | **New.** Decision rules for Auto-Configure (pure Kotlin) |
| `engine/src/test/.../output/AudioAutoConfigTest.kt` | **New.** 8 tests |
| `engine/output/AudioAutoConfigurator.kt` | **New.** Reads the output, applies the rules, remembers configured devices |
| `engine/services/MadMaxPlayerService.kt` | Calls Auto-Configure on output changes; `applyConnectionRules`; `pausedByOutputLoss` |
| `prefs/AudioPreferences.kt` | `auto_configure_outputs`, `auto_configured_devices` |
| `prefs/PlaybackPreferences.kt` | `resume_on_headset`, `resume_on_bluetooth`, `pause_on_usb_connection` |
| `settings` | Auto-Configure Audio button, Auto-Configure New Outputs, Allowed Sample Rates, 3 connection switches, `refreshPreferences()` |
| `shared/src/main/res/values/strings_audio_engine.xml` | Strings for the above |

**How Auto-Configure decides:** see the KDoc of `AudioAutoConfig`. It fixes a single-rate output (speaker,
most Bluetooth links) to that rate so MadMax's own resampler is used, and follows the track on multi-rate
outputs within the rates they report. Hi-Res is turned on for wired/USB outputs that report more than
16-bit/48 kHz, and dither is turned on whenever output is 16-bit. Bit-perfect is turned on only where it's
supported **and** no EQ or effect is in use. The first time it runs it only records the current output,
so existing users' settings don't change after the update.

## Not covered by this document

Player UI, library, playlists, queue, lyrics, notification, widgets and skins. Those are separate,
non-audio work and need their own comparison.
