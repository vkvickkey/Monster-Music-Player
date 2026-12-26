# MadMax — Poweramp-style UI: done, not done, next (2026-12-24)

What this is: one plan for making MadMax look and work like Poweramp, with the real MadMax
file names. Nothing here is phone-tested yet; every item stays 🟡 until it is.

Rules that hold for every step:
- **Own drawing, same layout ideas.** Poweramp's screen layout, order of controls and
  gestures can be followed. Its code, icons, images, fonts, skin files and strings are not
  copied (`D:\22\code\zmax\apk` is used only to read screen and setting names). So MadMax will
  feel like Poweramp but not be pixel-identical.
- **"Remove Felicity" means the look, not the credit.** No "Felicity" text is left anywhere in
  the app's screens (checked: only `NOTICE` and `README.md` name it). MadMax is built on
  Felicity's code under the AGPL licence, so that credit has to stay in `NOTICE`/`README.md`.
  What goes is the Felicity-era *look*: the Dashboard/ArtFlow/Tiled home screens and the
  Carousel/Faded/Simple players.
- **Audio stays untouched.** The playback service, decoders, DSP, output and USB code are not
  part of this plan; screens only read and change settings as they do today.
- **Old screens are hidden first, deleted last.** They are removed only after the new ones
  are checked on a phone (step UI-12), so there's always a working fallback.
- **One tool on the UI at a time.** Two programs editing the same layouts at once lose work.

Short names used below:
`J` = `music/src/main/java/com/madmax/player/`, `L` = `music/src/main/res/layout/`,
`DEC` = `decorations/src/main/java/com/madmax/player/decorations/`.

---

## 1. How Poweramp is built vs how MadMax is built

| | Poweramp (`apk/resources/res/layout-sw2dp/activity_main.xml`) | MadMax today |
|---|---|---|
| Start screen | **The player** (`scene_playing`) | A home screen (`J/ui/home/Dashboard.kt` by default; also `SimpleHome`, `TiledHome`, `ArtFlowHome`) |
| Library | Opens over the player (`scene_lib`): a category list, then lists | Panels opened from the home screen (`J/ui/panels/*.kt`) |
| Bottom bar | Library · EQ · Search · Menu on the player (`merge_navbar.xml`) | Only on the new Full Art / Card players (`L/include_player_bottom_bar.xml`) |
| Mini player | In the library (`item_miniplayer.xml`) | Everywhere (`DEC/miniplayer/MiniPlayer.kt`) |
| EQ | Its own scene with tabs: Equalizer, Tone, Reverb, Volume (`merge_eq_*`) | `J/ui/panels/Equalizer.kt` + `L/fragment_equalizer.xml` (pages: EQ, speakers, reverb) |
| Settings | One list (`xml/singlepane.xml`): Look and feel, Audio, Visualization, Album art bg, Album art, Library, Headset/Bluetooth, Lock screen, Misc, General | `J/ui/panels/Preferences.kt` root, panels in `J/extensions/fragments/Settings*Panel.kt` |
| Navigation | One activity, scenes swap in place | One activity (`J/activities/MainActivity.kt`), fragments replace `fragment_container` (`J/extensions/fragments/ScopedFragment.kt` `openFragment()`) |

The biggest single difference is the start screen. The plan below makes the player the start
screen first, then reshapes each screen behind it.

---

## 2. Done already (🟡 = built, not phone-tested)

