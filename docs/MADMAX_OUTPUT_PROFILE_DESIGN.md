# MadMax — Output Profile Design

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

## Profile Categories (Exact 4)
- **Headphones (`WIRED`)** — wired headset/headphones, USB headset, line/aux out.
- **Speaker (`SPEAKER`)** — built-in speaker & default fallback.
- **Bluetooth (`BLUETOOTH`)** — A2DP, BLE headset/speaker/broadcast (supports per-device CRC32 IDs without storing MAC addresses).
- **USB DAC (`USB_DAC`)** — direct USB audio devices (`libusb 1.0.30`).

*(Chromecast and a separate `Other` category are intentionally excluded per design requirements.)*

## Stored Fields Per Profile (`OutputProfilePreferences.kt`)
- **Output Driver:** `out_sink` (`OpenSL ES`, `AAudio`, `Oboe`, `AudioTrack`)
- **Sample Rate & Allowed Rates:** `out_sample_rate`, `ALLOWED_SAMPLE_RATES`, `out_prefer_base_rate`
- **Sample Format:** `out_pcm_format` (`FLOAT`, `16`, `24`, `32`), `out_hires_float`, `DSP_FLOAT64`
- **Buffer Size:** `out_buffer_mode` (`40 / 60 / 80 / 120 / 200 / 300 / 500 ms`)
- **Volume Type & Sync:** `USB_VOLUME_MODE`, `USB_RESET_VOLUME`, `dvc_enabled`, `dvc_volume`, `dvc_max_boost`, `dvc_smooth_eq`, `DVC_COMPENSATE_VOLUME`
- **Headroom:** `no_dvc_headroom_db`, `no_dvc_headroom_bypass`
- **EQ & DSP:** `eq_enabled`, `eq_mode`, `eq_preamp_db`, `eq_bass_db`, `eq_treble_db`, `eq_bands`, `eq_peq`, `EQ_LAST_PRESET_ID`, `GRAPHIC_BAND_COUNT`, `GRAPHIC_GAINS_KEY_PREFIX`, `effects_*`, resampler, dither, limiter, ReplayGain, DSD mode/rate/`DSD_REMASTER`
- **Bypass & Focus:** `DSP_BYPASS`, `pause_on_duck`, `IGNORE_AUDIO_FOCUS`, `DUCK_LEVEL`

## Truthfulness Rule
Profiles store **requested** preferences only. Actual active backend, sample rate, bit depth, format fallback, and hardware limitations are reported strictly from the running driver via `RequestedActual`, `StageStatus`, `RoutedDevice`, and `OutputBackendSupport`.
