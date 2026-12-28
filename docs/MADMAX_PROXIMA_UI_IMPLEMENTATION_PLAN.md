# MadMax — Proxima UI Implementation Plan

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

| Phase | Scope | Priority | Status |
|---|---|---|---|
| **Phase 1 — Foundation** | 16 themes, 68 gradient accents, `ProximaOptions` / `ProximaPreferences`, `Zenith`/`Lynx` `ProximaPlayer` | **P0** | **DONE** |
| **Phase 2 — Audio Info & Settings Data** | Backend-aware DVC status, 5–32 band EQ, per-track EQ picker, reverb presets, 80–99% cutoff, multichannel labels, noise floor | **P0** | **DONE (2026-12-28)** |
| **Phase 3 — Home & Library Unification** | Migrate `Dashboard`, `ArtFlowHome`, `TiledHome`, Songs/Albums/Artists/Folders/Playlists to shared `bg_proxima_row` & icon tiles | **P1** | Pending |
| **Phase 4 — Queue, Lyrics & Equalizer Visuals** | Unify queue/lyrics typography and add 31-band ISO bar chart (`ThirdOctaveBands`) to `AudioAnalysis.kt` | **P1** | Pending |
| **Phase 5 — Settings & Dialogs Polish** | Reorganize settings into 12 clean sections; unify bottom sheets, dialogs & mini-player styles | **P2** | Pending |
| **Phase 6 — Device & Accessibility QA** | Small screen, landscape, dark/light, font scaling, rotation, TalkBack on physical devices | **P1** | `NOT TESTED` (no ADB device) |
