# MadMax — error report for the 2026-12-23 screenshots

Status words: **built and unit-tested** means it compiles for both app versions and its tests pass. Nothing here
has been tested on a phone yet; the phone checks are in `DEVICE_TESTING_CHECKLIST.md` section 21.

| # | What you saw | Cause found in the code | Fix | Commit |
|---|--------------|-------------------------|-----|--------|
| 1 | Crackle when changing Resampler / Cutoff / Dither while playing | Oboe and AAudio kept only ~40 ms of sound queued in exclusive low-latency mode, so any pause of the app (saving a setting, redrawing the list) emptied it. Limiter, crossfeed and mono also switched in one sample, from the UI thread, mid-block | New **Output buffer** setting, *Normal* (~200 ms, shared stream) by default; *Low latency* keeps the old 40 ms | `16ca2b1` |
| 1b | (same) | Output-stage switches were abrupt | Crossfeed and mono fade over 20 ms, the limiter glides back to full gain before it stops, and every change is sent at the start of an audio block | `c920393` |
| 2 | No OpenSL ES output | Oboe was never told which backend to use | **OpenSL ES** Output Sink choice (Oboe forced onto OpenSL ES); Audio Info shows "OpenSL ES (Oboe)" | `3325d2c` |
| 3 | Decoder showed FFmpeg | The list had only Android and FFmpeg, and FFmpeg had been picked | **Automatic** decoder (Android's decoder first, FFmpeg only for formats Android can't play) is the default; saved choices move to Automatic once | `3325d2c` |
| 4 | Mixes had 20 songs | The mix engine defaulted to 20 songs | **Mix size** setting (20/50/100/150/200), default 200; no repeats, real library songs only | `a3583d2` |
| 5 | Folder sorting "not working" | Names sorted as plain text (1, 10, 11, 2); in Folder Hierarchy, "Number of songs" left the songs in a fixed order | Number-aware sorting for name and path in Folders, Folder Hierarchy and every page's title/path sort; "Number of songs (folders)" label | `29854c8` |

## Unchanged on purpose
- Output Sink default stays **AudioTrack** until Oboe/AAudio/OpenSL ES are tested on phones.
- Resampler quality and cutoff already apply from the next song, which can't click; their defaults are unchanged
  by this work.

## Still open
- The full Poweramp-style redesign of the library, player and settings screens (a separate design round).
- Items marked open in `MATRIX_16TH_PASS.md`.
- Phone testing of everything above.
