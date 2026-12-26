# MadMax Proxima-Inspired Design System

**Status:** Core tokens implemented (Phase 2). Original MadMax assets and values only (no proprietary Proxima assets or code).

## 1. Color System
- **16 Background Themes** (`ThemeConstants.kt`, `ThemeManager.kt`):
  - **Light (5):** `Light`, `SoapStone`, `Album Art Light`, `Material You Light` (API 31+), `High Contrast Light`
  - **Dark (11):** `Dark` (`#1B1B1B`), `AMOLED` (`#000000`), `Oil`, `Slate`, `Album Art Dark`, `Material You Dark` (API 31+), `High Contrast Dark`, **`Obsidian` (`#0E0F12`)**, **`Velvet Night` (`#161018`)**, **`Deep Ocean` (`#0D151A`)**, **`Forest Dusk` (`#101613`)**
  - **Auto Modes (2):** `Follow System`, `Day / Night`
- **68 Original Gradient Accent Presets** (`core/src/main/java/com/madmax/player/core/ui/GradientAccentCatalog.kt`):
  - Organized across warm reds/corals, oranges/ambers/golds, greens/limes/mints, cyans/aquas/blues, indigos/violets/purples, pinks/magentas/roses, and signature duotones/monochromes.
  - All 68 presets are opaque ARGB pairs rendered as full-width diagonal (`TL_BR`) gradients in `AdapterAccentColors`.
  - Plus 15 legacy accents (`MadMax`, `AlbumArt`, `MaterialYouAccent`, etc.) preserved for backward compatibility.

## 2. Player & Skin Options (`ProximaOptions.kt` / `ProximaPreferences.kt`)
- **Player layout:** `Zenith` (full artwork) | `Lynx` (minimal compact)
- **Gradient strength:** Soft | Medium | Strong
- **Gradient direction:** Vertical | Diagonal | Radial
- **Artwork corners:** Square (`0dp`) | Small (`12dp`) | Medium (`24dp`) | Large (`48dp`)
- **Transport button style:** Circles | Rounded squares | Play only | Plain
- **Transport button size:** Small | Medium | Large
- **Seek bar style:** Wave | Line
- **Bottom navigation style:** Floating | Full width | Transparent
- **Library icon tiles:** Rounded squares | Circles | Plain
- **Mini player shape:** Pill | App corners

## 3. Typography & Spacing
- Default font: `inter` (app-wide via `AppearancePreferences`)
- Audio quality badge (`pcm_info`): `Typeface.MONOSPACE`, `11sp`
- Player title: `22sp` bold centered with ellipsis
- Key player gaps: `12dp` title-to-artist, `16dp` artist-to-badge, `24dp` artwork corner radius (default Zenith)