| Area | What | Files |
|---|---|---|
| Players | "Full Art" and "Card" player styles: big art, left title, thin flat seek bar, format pill, 4-icon bottom bar, star rating, volume row | `J/ui/player/PlayerFullArt.kt`, `PlayerCard.kt`, `L/fragment_player_full_art.xml`, `L/fragment_player_card.xml`, `L/include_player_bottom_bar.xml`, flat bar in `DEC/seekbars/WaveformSeekbar.kt` + `core/.../ui/FlatBar.kt` |
| Players (landscape) | Landscape versions of both — **added by the other tool, not yet committed** | `music/src/main/res/layout-land/fragment_player_full_art.xml`, `fragment_player_card.xml` |
| Ratings | Stars per song | `core/.../library/Rating.kt`, `preferences/.../manager/RatingStore.kt`, `DEC/views/RatingBarView.kt` |
| Library look | Tinted icon tiles in lists | commit `3f04b32` |
| Settings look | Audio menu with sub-screens, rows with dividers | `J/ui/preferences/sub/AudioSubPanel.kt`, `J/extensions/fragments/SettingsAudioEnginePanel.kt` |
| Audio Info | Poweramp-style stages, real buffers, decoder reason, live meter, copy all | `J/dialogs/app/AudioPipelineDialog.kt`, `J/dialogs/app/audioinfo/*`, `L/dialog_audio_state_snapshot.xml` |
| Themes | Light, Dark, AMOLED, follow system, Material You, album-art colours (15 themes, 9 accents) | `theme/src/main/java/com/madmax/player/theme/` |
| EQ presets | Import AutoEQ/PEQ text and FxSound `.fac` files | `J/ui/subpanels/EqualizerPresets.kt` |
| Sleep timer | With fade-out | `J/dialogs/player/SleepTimerDialog.kt` |

## 3. Not done (what makes it still look like the old app)

| # | Missing | Poweramp reference (names only) |
|---|---|---|
| N1 | Player as the start screen; library opened from it | `activity_main.xml` scenes |
| N2 | Library start list: Folders, All songs, Albums, Artists, Genres, Playlists, Queue, … with counts | `merge_item_aa_and_header`, `item_track`, `xml/library_lists.xml` |
| N3 | Song rows: track numbers, disc numbers, second line choice | `library_lists.xml` (`track_num_type`, `track_disc_meta`) |
| N4 | Queue screen: counter header, shuffle/repeat in header, save as playlist | `merge_item_queue_counter`, `xml/library_queue.xml` |
| N5 | EQ screen with tabs Equalizer / Tone / Reverb / Volume, linear sliders with live spectrum | `merge_eq_layout`, `merge_eq_*_tab` |
| N6 | Settings root in Poweramp's order and names | `xml/singlepane.xml` |
| N7 | Player customisation: editable buttons, what a tap/long tap on the title does, "previous restarts song", ±10 s, seek bar style | `xml/ui_player.xml` |
| N8 | Album-art background: blur, gradient, intensity, saturation | `xml/aa_bg.xml` |
| N9 | Theme extras: more accents, font variants, corner rounding, Material You intensity, launcher icon choice | `xml/ui_theme.xml`, `ui_theme_opts.xml`, `ui_icon.xml` |
| N10 | Search screen: history list, clear history | `merge_search_layout`, `item_search_history` |
| N11 | Accessibility: 162 image buttons/images in 69 layouts have no spoken label | — |
| N12 | Old Felicity-era screens still the defaults (Dashboard home, Carousel player) | — |

---

## 4. Next: the steps, in order

Each step is built, unit-tested, committed and listed in `docs/DEVICE_TESTING_CHECKLIST.md`.
The steps can run back to back; the only hard stop is UI-12, which needs a phone.

### UI-1 Player as the start screen (N1, N12)
- New home choice "Player" (`HOME_INTERFACE_PLAYER`) in
  `preferences/.../UserInterfacePreferences.kt`; made the default for new installs, and
  Full Art made the default player style (`PLAYER_INTERFACE_FULL_ART`).
- `J/activities/MainActivity.kt` `showHome()`: when Home is "Player", open the player from
  `J/ui/player/PlayerStyles.kt` as the root fragment (no back-out to an empty screen).
- Bottom bar (`L/include_player_bottom_bar.xml`, handled in `J/extensions/fragments/BasePlayerFragment.kt`):
  Library · Equalizer · Search · Menu, like Poweramp.
- Mini player (`DEC/miniplayer/MiniPlayer.kt`) hidden on the player, shown in the library.
- Old home screens stay selectable under Settings › Look and feel › Home ("Classic").

### UI-2 Library start list (N2)
- New `J/ui/home/LibraryHome.kt` + `L/fragment_home_library.xml`: one list of categories with
  tinted tiles and counts, opening the existing panels (`Songs`, `Albums`, `Artists`,
  `AlbumArtists`, `Genres`, `Folders`/`FoldersHierarchy`, `Playlists`, `Favorites`,
  `RecentlyAdded`, `MostPlayed`, `PlayingQueue` in `J/ui/panels/`).
