# MadMax — Complete Proxima UI Audit

**Date:** 2026-12-28 · **Branch:** `feature/phase1-output-engine`  
**Note:** Zero `Felicity` branding strings remain in `shared/src/main/res/values` or `music/src/main/res/layout`. Audio engine & playback services are untouched by UI redesign work.

## 1. Existing Proxima-Inspired System (Already Built)
- **Themes:** 16 themes (5 light + 11 dark + 2 Auto modes) in `ThemeConstants.kt`, `ThemeManager.kt`.
- **Accents:** 68 original gradient accent pairs (`core/ui/GradientAccentCatalog.kt`, tested) + 15 legacy accents.
- **Customization:** `core/ui/ProximaOptions.kt`, `preferences/ProximaPreferences.kt` (`Zenith`/`Lynx`, gradient strength/direction, artwork corners, button style/size, seek style, nav style, library icon tiles, mini-player shape).
- **Primary Proxima Player:** `music/src/main/java/com/madmax/player/ui/player/ProximaPlayer.kt` (routed via `PlayerStyles.kt` when `Skins.PLAYER_PROXIMA` is active).
- **Home (`SimpleHome`):** `AdapterSimpleHome.kt` applies `bg_proxima_row` & `applyProximaIconTile` (partial).
- **Mini Player:** `MiniPlayer.kt` wires `MINI_PILL` shape (partial).

## 2. Full Screen & Legacy Component Inventory
- **28 Panels** (`music/src/main/java/com/madmax/player/ui/panels/`): `AlbumArtists`, `Albums`, `AlwaysSkipped`, `ArtFlow`, `ArtFlowCoverCache`, `Artists`, `Bookmarks`, `Composers`, `EffectsTabRows`, `Equalizer`, `Favorites`, `Folders`, `FoldersHierarchy`, `Genres`, `Lyrics`, `Milkdrop`, `MixPanel`, `MostPlayed`, `MostSkipped`, `PlayingQueue`, `Playlists`, `Preferences`, `RecentlyAdded`, `RecentlyPlayed`, `Search`, `Selections`, `Songs`, `Year`.
- **Home Implementations:** `SimpleHome` (partial Proxima), `ArtFlowHome`, `TiledHome`, `BaseHomeFragment`.
- **Legacy Player Implementations (routed in `PlayerStyles.kt`):** `PlayerFaded`, `CarouselPlayer`, `PlayerFullArt`, `PlayerCard`, `SimplePlayer` (kept intact until `:music` compiles cleanly on a same-drive Gradle cache and user approves deleting alternative player styles).
