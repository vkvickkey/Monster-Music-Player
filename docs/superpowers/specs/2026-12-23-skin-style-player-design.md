# Skin-style player and library look — design

Date: 2026-12-23 · Branch `feature/phase1-output-engine` · Approved in chat ("Yes, build on them").

## Why

The user wants MadMax to look like the Proxima skin for Poweramp (four screenshots: full-art
player, rounded-card player with stars and volume, library list with tinted icon tiles, four-icon
bottom bar). The goal is a polished, modern look, not a copy.

## Rules

- **Clean room.** The decompiled skin (`D:\22\code\zmax\com.poweramp.v3.proxima_…`) is a Poweramp
  skin (880 pictures, 8 layouts, style tables for Poweramp's own skin engine). It can't run in
  MadMax, and its icons and artwork belong to its author. Nothing is copied from it: no pictures,
  layouts, strings or code. MadMax's own icons, shapes, fonts and theme engine are used.
- **Own names.** The skin calls its layouts Lynx and Zenith; MadMax uses "Full Art" and "Card".
- **Nothing that works today breaks.** Simple, Faded and Carousel stay; the new looks are extra
  choices in Settings > Interface > Player interface.
- **Honest status.** Everything here ends 🟡 (built, unit-tested where testable) until seen on a phone.

## Approaches considered

1. **New player styles as extra layouts on the shared player logic (chosen).** Every player style
   is a layout plus a thin class that hands its views to `BasePlayerFragment`, which owns all
   playback, seeking, art, lyrics and menus. Cheap, safe, and keeps the old styles.
2. Restyle the existing Simple player into the skin look. Fewer files, but users lose the current
   look and a bug would hit the default player.
3. A theming layer that skins every screen at once. Large, and MadMax's theme engine already covers
   colours; not worth it now.

## What gets built

### Flat progress bar
`WaveformSeekbar` gets a `barStyle` (`waveform` default, `flat`). Flat draws a rounded track and a
rounded progress fill (theme text colour, track at low alpha), always in whole-track mode so a drag
moves the playhead along the bar, and draws the elapsed and total times under the bar's left and
right ends. It draws even before the waveform is computed. The user's waveform-mode preference
does not override flat.

### "Full Art" player (`fragment_player_full_art.xml`, `PlayerFullArt.kt`)
Top ~55%: album art pager, full width, no corners, fading into the blurred-art backdrop. Then:
title (26 sp, left), "artist - album" (15 sp, left), flat bar with times, format pill centred
between the times, repeat (left) and shuffle (right), big previous / play / next, and the
bottom bar. Favourite, lyrics, sleep timer and visualizer buttons are not shown (reachable from
the song menu); lyrics line and visualizer work as in the other styles.

### "Card" player (`fragment_player_card.xml`, `PlayerCard.kt`)
Rounded art card (24 dp corners) with an optional 5-star rating strip over its bottom edge. Title
(bold, left) with two round buttons on the right: favourite and lyrics. "artist -
album", flat bar with times and format pill, a row with repeat · queue position ("99 / 1140") ·
shuffle, big controls, optional volume slider, bottom bar.

### Bottom bar (both new styles)
Four evenly spaced icons using MadMax icons: Library (closes the player, `back_button`),
Equalizer, Search, Menu (the queue and song menu, as in the other styles). They reuse the views the base class already wires.

### Star ratings
- `core/library/Rating.kt`: pure rules (0 = none, 1..5, tap the current star to clear). Unit-tested.
- `preferences/.../RatingStore.kt`: ratings by song path in their own SharedPreferences file
  (no database migration).
- `decorations/.../RatingBarView.kt`: five MadMax star icons, tap to rate.
- Setting "Star ratings on player" (on by default), Card style only.

### Volume slider
Setting "Volume slider on player" (off by default), Card style only. Moves Android's media volume
and follows changes made with the volume keys.

### Library and settings
Already done by the reviewed commit `3f04b32` (tinted icon tiles, dividers, Audio menu with
sub-screens). No further library work in this round.

## Not in this round
Skin colour/gradient packs (68 accents), font styles, navigation styles, linear equalizer and
spectrum, Material You colours. Listed in `POWERAMP_VS_MADMAX_STATUS.md` as ⏳.

## Left to the builder
Exact spacing, sizes and animation; which star drawable variant; where the pill sits if the
times overlap it on narrow screens (pill wins, times shrink).