- Order and visibility from the existing `J/ui/preferences/sub/PanelVisibility.kt`.
- Counts from the existing view models in `J/viewmodels/panels/`.

### UI-3 Song rows (N3)
- Track/disc number options in `preferences/.../LibraryPreferences.kt`; drawn in the song
  adapters in `J/adapters/ui/lists/` (and `J/adapters/ui/page/PageAdapter.kt` for album pages).

### UI-4 Queue (N4)
- `J/ui/panels/PlayingQueue.kt`, `L/header_playing_queue.xml`, `J/adapters/ui/lists/AdapterPlayingQueue.kt`:
  "12 / 140" counter, shuffle and repeat in the header, "Save as playlist" in its menu.

### UI-5 Equalizer screen (N5)
- `J/ui/panels/Equalizer.kt`, `L/fragment_equalizer.xml`, `L/screen_equalizer.xml`,
  `L/screen_reverb.xml`, `L/screen_speakers.xml`: tabs Equalizer · Tone · Reverb · Volume.
- Linear sliders with a live spectrum behind them: new mode in `DEC/equalizer/MadMaxEqualizer.kt`,
  spectrum from `DEC/views/SpectrumGraphView.kt`.
- Effects (Clarity, Spatial, Bass, Leveler, Loudness) on the Tone tab.

### UI-6 Settings root (N6)
- `J/ui/panels/Preferences.kt` root list renamed and ordered as: Look and feel · Audio ·
  Visualization · Album art · Library · Headset and Bluetooth · Lock screen and notification ·
  Misc · About. Each row opens today's panel (`SettingsAppearancePanel`, `SettingsAudioEnginePanel`,
  `SettingsLibraryPanel`, `SettingsBehaviorPanel`, …); settings move between panels only by
  moving rows, keys stay the same so nobody loses a setting.

### UI-7 Player customisation (N7)
- New rows in `SettingsUserInterfacePanel.kt`, stored in `UserInterfacePreferences.kt`:
  title tap / long tap action, "Previous restarts the song after 3 s", ±10 s buttons, seek bar
  style (waveform / flat). Read in `BasePlayerFragment.kt`.

### UI-8 Album-art background (N8)
- Blur, gradient tint, intensity and saturation for the player and list backgrounds, using the
  existing `blur` module; settings in `SettingsAppearancePanel.kt`.

### UI-9 Theme extras (N9)
- More accents in `theme/.../accents/`, rounding presets, Material You intensity; font
  variants already in `DEC/typeface/TypeFace.kt` get a Poweramp-style picker; launcher icon
  choice through `activity-alias` entries in `music/src/main/AndroidManifest.xml` with MadMax's
  own icons.

### UI-10 Search (N10)
- `J/ui/panels/Search.kt`, `L/fragment_search.xml`: recent searches list with "Clear history".

### UI-11 Accessibility (N11)
- Spoken labels (`android:contentDescription`) on the 162 unlabelled buttons/images, or
  `importantForAccessibility="no"` on purely decorative ones; player and bottom bar first.

### UI-12 Phone check, then remove the old look (N12) — needs a phone
- Run `docs/DEVICE_TESTING_CHECKLIST.md` on a phone. Only then delete the Felicity-era screens:
  `J/ui/home/Dashboard.kt`, `TiledHome.kt`, `ArtFlowHome.kt`, `J/ui/player/CarouselPlayer.kt`,
  `PlayerFaded.kt`, their layouts, view models and settings choices. The playback, library and
  audio code they used stays.

---

## 5. Not about the look, found while checking (other tool's list, verified 2026-12-24)

| Item | Status |
|---|---|
| Audio Info dialog kept updating after its view was gone | Fixed by the other tool in `AudioPipelineDialog.kt` (correct; **not committed yet**) |
| Removing one copy of a song that is twice in a playlist removed both | Database half added by the other tool (`PlaylistDao.kt`, `PlaylistRepository.kt`, **not committed**); the playlist screen still calls the old delete |
| Debug builds are signed with your release key when it's present (`music/build.gradle` `buildTypes.debug`) | Needs your decision: keep (debug installs over release) or use the normal debug key |
| `-XXLanguage:+PropertyParamAnnotationDefaultTargetMode` compiler flag (`music/build.gradle`) | Gives a warning every build; removing it needs a check that annotations still compile |
| 162 unlabelled images/buttons | Step UI-11 |

