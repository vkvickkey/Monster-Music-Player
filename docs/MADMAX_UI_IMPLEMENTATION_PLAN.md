# MadMax UI Implementation Plan

Prioritized execution order grounded in actual repository architecture (XML + Fragments + ViewBinding + Hilt + `ThemeManager` + `core/ui` + `decorations`).

1. **Design system & theme foundation — DONE**
   - 68 original two-tone gradient accent presets (`GradientAccentCatalog.kt`) + diagonal swatches (`AdapterAccentColors.kt`).
   - 16 background themes (+ Follow System & Day/Night) (`ThemeConstants.kt`, `ProximaBackgroundThemes.kt`, `ThemeManager.kt`, `ThemeUtils.kt`, `AdapterTheme.kt`).
   - `Zenith` / `Lynx` player layout toggle (`ProximaOptions.kt`, `ProximaPreferences.kt`, `ProximaPlayer.kt`).
2. **App shell, Mini Player & Home — PARTIAL (SimpleHome List + Grid + MiniPlayer DONE)**
   - `SimpleHome` List & Grid now share `bg_proxima_row` + `LIBRARY_ICONS` tile shape under `SKIN_PROXIMA`.
   - `MiniPlayer` already honors `MINI_PILL` vs `MINI_APP` (`decorations/.../MiniPlayer.kt:828,3122`).
   - Next: unify `Dashboard`, `ArtFlowHome`, `TiledHome`, and fix deprecated bar-color calls in `BaseActivity.kt`.
3. **Complete Music Library** — polish `Songs`, `Albums`, `Artists`, `Folders`, `FoldersHierarchy`, `Genres`, `Playlists`, and detail pages with consistent Proxima card/icon/pill tokens.
4. **Now Playing & Player Styles** — extend `ProximaPlayer` theme-aware gradient tinting and offer consistent Proxima option hooks across alternate players.
5. **Queue, Playlists & Lyrics** — refine `PlayingQueue`, `Lyrics`, `LyricsSearch`, `LrcEditor` spacing, highlights, and current-line typography.
6. **Equalizer & DSP UI** — linear EQ / spectrum visual polish connected to the existing C++ DSP engine.
7. **Audio Info & Audio Engine — DONE** (`Upsampling`/`Downsampling`, `Volume Control` with `-6.0 dB` No-DVC, single `OpenSL ES Output`).
8. **Settings & Customization Studio** — live preview screen with Apply/Cancel/Reset and JSON preset import/export.
9. **Widgets, Notifications & Remaining Dialogs** — add Compact/Standard/Large/Minimal widgets, align dialog/menu styling, clean up the last 2 hardcoded hex values.
10. **On-device verification** — install `music-foss-debug.apk` on real hardware and verify every screen, theme transition, and audio path.
