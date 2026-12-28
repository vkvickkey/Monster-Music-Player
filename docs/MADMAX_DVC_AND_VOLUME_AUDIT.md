# MadMax — DVC and Volume Management Audit

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

## Architecture (Android-Compatible, No Shizuku)
All core DVC policy and gain math live in `core/dsp/DvcPolicy.kt` (unit-tested in `DvcPolicyTest.kt`) and are executed by `PlaybackVolumeManager.kt` on the post-mix `VolumeFadeProcessor`:
- **Conditional activation:** `DvcPolicy.shouldBeActive(dvcEnabled, dvcBluetoothEnabled, isBluetooth, untouchedOutput)`.
- **Gain curve:** `0` = mute, `1..100` = `−60 dB .. +boost dB` (linear in dB).
- **Android 15+ compensation:** `DVC_COMPENSATE_VOLUME` adds `+6.0 dB` only when `SDK_INT >= 35`, limiter-protected.
- **Smooth EQ at high volume:** `EqHeadroom.reductionDb()` restores EQ headroom smoothly near full scale.
- **No-DVC headroom:** Per-output fixed (`0` to `−12 dB`, default `−6.0 dB`), Auto, or Bypass via `EqHeadroom`.
- **Safe transition:** On enable/output switch, digital gain snaps **first** and system `STREAM_MUSIC` pins to max `400 ms` later (`PIN_DELAY_MS`). On disable/detach/switch, `restoreSystemVolume()` restores the saved per-output system index (`DVC_SAVED_SYSTEM_VOLUME`).
- **USB DAC volume safety:** `DvcPolicy.resolveUsbVolumeMode()` selects hardware volume only when the DAC exposes a Feature Unit control (otherwise software volume); transient 0 dB reset removed (BUG-03); `USB_RESET_VOLUME` restores volume on release (default `true`).
- **No Shizuku:** Experimental Shizuku-based Bluetooth absolute-volume overrides are intentionally omitted for safety and standard Android compatibility.