---

## 6. Build status of UI-1 … UI-11 (2026-12-24)

🟡 = built and unit-tested, **not phone-tested**. Nothing here is ✅ until
`docs/DEVICE_TESTING_CHECKLIST.md` section 33 is done on a phone.

| Step | Built 🟡 | Not built yet (still open) |
|---|---|---|
| UI-1 | Home choice "Player" (default for new installs) with Full Art as default player: the library list is the root and the player opens on top once the saved queue is ready (`core/.../ui/StartScreen.kt`, `J/activities/MainActivity.kt`). Library button / Back go to the list. Old homes still selectable. The bottom bar (Library · Equalizer · Search · Menu) already existed. | Existing users keep their old home and player (Dashboard, Carousel) until they pick "Player" — set once on upgrade. |
| UI-2 | Library list = the existing Simple home with counts on Songs, Albums, Artists, Genres, Folders, Queue (`LibraryCounts`, `AdapterSimpleHome.kt`, `L/adapter_home_simple.xml`). | No new `LibraryHome.kt` (not needed); no counts on Playlists, Favorites, Recently added, Most played. |
| UI-3 | Settings › Library › Track numbers: Off / Album pages and folders (default) / Everywhere; "03. Title", "2-05. Title" for later discs (`core/.../library/TrackNumbers.kt`). | Second-line choice. Grid and label list styles keep plain titles. |
| UI-4 | Queue header "12 / 140" (`PlayingQueue.kt`) + Repeat chip (`header_playing_queue.xml`). Shuffle, save as playlist, clear, rename and lock were already there. | — |
| UI-5 | Live spectrum behind the EQ sliders (`DEC/equalizer/EqSpectrumView.kt`, `core/.../ui/SpectrumScale.kt`), portrait and landscape; second tab named "Tone & balance". The player and EQ share the visualizer feed without cutting each other off (`VisualizerProcessor.clearDirectOutput(view)`). | Separate Volume tab; moving the effects onto the Tone tab. |
| UI-6 | Settings root in Poweramp order: User interface · Appearance · Audio · Library · Behavior · Configuration · Accessibility · About (`PreferencesViewModel.kt`). Keys unchanged. | Poweramp's names and new sections (Visualization, Headset, Lock screen). |
| UI-7 | Settings › User interface › Tap on song title (Nothing / Album / Artist / Queue / Song info) and Previous restarts song (Never / 2 / 3 / 5 / 10 s) (`core/.../playback/PlayerTaps.kt`). Long tap on the title (song info), hold-to-seek and the waveform seek bar already existed. | Editable button row. |
| UI-8 | Settings › Appearance › Player background (Blurred album art / Theme colour) and Background blur (Light / Medium / Strong), applied at once (`core/.../ui/PlayerBackdrop.kt`, `BasePlayerFragment.kt`). | Gradient tint, saturation, backgrounds behind lists. |
| UI-9 | Six more accents: Ocean, Crimson, Amber, Lime, Indigo, Steel (`theme/.../accents/`). Font picker, corner radius, Material You and album-art colours already existed. | Material You intensity; launcher icon choice (needs MadMax icon artwork first). |
| UI-10 | Recent searches as chips under the empty search box: tap to search again, long tap to remove, plus a **"Clear all"** chip (`SearchPreferences.clearSearchHistory()`, `core/.../library/SearchHistory.kt`, `Search.kt`, `L/header_search.xml`). | — |
| UI-11 | All 162 of 162 unlabelled images/buttons now have a spoken label or are marked decorative (69 layouts; labels in `shared/.../strings_accessibility_labels.xml`, including the 5 compatibility buttons in the landscape player layouts). | — |
| UI-12 | — | Needs a phone: run checklist 33, then delete the old screens. |

