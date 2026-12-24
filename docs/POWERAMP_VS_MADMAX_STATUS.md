# Poweramp vs MadMax — what's done, what's not, and the plan

Date: 2026-12-23 · Branch: `feature/phase1-output-engine` · Poweramp was used only as a checklist
(the decompiled APK in `D:\22\code\zmax\apk` and the build-893 settings article). No Poweramp code,
text or artwork is copied.

## How to read the marks

| Mark | Means |
|------|-------|
| ✅ | MadMax already had it before our work |
| 🟡 | We added it. It builds, its unit tests pass, but **nobody has tried it on a phone yet** |
| ⏳ | Not done yet — see Part 2 for the plan |
| ✖ | Not possible on Android for a normal app |

Honest note: nothing marked 🟡 is proven until the phone checks in `DEVICE_TESTING_CHECKLIST.md`
pass. Latest build (2026-12-24): both app versions build, 377 test runs, 0 failures.

---

# Part 1 — The full comparison

## 1. Sound engine (how the music is processed)

| Poweramp has | MadMax | Mark |
|---|---|---|
| Own native audio engine | Media3/ExoPlayer + own native C++ effects engine | ✅ |
| Float (32-bit) processing | Hi-Res Output (float) | ✅ |
| 64-bit processing option | Not yet | ⏳ |
| Resampler with quality and cutoff (97%) | Own resampler, 4 qualities, cutoff 90–99% | ✅ 🟡 |
| SoX resampler choice | Settings > Audio > Resampler > Resampler: SoX (libsoxr) / FFmpeg SWR / built-in sinc; built, not phone-tested | 🟡 |
| Dither: none + several types | 9 types incl. Shibata noise shaping | 🟡 |
| Limiter, no clipping | Output limiter, now fades on/off; ceiling and release settings | 🟡 |
| Swap left / right | **New** Swap left and right (glides, no click) | 🟡 |
| Compressor | **New** Compressor switch with threshold, ratio, attack, release, makeup (was fixed "night mode" with no switch) | 🟡 |
| Live level meter | **New** L/R peak meter at the top of Audio Info | 🟡 |
| Crossfeed, mono | Yes, now fade on/off over 20 ms (no clicks) | 🟡 |
| No crackle when changing settings | Output buffer *Normal* (~0.2 s) by default + fades | 🟡 |
| Gapless, crossfade, fade on pause/seek | Yes + rate switch between gapless tracks | ✅ 🟡 |
| ReplayGain (track/album, preamp, untagged, prevent clipping) | Yes + Opus R128 tags | ✅ 🟡 |

## 2. Decoding (which files play)

