# MadMax UI Issues Report

**Audit Date:** 2026-12-26
**Scope:** Real automated & manual source scan of `D:\22\code\zmax\repos\Monster-Music-Player` (`music/`, `theme/`, `preferences/`, `core/`, `decorations/`, `shared/`).

## Verified Healthy Areas (Not Broken)
- **Hardcoded hex colors in XML layouts:** Only **2** across all **225** layout files (`fragment_milkdrop.xml`, `adapter_home_artflow.xml`). All other layouts already inherit from `ThemeManager` custom theme views.
- **Legacy `"Felicity"` strings in user-facing UI/code:** **0** found in `music/src/main` and `shared/src/main/res/values`.
- **Unfinished `TODO()` / `FIXME` / `NotImplementedError` stubs in `music/src/main/java`:** **0** found.
- **Mini Player skin option (`ProximaPreferences.MINI_PLAYER`):** **Verified wired** in `decorations/.../MiniPlayer.kt:828` and `:3122` (switches between pill and app corners live).
- **Audio Info `Volume Control`, `Upsampling`/`Downsampling`, `OpenSL ES Output`:** **Implemented and unit-tested** (640 / 640 passing).

## Confirmed Issues Found & Status

| # | Severity | Area / File | Issue | Status |
|---|---|---|---|---|
| 1 | Medium | `adapters/home/main/AdapterSimpleHome.kt` | **Grid Home** (`GridHolder`) did not apply Proxima's rounded card background (`bg_proxima_row`) or `ProximaPreferences.getLibraryIcons()` tile shape — only List Home (`SimpleHolder`) did. | **Fixed (Phase 3)** — both List & Grid share `applyProximaIconTile` and `bg_proxima_row` under `SKIN_PROXIMA`. |
| 2 | Medium | `music/src/main/java/com/madmax/player/extensions/activities/BaseActivity.kt:654-657` | Deprecated `statusBarColor`, `navigationBarColor`, and `navigationBarDividerColor` warnings on compile (Android 15+ edge-to-edge). | Open (Phase 3/13 — requires API-level testing on Android 15). |
| 3 | Medium | `music/src/main/res/drawable/bg_proxima_dark_gradient.xml` | Static dark gradient (`#1A1A1A → #0D0D0D`); does not dynamically track `Obsidian` / `Velvet Night` / `Deep Ocean` / `Forest Dusk` base colors outside `BasePlayerFragment`. | Open (Phase 5). |
| 4 | Medium | `music/src/main/java/com/madmax/player/ui/home/` | Multiple Home fragments (`SimpleHome`, `Dashboard`, `ArtFlowHome`, `TiledHome`) have uneven Proxima card adoption — only `SimpleHome` uses `adapter_home_simple_proxima.xml`. | Open (Phase 3b). |
| 5 | Medium | `music/src/main/java/com/madmax/player/ui/player/` | 6 separate player fragments exist; `SKIN_PROXIMA` routes to `ProximaPlayer` (`Zenith` / `Lynx`), while other player styles do not inherit all `ProximaPreferences` knobs. | Open (Phase 5). |
| 6 | Low | `music/src/main/java/com/madmax/player/widget/BlurWidgetProvider.kt` | Only **1** Android home screen widget style (`widget_blurred.xml`) exists; Compact/Standard/Large/Minimal variants missing. | Open (Phase 11). |
| 7 | Low | `music/src/main/java/com/madmax/player/extensions/fragments/SettingsAppearancePanel.kt` | Proxima options are shown as popup rows rather than a unified live-preview Customization Studio with preset import/export. | Open (Phase 10). |
| 8 | Low | `music/src/main/res/layout/fragment_milkdrop.xml`, `adapter_home_artflow.xml` | 1 hardcoded hex color each. | Open (Phase 12). |
| 9 | Low | On-device verification | No ADB device connected in this environment — visual appearance, animation smoothness, and audio listening checks are **NOT TESTED**. | Blocked (requires device). |