### Review of UI-1 … UI-11 (2026-12-24)
- Fixed: upgrades no longer switch home/player on their own (`UserInterfacePreferences.keepOldDefaultsOnce`);
  the start-up player only opens over the untouched library list and retries when the app comes back;
  no mini-player flicker at start; album-flow button labelled; multi-disc albums show the disc on every
  row; folder pages get track numbers.
- Minors fixed too: headset, notification, Bluetooth and widget Previous follow "Previous restarts
  song" (`CrossfadePlayerManager` session player, `PlayerTaps.previousAction`); home Albums/Artists
  counts come from the same lists as their pages; the Queue count updates when the queue changes.

---

## 7. Proxima-inspired skin (built 2026-12-24, 🟡 not phone-tested)

The Poweramp-style UI above stays as it is and stays the default. Settings › Appearance › Skin
switches the whole look:

| | Poweramp-style (default) | Proxima-inspired |
|---|---|---|
| Player | Your Player style choice (Full Art, Card, …) | Its own player: large rounded artwork, centred title with favourite/lyrics either side, wave seek bar, transport in a rounded panel, floating rounded bottom bar (`J/ui/player/ProximaPlayer.kt`, `L/fragment_player_proxima.xml`, `layout-land/fragment_player_proxima.xml`) |
| Background | Blurred art (or your choice) | Album-colour gradient (`core/.../ui/Skins.kt` `ArtColor`); Blur and Theme colour still selectable |
| Library list | Flat rows with dividers | Rounded cards, larger icon tiles, counts in pills (`L/adapter_home_simple_proxima.xml`) |

- Clean room: Proxima (the Poweramp skin add-on) was used only as a list of ideas — rounded
  artwork, centred metadata, wave seek bar, rounded control panel, floating navigation,
  gradient background, shaped library tiles. No Proxima/Poweramp code, XML, drawables, fonts,
  strings or names of its settings were copied; every layout and shape here is MadMax's own.
- The Card player and the Proxima player share one class (`J/ui/player/CardStylePlayer.kt`);
  playback, ratings, volume slider, lyrics and visualizer work the same in both.
- Skin options (built 2026-12-24, 🟡 not phone-tested): Settings › Appearance lists them under
  Skin while the Proxima skin is on. Defaults give the first release's look.

  | Option | Choices | Where it's applied |
  |---|---|---|
  | Background colour strength (Proxima skin only; Poweramp-style keeps Medium, top to bottom) | Soft / Medium / Strong | `BasePlayerFragment.showGradient` |
  | Background colour direction | Top to bottom / Diagonal / Glow behind the artwork | `BasePlayerFragment.showGradient` |
  | Artwork corners | Square / Small / Medium / Large | `ProximaPlayer.applyStyleOptions` |
  | Control buttons | Circles / Rounded squares / Play button only / No backgrounds | `MadMaxMediaControls.buttonCornerFactor`, `backgroundMode` |
  | Control button size | Small / Medium / Large | `MadMaxMediaControls.buttonsSizePercent` |
  | Seek bar | Wave / Line (applies the next time the player opens; Line skips decoding the waveform) | `WaveformSeekbar.barStyle` in `ProximaPlayer.onCreateView` |
  | Player bottom bar | Floating / Full width / Transparent | `ProximaPlayer.applyNavStyle` |
  | Library icons | Rounded squares (app corner setting) / Circles / No backgrounds | `HighlightIcon.setTileShape` via `AdapterSimpleHome` |
  | Mini player shape | Pill / Like the rest of the app (default) | `MiniPlayer.skinCornerRadius` |

  Values and defaults: `core/.../ui/ProximaOptions.kt` (unit-tested); stored by
  `preferences/.../ProximaPreferences.kt`. The option list of the Proxima add-on
  (`res/xml/skins.xml` in the decompiled archive) was read only for its option names, as a
  checklist; MadMax's choices, labels and values are its own.
- Known limits: the press ripple of the control buttons is always round; "Glow behind the
  artwork" is centred for portrait, so in landscape it sits off the artwork.
- Still not in this skin: a second player arrangement, selected-track highlight style,
  lyrics fonts and alignment, blurred library background, EQ knob styles.- Review fixes: the Proxima player now fills its rounded card even when Player style was
  Carousel; the gradient follows a theme or accent change at once; the Player style row says
  it is set by the skin instead of opening a list that wouldn't apply.

