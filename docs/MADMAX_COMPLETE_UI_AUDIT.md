# MadMax Music Player — Complete UI Audit

**Repository:** `D:\22\code\zmax\repos\Monster-Music-Player`
**UI Framework:** Android XML layouts + Fragments + ViewBinding + Hilt + centralized `ThemeManager` (`theme/` module) + `core/ui` pure Kotlin tokens
**Total layouts (`music/src/main/res/layout/`):** 225 XML files
**Active Audio Engine (preserved untouched):** `MadMaxPlayerService.kt`, `MadMaxAudioSink.kt`, `SharedAudioMixer.kt`, `dsp-engine.cpp`, FFmpeg, SoX (`libsoxr`), `OpenSL ES Output`

## 1. Existing Screens & Modules Audited

| Area | Existing Files | Current Status |
|---|---|---|
| **Design System & Themes** | `ThemeManager.kt`, `ThemeUtils.kt`, `ThemeConstants.kt`, `DarkTheme.java`, `LightTheme.java`, `AMOLED.java`, `Slate.java`, `Oil.java`, `SoapStone.java`, `AlbumArtDark.kt`, `AlbumArtLight.kt`, `MaterialYouDark.kt`, `MaterialYouLight.kt`, `HighContrastDark.java`, `HighContrastLight.java` | **Upgraded (Phase 2):** 16 background themes (+ `Obsidian`, `Velvet Night`, `Deep Ocean`, `Forest Dusk`) + Follow System + Day/Night |
| **Accent Colors** | `GradientAccentCatalog.kt`, `ThemeManager.kt`, `AdapterAccentColors.kt`, `AccentColors.kt` | **Upgraded (Phase 2):** 15 legacy accents + **68 original gradient accent presets** with full-width diagonal gradient swatches |
| **Proxima Options** | `ProximaOptions.kt`, `ProximaPreferences.kt`, `SettingsAppearancePanel.kt` | **Upgraded (Phase 2):** 10 live knobs including **Player layout (`Zenith` / `Lynx`)** |
| **Home Screens** | `SimpleHome.kt`, `Dashboard.kt`, `ArtFlowHome.kt`, `TiledHome.kt` | Partial (`adapter_home_simple_proxima.xml` exists; unify all remaining home variants) |
| **Library Screens** | `Songs.kt`, `Albums.kt`, `Artists.kt`, `AlbumArtists.kt`, `Folders.kt`, `FoldersHierarchy.kt`, `Genres.kt`, `Year.kt`, `Composers.kt`, `Playlists.kt`, `Favorites.kt`, `RecentlyPlayed.kt`, `RecentlyAdded.kt`, `MostPlayed.kt`, `MostSkipped.kt`, `AlwaysSkipped.kt`, `Bookmarks.kt`, `MixPanel.kt`, `Selections.kt`, `ArtFlow.kt` | Working with `ThemeManager`; full visual polish pending (Phase 4) |
| **Detail Pages** | `AlbumPage.kt`, `ArtistPage.kt`, `AlbumArtistPage.kt`, `FolderPage.kt`, `GenrePage.kt`, `PlaylistPage.kt`, `YearPage.kt`, `ComposerPage.kt` | Working; pending unified Proxima header/spacing polish (Phase 4) |
| **Now Playing** | `ProximaPlayer.kt` (`fragment_player_proxima.xml`, `layout-land/`), `SimplePlayer.kt`, `PlayerCard.kt`, `PlayerFullArt.kt`, `PlayerFaded.kt`, `CarouselPlayer.kt` | **Upgraded (Phase 2):** `ProximaPlayer` supports live `Zenith` / `Lynx` layout switching, 24dp corners, monospace pill, large plain transport |
| **Queue & Lyrics** | `PlayingQueue.kt`, `Lyrics.kt`, `LyricsSearch.kt`, `LrcEditor.kt` | Working; pending visual refinement (Phase 6) |
| **Equalizer & DSP** | `Equalizer.kt`, `EqualizerPresets.kt`, `EffectsTabRows.kt`, `Milkdrop.kt` | Working with real C++ DSP; linear EQ / spectrum skin refinement pending (Phase 7) |
| **Audio Info & Engine** | `AudioPipelineDialog.kt`, `AudioInfoStages.kt`, `LevelMeterView.kt`, `SettingsAudioEnginePanel.kt`, `AudioSubPanel.kt` | **Updated:** Poweramp-style `Upsampling`/`Downsampling`, `Volume Control` (`-6.0 dB` No-DVC), single `OpenSL ES Output` |
| **Settings & Customization** | `Appearance.kt`, `AudioEngine.kt`, `Behavior.kt`, `Configuration.kt`, `Library.kt`, `UserInterface.kt`, `Accessibility.kt`, `About.kt`, `Themes.kt`, `AccentColors.kt`, `TypeFaces.kt`, `PanelVisibility.kt`, `Language.kt`, `MusicFolders.kt`, `ArtistWhitelist.kt` | Working; unified Customization Studio with live preview pending (Phase 10) |
| **Widgets & Notifications** | `BlurWidgetProvider.kt`, `BaseWidgetProvider.kt`, `WidgetActionReceiver.kt`, `PlaybackErrorNotifier.kt` | Single widget (`widget_blurred.xml`); additional widget styles pending (Phase 11) |
| **Dialogs & Menus** | 45 dialog classes (`dialogs/`) + `dialog_*.xml` | Functional; systematic styling pass pending (Phase 12) |

## 2. Architecture Decision
Keep **XML + Fragments + ViewBinding + `ThemeManager`** rather than rewriting into Jetpack Compose. Every screen already observes `ThemeManager` and `SharedPreferences`, allowing consistent incremental upgrades with **zero playback interruptions** and **zero risk to the C++ audio engine**.
