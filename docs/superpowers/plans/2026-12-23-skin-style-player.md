# Full Art and Card player styles — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Two new player styles (Full Art, Card) with a flat progress bar, four-icon bottom bar, star ratings and an optional volume slider.

**Architecture:** Each style is a layout plus a thin `BasePlayerFragment` subclass that hands its views to the shared player logic. Pure rules (ratings, flat-bar geometry) live in `core` with JVM tests; storage in `preferences`; views in `decorations`.

**Tech Stack:** Kotlin, Android Views + ViewBinding, Media3, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-23-skin-style-player-design.md`

## Global Constraints

- Nothing is copied from the Proxima skin or Poweramp: no pictures, layouts, strings or code. MadMax icons only (`ic_star_16dp`, `ic_menu`, `ic_search`, `ic_equalizer`, `ic_grid_16dp`, …).
- Own names: "Full Art", "Card". Old styles (Simple, Faded, Carousel) keep working and keep their ids 0/1/2.
- New ids: `PLAYER_INTERFACE_FULL_ART = 3`, `PLAYER_INTERFACE_CARD = 4`.
- Ratings: 0 = none, 1..5; tapping the current rating clears it. Stored by song path in SharedPreferences file `song_ratings`; no database migration.
- Defaults: star ratings on player = on; volume slider on player = off.
- Build/test command (PowerShell, JAVA_HOME per command only): `:core:testDebugUnitTest :music:testFossDebugUnitTest :music:assembleFossDebug :music:assemblePlayDebug`.
- Commit by path only; never push.

## Review Focus

1. A song with no art: Full Art top area shows the placeholder, not an empty hole; text stays readable over the backdrop.
2. Duration 0 or unknown (streams): flat bar draws an empty track, dragging does nothing, labels show 0:00.
3. Switching player style while music plays: the new style opens with the right song, position and play state.
4. Rating for a song whose path changes (moved file) silently resets to none — acceptable, must not crash.
5. Volume slider when the device has fixed volume (`AudioManager.isVolumeFixed`): slider hidden.

---

### Task 1: Rating rules and store

**Files:**
- Create: `core/src/main/java/com/madmax/player/core/library/Rating.kt`
- Create: `preferences/src/main/java/com/madmax/player/preferences/RatingStore.kt`
- Test: `core/src/test/java/com/madmax/player/core/library/RatingTest.kt`

**Interfaces:**
- Produces: `object Rating { const val NONE = 0; const val MAX = 5; fun clamp(stars: Int): Int; fun afterTap(current: Int, tapped: Int): Int }`
- Produces: `object RatingStore { fun get(path: String): Int; fun set(path: String, stars: Int) }` (set NONE removes the key)

- [ ] **Step 1: Write failing tests** `RatingTest`: `clamp(-1)==0`, `clamp(7)==5`, `clamp(3)==3`; `afterTap(0,4)==4`, `afterTap(4,2)==2`, `afterTap(4,4)==0`, `afterTap(2,9)==5`.
- [ ] **Step 2: Run** `:core:testDebugUnitTest --tests "*RatingTest"` — Expected: FAIL (unresolved `Rating`).
- [ ] **Step 3: Implement** `Rating` and `RatingStore` (own `Context.getSharedPreferences("song_ratings", MODE_PRIVATE)` via the app context the other preference objects use).
- [ ] **Step 4: Run** the same command — Expected: PASS.
- [ ] **Step 5: Commit** `feat(library): star rating rules and store`.

### Task 2: Flat progress bar

**Files:**
- Create: `core/src/main/java/com/madmax/player/core/ui/FlatBar.kt`
- Test: `core/src/test/java/com/madmax/player/core/ui/FlatBarTest.kt`
- Modify: `decorations/.../seekbars/WaveformSeekbar.kt`, `decorations/src/main/res/values/attrs.xml`

**Interfaces:**
- Produces: `object FlatBar { fun fillEnd(fraction: Float, width: Float, inset: Float): Float; fun fractionAt(x: Float, width: Float, inset: Float): Float }` — both clamp to the track `[inset, width-inset]` / `[0,1]`; width ≤ 2·inset gives `inset` / `0f`.
- Produces: attr `wsbBarStyle` enum `waveform=0` (default), `flat=1`; `WaveformSeekbar.barStyle: Int`, `BAR_STYLE_WAVEFORM`, `BAR_STYLE_FLAT`.

- [ ] **Step 1: Failing tests** `FlatBarTest`: `fillEnd(0f,100f,10f)==10f`, `fillEnd(1f,100f,10f)==90f`, `fillEnd(0.5f,100f,10f)==50f`, `fillEnd(2f,100f,10f)==90f`, `fractionAt(50f,100f,10f)==0.5f`, `fractionAt(0f,100f,10f)==0f`, `fractionAt(500f,100f,10f)==1f`, `fractionAt(5f,10f,10f)==0f`.
- [ ] **Step 2: Run** `--tests "*FlatBarTest"` — Expected: FAIL.
- [ ] **Step 3: Implement** `FlatBar`; in `WaveformSeekbar`: read `wsbBarStyle`; when flat, force whole-track layout mode (ignore later `waveformMode`/layout changes for drawing), and at the top of `onDraw` branch to `drawFlatBar(canvas)` before the amplitude early-return. `drawFlatBar`: track = rounded rect 4 dp tall at the upper part of the view, text colour at 25% alpha; fill = same colour full alpha up to `FlatBar.fillEnd`; elapsed/total text (left/right label providers, 13 sp, secondary text colour) under the track ends. Duration ≤ 0: track only, labels "0:00".
- [ ] **Step 4: Run** tests — PASS; `:decorations:compileDebugKotlin` — BUILD SUCCESSFUL.
- [ ] **Step 5: Commit** `feat(seekbar): flat bar style`.

### Task 3: Style ids, picker and factory

**Files:**
- Modify: `preferences/.../UserInterfacePreferences.kt`, `music/.../extensions/fragments/SettingsUserInterfacePanel.kt`, `music/.../activities/MainActivity.kt`, `music/.../extensions/fragments/MediaFragment.kt`, `music/.../extensions/fragments/BasePlayerFragment.kt` (`openMenu`)
- Create: `music/src/main/java/com/madmax/player/ui/player/PlayerStyles.kt`, strings in `shared/src/main/res/values/strings_player_styles.xml`

**Interfaces:**
- Produces: `PLAYER_INTERFACE_FULL_ART = 3`, `PLAYER_INTERFACE_CARD = 4`; `object PlayerStyles { fun create(style: Int): BasePlayerFragment }` used by MainActivity and MediaFragment.
- Produces: strings `full_art`, `full_art_ui_desc`, `card_player`, `card_ui_desc`, `star_ratings_on_player`, `star_ratings_on_player_summary`, `volume_slider_on_player`, `volume_slider_on_player_summary`, `cd_library`, `cd_rating`.

- [ ] **Step 1:** Add ids, factory (Full Art and Card map to `SimplePlayer` until Tasks 5 and 6 swap in their own fragments), picker entries and value labels, `openMenu` treats both new styles like Simple (shared-element art).
- [ ] **Step 2:** `:music:compileFossDebugKotlin` — BUILD SUCCESSFUL.
- [ ] **Step 3: Commit** `feat(player): Full Art and Card style choices`.

### Task 4: Rating view and bottom bar

**Files:**
- Create: `decorations/.../views/RatingBarView.kt`, `music/src/main/res/layout/include_player_bottom_bar.xml`

**Interfaces:**
- Consumes: `Rating.afterTap`.
- Produces: `RatingBarView(context, attrs)` with `var rating: Int`, `var onRatingChanged: ((Int) -> Unit)?`; five `ic_star_16dp` images (filled = text colour, empty = 35% alpha), tap → `Rating.afterTap`.
- Produces: bottom bar include with ids `back_button` (ic_grid_16dp, "Library"), `equalizer`, `search`, `menu` — same ids the base class wires.

- [ ] **Step 1:** Implement both. **Step 2:** `:music:compileFossDebugKotlin` — SUCCESS. **Step 3: Commit** `feat(ui): rating bar and player bottom bar`.

### Task 5: Full Art player

**Files:** Create `music/src/main/res/layout/fragment_player_full_art.xml`, `music/src/main/java/com/madmax/player/ui/player/PlayerFullArt.kt`; modify `PlayerStyles`.

- [ ] Layout per spec (backdrop trio, pager top 55% no corners, title/artist/album left, `seekbar` with `wsbBarStyle="flat"` in `seekbar_container`, `pcm_info` soft_accent pill centred under the bar, repeat/shuffle row, `media_controls`, bottom bar include). Hidden (`gone`): favorite, lyrics, sleep_timer, visualizer_button, count, artwork_mode_badge. `PlayerFullArt` mirrors `SimplePlayer`'s bindings.
- [ ] `:music:assembleFossDebug` — SUCCESS. **Commit** `feat(player): Full Art style`.

### Task 6: Card player, ratings and volume

**Files:** Create `fragment_player_card.xml`, `PlayerCard.kt`; modify `PlayerPreferences.kt` (`isShowRatings`/`setShowRatings` key `player_show_ratings` default true; `isShowVolumeSlider`/`setShowVolumeSlider` key `player_volume_slider` default false), `SettingsUserInterfacePanel.kt` (two toggles under Player), `PlayerStyles`.

- [ ] Layout per spec (rounded art card 24 dp, `RatingBarView` over its bottom, title row with favorite + lyrics round buttons, flat bar + pill, repeat · count · shuffle, controls, volume `SeekBar` row, bottom bar).
- [ ] `PlayerCard`: on song change set `rating = RatingStore.get(audio.path)`; `onRatingChanged` saves. Volume: `AudioManager` STREAM_MUSIC max/current; follow changes via a `ContentObserver` on `Settings.System.CONTENT_URI` registered in `onResume`, unregistered in `onPause`; hidden when `isVolumeFixed` or the setting is off.
- [ ] Full build command — all tests pass, both APKs build. **Commit** `feat(player): Card style with ratings and volume slider`.

### Task 7: Docs and APK

- [ ] Update `POWERAMP_VS_MADMAX_STATUS.md` (player styles, ratings → 🟡; remaining skin items ⏳), add a `DEVICE_TESTING_CHECKLIST.md` section with the Review Focus checks.
- [ ] Copy `music-foss-debug.apk` to `D:\22\tools\downloads\MadMax-skin-style.apk`. **Commit** `docs: player styles status and phone checks`.
