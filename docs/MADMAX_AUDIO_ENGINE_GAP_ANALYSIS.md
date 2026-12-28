# MadMax — Audio Engine Gap Analysis (Updated)

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

| Priority | Gap | Status |
|---|---|---|
| **P0** | Real-device validation (speaker, wired, BT, USB DAC, Android 10–16) | `NOT TESTED` (no ADB device) |
| **P1** | 31-band analysis bar-chart UI (`ThirdOctaveBands` data layer ready) | Pending UI |
| **P1** | Fix Windows cross-drive Gradle cache (`GRADLE_USER_HOME` on `D:`) for `:music` APK build | Pending env |
| **P2** | Per-Album / Per-Folder EQ auto-assignment | Pending |
| **P2** | Embedded CUE tags & standalone raw `.dts`/`.thd`/`.truehd` FFmpeg demuxers | Pending |
| **P2** | Non-USB output reconfiguration delay (only if real-device testing shows pops) | Deferred |
| **P2** | Full-chain Float64 beyond EQ/Tone biquads & formant-preserving time-stretch | Deferred |
| **Out of scope** | Chromecast (closed Google Cast SDK), Shizuku BT AbsVol hack, vendor hidden HD APIs | Excluded by design |
