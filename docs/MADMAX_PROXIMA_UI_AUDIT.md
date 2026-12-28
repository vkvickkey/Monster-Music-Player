# MadMax — Proxima UI Audit

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`  
**Reference:** `com.poweramp.v3.proxima_2.7.4.9_53.apk_Decompiler.com.zip` (Poweramp skin package, not standalone player source). Clean-room visual reference only — zero proprietary assets/code/strings copied.

## Existing Proxima-Inspired Implementation in MadMax
- **Design System & Tokens:** `docs/MADMAX_PROXIMA_DESIGN_SYSTEM.md`, `ThemeConstants.kt`, `ThemeManager.kt` (16 themes: 5 light + 11 dark + Auto modes).
- **Gradient Accents:** `core/ui/GradientAccentCatalog.kt` (68 original gradient accent pairs + 15 legacy accents; tested in `GradientAccentCatalogTest.kt`).
- **Skin Customization Options:** `core/ui/ProximaOptions.kt`, `preferences/ProximaPreferences.kt` (`Zenith`/`Lynx` layout, gradient strength/direction, artwork corners, transport button style/size, seekbar style, nav style, library icon tiles, mini-player shape).
- **Player & Home Integration:** `ProximaPlayer.kt`, `MiniPlayer.kt` (`MINI_PILL` wired), `AdapterSimpleHome.kt` (`bg_proxima_row`, `applyProximaIconTile`).

## Screens Status
| Screen | Status | Next Work |
|---|---|---|
| Theme / Accents / `ProximaPlayer` | **DONE** | Verify on real screen sizes & landscape |
| Home (`SimpleHome`) & Mini Player | **PARTIAL** | Unify `Dashboard` / `ArtFlowHome` / `TiledHome` and remaining player styles |
| Library & Detail Pages | **PENDING** | Apply unified `Proxima` row/tile/spacing tokens |
| Queue & Lyrics | **PENDING** | Unify typography, artwork glow & active-track styling |
| Equalizer | **PARTIAL** | C++ DSP & 5–32 band layouts done; visual overhaul pending |
| Audio Settings & Audio Info | **DONE (core)** | Consolidate into unified 12-section design; render 31-band analysis chart |
| Dialogs / Widgets / Customization Studio | **PENDING** | Unify remaining sheets/dialogs and add live-preview studio |
