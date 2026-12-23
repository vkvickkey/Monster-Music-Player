# Glitch-free setting changes, decoder/output choices, 200-song mixes, folder sorting

Date: 2026-12-23. Short design (four small changes), agreed in conversation.

## Why

Playback should sound clean without fiddling, like Poweramp. Today, changing a setting while
music plays makes the sound crackle. The decoder and output choices are confusing: FFmpeg ends up
selected and OpenSL ES can't be chosen. Mixes stop at 20 songs, and songs in folders sort as
1, 10, 11, 2.

## Goals / non-goals / anti-goals

- Goal: no crackle or click when any audio setting changes while playing.
- Goal: a decoder that just works (Android's own first, FFmpeg when needed), and OpenSL ES as an output choice.
- Goal: mixes of up to 200 real songs; folder lists in natural number order.
- Non-goal: the full Poweramp-style redesign of screens. That is a separate design talk after this.
- Anti-goal: hiding glitches by lowering the volume, or adding choices that aren't really implemented.

## 1. Glitch fix (Way A, picked by the user)

**Approaches considered**
- A (picked): bigger output reserve for normal playback, plus smooth on/off changes. Fixes both causes.
- B: bigger reserve only. Simpler, but limiter, crossfeed and mono switches can still click.
- C: move the effects onto the output's own real-time thread. Most robust, but a large rewrite and risky without phone testing.

**Cause found in the code:** Oboe and AAudio open in low-latency, exclusive mode with about 40 ms
of buffer (`oboe-player.cpp`, `aaudio-player.cpp`). A pause of the app thread longer than that
(saving a setting, redrawing the settings list) empties it. Limiter, crossfeed and mono also switch
in a single sample, from the UI thread, while the audio thread is running (`nativeDspSetLimiter`
and others).

**Design**
- New setting **Output buffer**: *Normal* (default; about 200 ms, standard performance mode, shared)
  or *Low latency* (today's 40 ms exclusive mode). Applies to Oboe, AAudio and OpenSL ES. The
  Bluetooth "safe buffer" mode uses Normal's size or larger.
- Output-stage changes (limiter, crossfeed, mono, dither) are stored and handed to the engine at
  the start of the next audio block on the audio thread, never mid-block from the UI thread.
- Crossfeed and mono fade between off and on over about 20 ms. Turning the limiter off first
  glides its gain back to 1 over about 20 ms, then stops.
- Resampler quality and cutoff already apply from the next song, which can't click. No change.

## 2. Decoder and output

- Decoder gets **Automatic** (the new default): Android's own decoder, with FFmpeg used only for
  formats Android can't play (Media3's extension renderer mode "on"). *Android* and *FFmpeg* stay
  as explicit choices.
- One-time move: anyone on the old FFmpeg or Android choice is switched to Automatic once, because
  the old list had no Automatic. *My call; say if you'd rather keep explicit picks as they are.*
- Output Sink gets **OpenSL ES**: Oboe forced to its OpenSL ES backend. Audio Info shows the
  backend Oboe actually opened (it already reports this).
- Default output sink stays AudioTrack, the only path proven on phones so far. *My call; switch the
  default to Oboe after phone testing.*

## 3. Mixes up to 200 songs

- New setting **Mix size**: 20, 50, 100, 150 or 200 songs. Default 200.
- Every mix uses it. A mix never repeats a song and never invents one. "Recommended" only uses
  songs you have played, so it can be shorter; the others use the whole library.

## 4. Folder sorting

- A natural-order comparison (numbers compared as numbers: 1, 2, … 10, 11; case ignored), in
  `core` with unit tests.
- Used by name and path sorting in the Folders list, Folder Hierarchy (folders and songs) and
  folder pages.
- In Folder Hierarchy, "Number of Songs" sorts the folders by song count; the songs below them
  then sort by name, and the sort chip says so.

## Left to the builder

Exact buffer frame counts per device (aim for about 200 ms, capped by the stream's capacity),
ramp shapes, strings, and where each new row sits on the Audio and Library settings screens.

## Verification

Unit tests for natural sort, mix size and the ramp math; full build of both flavours. Phone
checks added to `docs/DEVICE_TESTING_CHECKLIST.md`: toggle limiter, crossfeed, dither and
resampler during playback on Oboe, AAudio, OpenSL ES and AudioTrack, and listen for clicks.
