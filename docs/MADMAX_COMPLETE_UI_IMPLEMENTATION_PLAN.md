# MadMax — Complete UI Implementation Plan

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`

| Phase | Work | Target Files | Status |
|---|---|---|---|
| **0 — Unblock `:music` Build** | Put `GRADLE_USER_HOME` on `D:` so Glide's KSP indexer stops failing on `C:\` vs `D:\` cross-drive paths | Environment (`GRADLE_USER_HOME=D:\22\tools\gradle-home`) | **Required first** |
| **1 — Design System (Done)** | 16 themes, 68 gradient accents, `ProximaOptions` / `ProximaPreferences`, `ProximaPlayer` (`Zenith`/`Lynx`) | `GradientAccentCatalog.kt`, `ProximaOptions.kt`, `ProximaPlayer.kt` | **DONE** |
| **2 — Home Unification** | Apply `bg_proxima_row`, icon tiles & spacing tokens to `ArtFlowHome`, `TiledHome`, and `SimpleHome`; optionally retire unused home variants | `AdapterArtFlowHome.kt`, `AdapterSpannedHomeTiles.kt`, `SimpleHome.kt` | Pending |
| **3 — Default & Single Player** | Default `UserInterfacePreferences` to `Skins.PLAYER_PROXIMA` and optionally remove `PlayerFaded`, `CarouselPlayer`, `PlayerFullArt`, `PlayerCard`, `SimplePlayer` after verifying zero external references | `PlayerStyles.kt`, legacy player XML/KT files | Pending |
| **4 — Library & Detail Screens** | Unify all 28 panel screens (`Songs`, `Albums`, `Artists`, `Folders`, `Playlists`, `PlayingQueue`, `Lyrics`, `Search`, etc.) with shared Proxima typography/rows | `ui/panels/*.kt`, `adapters/ui/` | Pending |
| **5 — Equalizer & Analysis Visuals** | Modernize EQ sliders/knobs/spectrum & render 31-band ISO bar chart (`ThirdOctaveBands`) in `AudioAnalysis.kt` | `Equalizer.kt`, `EffectsTabRows.kt`, `AudioAnalysis.kt` | Pending |
| **6 — Settings & Dialogs** | Reorganize Audio Settings into 12 clean sections; unify bottom sheets/dialogs/widgets | `SettingsAudioEnginePanel.kt`, `SettingsFadeFocusRows.kt`, `dialogs/` | Pending |
| **7 — Device QA & Final APK** | Capture real screenshots (small/normal/tablet, portrait/landscape, light/dark), run full regression, build signed APK | Physical Android device + `:music:assembleFossDebug` / `Release` | `NOT TESTED` |