| Poweramp has | MadMax | Mark |
|---|---|---|
| MP3, AAC, FLAC, Opus, Vorbis, WAV, AIFF, ALAC | Yes | ✅ |
| Decoder choice | **Automatic** (Android first, FFmpeg when needed) — new default; Android; FFmpeg | 🟡 |
| APE, WMA, TAK, WavPack, Musepack, TTA | Own FFmpeg demuxer | 🟡 |
| DSD (DSF/DFF) to PCM, DoP, DSD remastering | Yes (DoP needs MadMax's USB driver) | 🟡 |
| CUE sheets | Yes | 🟡 |
| Tracker music (MOD/XM/IT/S3M) | No | ⏳ |

## 3. Output (where the sound goes)

| Poweramp has | MadMax | Mark |
|---|---|---|
| AudioTrack | Yes | ✅ |
| OpenSL ES | **New** Output Sink choice (through Oboe) | 🟡 |
| AAudio / low-latency path | AAudio and Oboe | ✅ 🟡 |
| Buffer size per output (e.g. 60 ms × 2) | Output buffer 40 / 60 / 80 / 120 / 200 / 300 / 500 ms, saved per device | 🟡 |
| Different output engine per device (speaker vs headphones) | **New:** Output Sink + buffer saved per device | 🟡 |
| Per-device settings (EQ, rate, No DVC, No Duck, visualizer delay…) | Yes | 🟡 |
| Hi-Res sample rate: follow track, fixed, allowed rates | Yes + Auto-Configure | 🟡 |
| 16/24/32-bit integer output | USB DAC, and now Output format on AAudio / Oboe / OpenSL ES (float if the phone refuses) | 🟡 |
| USB DAC exclusive / bit-perfect | Own USB driver (debug builds), Android 14 bit-perfect | 🟡 |
| Vendor "Direct HD" tricks | No (hidden APIs, unsafe) | ✖ |
| Bluetooth codec choice (LDAC/aptX) | Shown, not changeable | ✖ (system apps only) |
| Chromecast | No | ✖ (needs Google's closed SDK) |

## 4. Volume

| Poweramp has | MadMax | Mark |
|---|---|---|
| Direct Volume Control (DVC) | Yes, + max boost, key step, smooth EQ | ✅ 🟡 |
| No DVC headroom gain (−6 dB) | Yes, 0 to −12 dB, per device | 🟡 |
| Bluetooth absolute volume shortcut | Opens Developer options, shows codec | 🟡 |
| Volume panel / custom volume levels | No | ⏳ |

## 5. Equalizer and effects

| Poweramp has | MadMax | Mark |
|---|---|---|
| Graphic + parametric EQ, presets, AutoEq | Yes (up to 64 bands) | ✅ |
| Bass / treble with frequency | Yes | 🟡 |
| Tone Q (bass/treble frequency and Q) | Yes: Audio › Tone (frequency choices, Q 0.30–4.00) | 🟡 |
| AutoEq suggestions | No | ⏳ |
| Reverb, stereo width, balance, tempo | Yes | ✅ |

## 6. Audio Info

| Poweramp has | MadMax | Mark |
|---|---|---|
| Processing chain (file → decoder → resampler → DSP → output) | Yes + fidelity score, meters, spectrogram; now names OpenSL ES | ✅ 🟡 |
| Poweramp-style rows: EQ mode/bands, tone, preamp, volume control, crossfade, flags, rate chain | Yes (2026-12-23), tap a row to open its setting. 2026-12-24: Tone shows Bass and Treble on two rows with frequency, Q and gain; Volume Control adds the phone's volume steps (`No DVC, Volume levels (15)`) | 🟡 |
| Real buffer and latency numbers | Yes for AudioTrack, AAudio, Oboe; USB DAC still an estimate | 🟡 |
| DSP score | Yes, MadMax's own 0–100 | 🟡 |
| System effects (MusicFX, Dolby, maker EQ) | Allow switch + panel on MadMax's session; AudioTrack output only | 🟡 |

## 7. Library

| Poweramp has | MadMax | Mark |
|---|---|---|
| Folders, songs, albums, artists, genres, years, composers | Yes | ✅ |
| Folder hierarchy | Yes, **number-aware sorting now** (1, 2 … 10) | 🟡 |
| Ignore The/A/An, hide Unknown | Yes | 🟡 |
| Tag text encoding (fix garbled tags) | Yes, Auto + 15 sets | 🟡 |
| Auto-scan when files change | **New** Library > Scan When Music Files Change (off by default) | 🟡 |
| Track numbers in lists | Yes (2026-12-24, Library › Track numbers) | 🟡 |
| Join albums with the same name | No | ⏳ |
| Mixes / smart lists | 3 mixes, **up to 200 songs** (Mix size setting) | 🟡 |

## 8. Queue, playlists, shuffle

| Poweramp has | MadMax | Mark |
|---|---|---|
| Play next, add to queue, queue-end action | Yes | 🟡 |
| Playlists: import/export, duplicates, add at start | Yes | ✅ 🟡 |
| Shuffle randomness | Yes | 🟡 |
| Category shuffle (shuffle albums/folders) | No | ⏳ |
| Resume each long track where you left it | Yes | 🟡 |

## 9. Player screen and look (UI)

| Poweramp has | MadMax | Mark |
|---|---|---|
| Themes, accents, language, keep screen on, UI scale | Yes | ✅ 🟡 |
| Skin-style players: big art, left-aligned title, thin progress bar, format pill, 4-icon bottom bar | **New** "Full Art" and "Card" player styles (MadMax's own drawing; nothing copied from any skin) | 🟡 |
| Library list with tinted icon tiles, settings with dividers, Audio menu with sub-screens | Yes | 🟡 |
| Star ratings | Yes, on the Card player (tap to rate, tap again to clear; kept per song) | 🟡 |
| Volume slider on the player | Yes, Card player (optional) | 🟡 |
| Skin extras: live EQ spectrum, 6 more accents, Proxima-inspired skin with 9 options | Yes (2026-12-24) | 🟡 |
| Skin extras: many more accent colours, font styles, Material You | No | ⏳ |
| Custom player buttons | No | ⏳ |
| Launcher icon choice | No | ⏳ |
| Skins | MadMax themes instead | ✖ (different system) |

## 10. Notifications, headset, lock screen

| Poweramp has | MadMax | Mark |
|---|---|---|
| Extra notification buttons | 2 extra slots (shuffle, repeat, favorite, ±10 s) | 🟡 |
| Headset button double/triple press, hold | Yes | 🟡 |
| Resume on reconnect, pause on screen off | Yes | 🟡 |
| Own lock-screen player | Android's media controls instead | ✖ |
| Notification colour | Android 13+ ignores it | ✖ |

## 11. Lyrics, art, radio, other

| Poweramp has | MadMax | Mark |
|---|---|---|
| LRC lyrics, offset, server, Wi-Fi only | Yes | ✅ 🟡 |
| Synced lyrics inside MP3 tags (SYLT) | No | ⏳ |
| Album art: embedded, folder, online | Yes (MusicBrainz) | ✅ |
| Album art Wi-Fi only / HD | No online download limits yet | ⏳ |
| Radio: user agent, redirects | Yes | 🟡 |
| Scrobbling | Yes (broadcast to scrobbler apps) | 🟡 |
| Settings backup / restore | Yes | 🟡 |
| Reset one settings group | **New** Settings > About > Reset settings (audio engine, equalizer + effects, playback) | 🟡 |
| Diagnostics for bug reports | **New** Settings > About > Save diagnostics (no file paths or device names) | 🟡 |
| Sleep timer fade-out | **New** fades over the last 10 s / 30 s / 1 min (default 30 s) | 🟡 |
| Update checker | No | ⏳ |

---

# Part 2 — Not done yet: the plan

**Where it stands (2026-12-24), counting the rows in Part 1:** 82 rows: 17 ✅, 56 🟡, 12 ⏳, 6 ✖ (some rows carry two marks).
So roughly **4 of every 5 Poweramp features are built** (✅ + 🟡), but only **about 1 in 5 is proven
on a phone** (✅). The biggest gap is not code: it is phone testing (Step 0). "100%" is not possible:
the ✖ rows need things Android or the licences don't allow.

Work in this order. Each step ends with a build, unit tests and the phone checklist.

### Step 0 — Test on a real phone (most important)
- **Why:** about 120 rows above are 🟡. Until they're played on a phone, none are proven.
- **How:** install `music-foss-debug.apk`, go through `DEVICE_TESTING_CHECKLIST.md` (sections 1–21),
  note every failure, fix it, then turn rows into ✅.
- **Size:** 1–2 days of testing; fixes depend on what breaks.

### Step 1 — Poweramp-style look (player, library tabs, settings)
- **Done so far (🟡):** Full Art and Card player styles, bottom bar, star ratings, volume slider,
  library tiles, Audio settings menu (design: `superpowers/specs/2026-12-23-skin-style-player-design.md`).
- **Still to do:** more accent colours and gradient packs, font styles, navigation styles,
  linear equalizer with spectrum, Material You colours.
- **Why:** your biggest request; today MadMax looks like its own app.
- **How:** first a design round (mockups of the player, library tabs, settings list, to agree the look),
  then build screen by screen: player screen layout and buttons → library tab bar and list rows →
  settings rows and sub-menus → colours/theme.
- **Files:** `music/src/main/res/layout/*`, `ui/panels/*`, `ui/preferences/*`, `theme/`.
- **Note:** another program is editing these files right now. Only one tool should work on the UI.
- **Size:** large (several passes).

### Step 2 — Review the other program's uncommitted work — done
- Reviewed, built and committed in `3f04b32` (Audio menu sub-pages, soft-accent tiles, theme colours).

### Step 2b — Audio Info like Poweramp — done (🟡, not phone-tested)
- Stages Library → Track → Decoder → Resampler → DSP → Output → Output Device with icons and
  arrows, tap-to-open setting links, real buffer/latency numbers, flags, rate chain, Fidelity and
  DSP scores, Allow system effects (MusicFX/Dolby on the AudioTrack output).
- Not possible like Poweramp: "Float64" (needs Step 7), vendor "Direct HD"/UHQA names, setting the
  Bluetooth codec. Plan and file map: `AUDIO_INFO_AND_MUSICFX_PLAN.md`.

### Step 3 — SoX resampler — built (🟡, not phone-tested)
- libsoxr 0.1.3 (official release, SHA-256 checked) is compiled from `engine/src/main/jni/soxr/`;
  FFmpeg's libswresample is now built too (`scripts/build-ffmpeg-android.sh`).
- New setting **Resampler**: SoX (libsoxr) / FFmpeg SWR / MadMax built-in sinc (default stays built-in).
  Quality picks SoX HQ (20-bit) or VHQ (28-bit, at 64+ taps), SWR filter size; Cutoff applies to all.
  Changing it rebuilds the resampler at once. Audio Info shows the engine that really runs.
- Files: `jni/resampler/{resampler.h,buffered_resampler.h,soxr_resampler.cpp,swr_resampler.cpp,
  resampler_factory.cpp}`, `NativeResampler.kt`, `AudioPreferences`, `SettingsAudioEnginePanel.kt`, `NOTICE`.
- Not done: SoX's own steep/"aliasing allowed" options and phase choice (MadMax uses linear phase).

### Step 4 — Finer output buffer and 24/32-bit on normal outputs (built 2026-12-24, not phone-tested)
- **Done:** Output buffer is 40/60/80/120/200/300/500 ms (old Normal/Low latency read as 200/40);
  new Output format setting (float, 16/24/32-bit integer) for AAudio, Oboe and OpenSL ES, with a
  float fallback when refused and TPDF dither for 16-bit; Audio Info shows the stream's real format.
  AudioTrack still uses Media3's own buffer and float.
- **Why:** Poweramp lets you pick buffer ms × count and integer 24/32-bit on every output.
- **How:** replace Normal/Low latency with presets (40/60/80/120/200 ms); pass integer formats to
  AAudio/Oboe when the device accepts them (`AudioCapabilityProbe` decides), dither when reducing.
- **Files:** `core/output/OutputBuffer.kt`, `oboe-player.cpp`, `aaudio-player.cpp`, `MadMaxAudioSink.kt`.

### Step 5 — Library extras
- **Built 2026-12-24, not phone-tested:** Library > Scan When Music Files Change (off by default)
  watches Android's media store and runs the normal incremental scan 8 s after changes stop (at
  most once a minute); a song that fails with "file not found" schedules the same scan, which
  removes songs whose files are gone. Files: `LibraryChangeWatcher.kt`, `core/library/LibraryWatchPolicy.kt`.
- Still to do: track numbers in lists, join albums with the same name, category shuffle.
- **Files:** `AudioDatabaseService`, new `LibraryChangeWatcher.kt`, list adapters, `MediaPlaybackManager`.

### Step 6 — Player extras
- Star ratings are done on the Card player (saved per song fingerprint); still to do: write to tags,
  show in lists. Custom player buttons,
  launcher icon choice (needs icon artwork), SYLT synced lyrics from MP3 tags.

### Step 7 — Big engine work (after phone testing)
- 64-bit processing path in the native DSP; tracker music via `libopenmpt`.
- **Size:** large; only worth it once the current engine is proven on phones.

### Step 8 — Small fixes left from the code review — fixed 2026-12-24 (not phone-tested)
- After a sample-rate change, crossfeed/mono/swap start at full strength (no 20 ms fade-in).
- Changing Output buffer or Output format on AudioTrack or USB no longer restarts playback.
- A Bluetooth connect doesn't reopen a stream that would be identical (buffers of 80 ms and up).
- Empty and missing titles both sort last; Songs, Favourites and playlists use natural order.
- The decoder switch to Automatic runs when the app opens.
- Output profiles now keep channel swap and the limiter ceiling/release.

### Not planned (not possible or not allowed)
Bluetooth codec choice, Chromecast in the free build, vendor "Direct HD" hacks, own lock-screen
player, notification colour on Android 13+, Poweramp skins.

### Step 9 — FxSound presets (built 2026-12-24, not phone-tested)
- Equalizer > Presets > Import now also reads FxSound `.fac` files: the 10 EQ bands become
  parametric peaks at FxSound's own frequencies (Q 1.41), and Fidelity / Surround / Ambience /
  Dynamic Boost / Bass Boost become Clarity / Spatial / Reverb / Volume leveler / Bass enhance.
  Picking the saved preset later sets the EQ and the effects.
- The user's own "60 RS" preset is saved once as "FxSound 60 RS", and is the starting sound
  on a fresh install (not on an app update: pick "FxSound 60 RS" in Presets there).
- UTF-16 preset files are read too; a file MadMax can't read shows a message.
- MadMax's effects are its own, so the sound is close to FxSound, not identical; tune by ear.

### Step 10 — Poweramp-style UI, UI-1 … UI-11 (built 2026-12-24, not phone-tested)
- Opens on the player (new installs), with the library list behind it showing counts.
- Track numbers in song rows, "12 / 140" in the queue, live spectrum behind the EQ, settings in
  Poweramp order, title tap and "previous restarts" options, player background choice and blur
  strength, six more accents, recent searches, spoken labels on 157 buttons.
- What each step still lacks is listed in `docs/POWERAMP_STYLE_UI_PLAN.md` section 6.

### Step 11 — Proxima-inspired skin (built 2026-12-24, not phone-tested)
- Settings › Appearance › Skin: Poweramp-style (default, unchanged) or Proxima-inspired (own
  player screen, album-colour gradient background, rounded library rows). Details and what's
  still missing: `docs/POWERAMP_STYLE_UI_PLAN.md` section 7.

