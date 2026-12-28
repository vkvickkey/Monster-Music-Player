# MadMax — Complete Audio Settings Audit

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`  
**Audit scope:** All audio preference keys across `AudioPreferences.kt`, `PlaybackPreferences.kt`, `EqualizerPreferences.kt`, `EffectsPreferences.kt`, `OutputProfilePreferences.kt`, UI panels (`SettingsAudioEnginePanel.kt`, `SettingsFadeFocusRows.kt`, `EffectsTabRows.kt`), Kotlin engine/services, and native C++ DSP (`dsp-engine.cpp`, `dither.h`, `resampler/`, `usb_driver/`).

---

## 1. Key Findings: UI-Only, Engine-Only, & Misleading Settings

### UI-Only / Disconnected Settings
- **None confirmed** in the core audio engine after auditing `SettingsAudioEnginePanel.kt`, `SettingsFadeFocusRows.kt`, and `EffectsTabRows.kt`:
  - `DSP_FLOAT64` **is wired** (`AudioProcessorManager.kt:240` → `nativeDspProcessor.setFloat64(...)`). Scope note: Float64 applies to the EQ/Tone biquad cascade; mixer and non-biquad FX remain Float32.
  - `TRACK_GAP_MS` **is wired** (`VirtualAudioSink.kt:345,356` inserts silence frames between tracks).

### Engine-Only (Computed, Pending UI Polish)
- **`AudioAnalysisResult.thirdOctaveDb`** (`ThirdOctaveBands.kt`, added 2026-12-28): 31 ISO 1/3-octave dBFS levels are computed in `AudioAnalyzer.kt` but do not yet have a dedicated 31-band bar-chart view in `AudioAnalysis.kt`. *(Noise floor and multichannel layout labels are already surfaced in `AudioAnalysisViewModel.kt`.)*

### Previously Misleading / Fixed Settings (2026-12-28)
- **`DvcStatusLines`** previously hardcoded `"OpenSL ES Output"` for Wired, Speaker, and Bluetooth regardless of selected backend (`BUG-19` follow-up). **FIXED** to display the active `OutputBackendSupport`-resolved sink, untouched-output skip, and No-DVC headroom state.
- **Play/Pause/Seek Fade defaults** were `0 ms` (off), risking audible clicks on fresh installs. **FIXED** (`PlaybackPreferences.DEFAULT_FADE_DURATION_MS = 250`).

---

## 2. Settings Inventory (Grouped by Poweramp-Style Sections)

| Section | UI Label | Preference Key | Kotlin / C++ Stage | Default | Outputs / Limitations | Affects Audio | Tests / Device |
|---|---|---|---|---|---|---|---|
| Audio Engine | Decoder | `audio_decoder` | `DecoderPolicy` → `AppExtractorsFactory` / Media3 | `AUTOMATIC` | All; ALAC needs FFmpeg ext. | Yes | `DecoderPolicyTest` / `NOT TESTED` |
| Audio Engine | Fallback to SW decoder | `fallback_to_sw_decoder` | `MadMaxPlayerService` retry | `true` | All | Yes | Unit / `NOT TESTED` |
| Audio Engine | DSP Bypass | `dsp_bypass` | `MadMaxAudioSink.runChain` | `false` | All except DoP/bit-perfect | Yes | Contract / `NOT TESTED` |
| Audio Engine | 64-bit DSP | `dsp_float64` | `AudioProcessorManager:240` → `dsp-engine.cpp` | `true` | EQ/Tone biquads only (mixer Float32) | Yes | Unit / `NOT TESTED` |
| Audio Output | Output Backend | `output_sink` | `OutputBackendSupport` → `MadMaxAudioSink` | `SINK_OPENSL` | `OpenSL ES`, `AAudio` (API 26+), `Oboe`, `AudioTrack` | Yes | `OutputBackendSupportTest`, `OutputSinkSelectionTest` / `NOT TESTED` |
| Audio Output | Output Buffer | `output_buffer_mode` | `OutputBuffer` → `oboe`/`aaudio` | `200 ms` | `40/60/80/120/200/300/500 ms` (no separate buffer count knob) | Yes | Unit / `NOT TESTED` |
| Audio Output | Output Format | `output_pcm_format` | `OutputPcmFormat` → `pcm_convert.h` | `FLOAT` | `FLOAT`/`16`/`24`/`32` int; fallback to float if refused | Yes | Unit / `NOT TESTED` |
| Audio Output | Sample Rate | `output_sample_rate` | `SampleRatePolicy` / `OutputPolicy` | `FOLLOW_TRACK` | All; BT/HAL may resample | Yes | Unit / `NOT TESTED` |
| Audio Output | Allowed Sample Rates | `allowed_sample_rates` | `SampleRatePolicy` | All (`0x3FF`) | Hardware-dependent | Yes | Unit / `NOT TESTED` |
| Audio Output | Bit-Perfect | `bit_perfect` | `BitPerfectRules` / `SharedAudioMixer` | `false` | USB exclusive & int16 AudioTrack only | Yes | `BitPerfectRulesTest` / `NOT TESTED` |
| Audio Output | USB DAC Direct | `is_usb_dac` | `madmax_usb_dac.cpp` / `usb_iso_stream.cpp` | `false` | UAC1/UAC2 USB DACs only | Yes | Routing contract / `NOT TESTED` |
| Audio Output | DSD Output Mode | `dsd_output_mode` | `DsdExtractor` / `DopRoute` / `NativeDsdPacker` | `PCM` | DoP/Native require USB DAC | Yes | 9 DSD/DoP suites / `NOT TESTED` |
| Audio Output | Allow System Effects | `allow_system_effects` | `SystemEffectsBridge` | `false` | AudioTrack output only | Yes | Unit / `NOT TESTED` |
| DVC | Enable DVC | `dvc_enabled` | `PlaybackVolumeManager` → `VolumeFadeProcessor` | `false` | Skipped on untouched output / BT if off | Yes | `DvcStatusLinesTest` / `NOT TESTED` |
| DVC | DVC on Bluetooth | `dvc_bluetooth` | `PlaybackVolumeManager` | `false` | Conflicts w/ BT Absolute Volume | Yes | `DvcStatusLinesTest` / `NOT TESTED` |
| DVC | DVC Key Step | `dvc_key_step` | `PlaybackVolumeManager` (0..100 scale) | `5` | `1/2/3/5/10` per key press | Yes | Unit / `NOT TESTED` |
| DVC | No-DVC Headroom | `no_dvc_headroom_db` / `_auto` / `_bypass` | `VolumeFadeProcessor` / `EqHeadroom` | `-6.0 dB` | Active only when DVC off & not untouched | Yes | `NoDvcHeadroomTest` / `NOT TESTED` |
| Equalizer | EQ Enabled / Mode | `eq_enabled`, `eq_mode` | `EqualizerManager` → `dsp-engine.cpp` | `true` / `graphic` | All non-bypassed | Yes | Unit / `NOT TESTED` |
| Equalizer | Graphic Band Count | `eq_graphic_band_count` | `GraphicEqLayout` | `10` | `5/10/15/20/31` ISO bands | Yes | Unit / `NOT TESTED` |
| Equalizer | Parametric Bands | `eq_peq_bands_raw` | `EqualizerManager` → `dsp-engine.cpp` | null | ≤64 bands, 8 shapes, Float64 | Yes | Unit / `NOT TESTED` |
| Equalizer | Per-Track EQ Preset | `eq_per_track_bindings` | `TrackEqBindings` → `MadMaxPlayerService` | `""` | Kept on audio reset; transient override | Yes | `TrackEqBindingsTest` / `NOT TESTED` |
| Equalizer | Master Preamp | `eq_preamp_db` | `dsp-engine.cpp` | `0.0 dB` | `−15..+15 dB` | Yes | Unit / `NOT TESTED` |
| Tone & Musical Balance | Bass / Treble Shelf | `eq_bass_*`, `eq_treble_*` | `dsp-engine.cpp` | `0 dB`, 90 Hz / 10 kHz, Q `0.71` | All non-bypassed | Yes | Unit / `NOT TESTED` |
| Tone & Musical Balance | Musical Balance | `effects_mb_{beat,bass,harmony,melody}_db` | `dsp-engine.cpp` | `0 dB` each | `−12..+12 dB`; 0 = bypass | Yes | `MusicalBalanceTest` / `NOT TESTED` |
| Stereo & Spatial | Stereo Width / Mono / Balance / Swap / Crossfeed | `player_stereo_width`, `mono_output`, `player_balance`, `channel_swap`, `crossfeed` | `dsp-engine.cpp` | `1.0`, `false`, `0f`, `false`, `false` | 20 ms glide transitions | Yes | Contract / `NOT TESTED` |
| Effects | Reverb + Presets | `eq_reverb_{mix,decay,damp,size}` + `ReverbPresets` | `dsp-engine.cpp` (Freeverb) | Off (`0f`) | 7 presets added 2026-12-28 | Yes | `ReverbPresetsTest` / `NOT TESTED` |
| Effects | Bass Enhance / Clarity / Spatial / Tape | `effects_bass_enhance_*`, `effects_clarity_*`, `effects_spatial_*`, `player_tape_saturation_drive` | `dsp-engine.cpp` | Off / `0` | Soft-gated bass enhance (BUG-10) | Yes | Unit / `NOT TESTED` |
| Loudness & Dynamics | Loudness Compensation | `effects_loudness_enabled`, `effects_loudness_level` | `EffectsTabRows` → `dsp-engine.cpp` | Off / `60` | ISO 226 shelves (BUG-12) | Yes | Unit / `NOT TESTED` |
| Loudness & Dynamics | Volume Leveler | `effects_leveler_*` | `dsp-engine.cpp` | Off / `50` / `-18 dB` | AGC w/ `levelerInputGain` | Yes | Unit / `NOT TESTED` |
| Loudness & Dynamics | Compressor (Night Mode) | `equalizer_night_mode_enabled`, `comp_*` | `NightModeProcessor` | Off | Stereo-linked DRC | Yes | Unit / `NOT TESTED` |
| Loudness & Dynamics | Output Limiter | `output_limiter`, `limiter_ceiling`, `limiter_release` | `dsp-engine.cpp` | `true`, `-0.3 dBFS` | 1.5 ms look-ahead + `PeakGuard` | Yes | Contract / `NOT TESTED` |
| Resampler & Dither | Resampler Engine / Quality / Phase / Cutoff | `resampler_{type,quality,phase,cutoff}` | `native_resampler`, `soxr`, `swr` | SoX, High, Linear, `0.99` | All resampled routes | Yes | Contract / `NOT TESTED` |
| Resampler & Dither | Dither | `dither`, `dither_type` | `jni/output/dither.h`, `OutputDither.kt` | `true`, TPDF | 16/24-bit int outputs only | Yes | Unit / `NOT TESTED` |
| Playback | Gapless / Rate Switch / Track Gap | `gapless_playback`, `gapless_rate_switch`, `track_gap_ms` | `SharedAudioMixer`, `VirtualAudioSink` | `true`, on, `0 ms` | All | Yes | Unit / `NOT TESTED` |
| Playback | Play / Pause / Seek Fades | `fade_in_duration`, `fade_out_duration`, `seek_fade_duration` | `VolumeFadeProcessor` | **`250 ms`** (updated 2026-12-28) | Smooth fade curves | Yes | Unit / `NOT TESTED` |
| Playback | Crossfade & Skip Silence | `crossfade_*`, `skip_silence*` | `CrossfadePlayerManager` | `true`, `false` (`−60 dB`) | Skipped when bit-perfect | Yes | Unit / `NOT TESTED` |
| Playback | ReplayGain | `eq_auto_replay_gain_enabled`, `eq_replay_gain_*` | `ReplayGainCalculator` → mixer | `true`, `track`, peak on, `0/0 dB` | Skipped when bit-perfect | Yes | Unit / `NOT TESTED` |
| Playback | Speed / Pitch / Lock | `eq_playback_speed`, `eq_pitch`, `eq_pitch_speed_locked` | `SpeedStage` (Sonic) | `1.0×`, `0 st`, `false` | WSOLA only | Yes | `SpeedStageTest` / `NOT TESTED` |
| Audio Info & Analysis | Audio Info / Analysis / Spectrum / MilkDrop | `fft_resolution`, `AudioPipelineSnapshot`, `AudioAnalyzer`, `:milkdrop` | `AudioInfoLabels`, `ThirdOctaveBands`, `visualizer-fft.cpp` | Normal | 31-band chart UI pending | Yes (viz) | `AudioInfoLabelsTest`, `ThirdOctaveBandsTest` / `NOT TESTED` |
| Profiles & Advanced | Per-Output / Per-Device Profiles | `per_output_profiles`, `per_device_profiles` | `OutputProfileManager` | — | Speaker, Wired, BT, USB | Yes | `OutputProfileIdTest` / `NOT TESTED` |
