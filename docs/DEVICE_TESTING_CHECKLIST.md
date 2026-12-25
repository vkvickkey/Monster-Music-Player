# MadMax device testing checklist

Everything on branch `feature/phase1-output-engine` marked 🟡 in
[AUDIO-ENGINE-UPGRADE-PLAN.md](AUDIO-ENGINE-UPGRADE-PLAN.md) and
[POWERAMP_FEATURE_GAP_ANALYSIS.md](POWERAMP_FEATURE_GAP_ANALYSIS.md) has been built and unit-tested (2026-12-23) but not yet played on a phone.
Tick a box only after doing the test on a real phone. Note the phone, Android version and DAC next to it.

## 0. Build

```
cd D:\22\code\zmax\repos\Monster-Music-Player
.\gradlew :engine:testDebugUnitTest :music:testDebugUnitTest
.\gradlew :music:assembleDebug
```

- [x] Unit tests pass under Gradle (159 pass: core 62, engine 68, music 22, repository 7; 2026-12-23)
- [x] App builds, including the native libraries (`madmax_usb_dac`, `madmax_audio_engine`, `taglib_jni`): foss and play debug APKs, arm64-v8a + x86_64 (2026-12-23)
- [ ] App starts; existing settings are unchanged after the update (Auto-Configure only records the current output on first run)

Useful while testing: `adb logcat -s SharedAudioMixer OutputPolicy AudioAutoConfigurator MadMaxUsbDac`
and `adb shell dumpsys media.audio_flinger` (output thread rate, format, bit-perfect flag).

## 1. Sample rate

- [ ] Follow Track, wired headphones: 44.1 kHz track opens at 44.1 kHz (Audio Info → rate decision)
- [ ] **Gapless 44.1 kHz → 96 kHz album:** log shows "playing out before reopening", then "Hardware configured: 96000Hz"; short gap, no glitch, no lost audio at the end of the first track
- [ ] Same with "Switch Rate Between Tracks" off: no gap, second track resampled to 44.1 kHz
- [ ] Rate switch during a crossfade is not attempted (track is resampled)
- [ ] Seek and skip during the drain wait: playback continues normally
- [ ] Pause during the drain wait: resumes correctly
- [ ] Allowed Sample Rates "Up to 96 kHz": a 192 kHz track opens at 96 kHz
- [ ] Base-Rate Scaling: 44.1 kHz track on a device without 44.1 kHz opens at 88.2 kHz, not 48 kHz
- [ ] Repeat on AAudio and Oboe output sinks

## 2. USB DAC (debug build, USB DAC switch on)

- [ ] DAC detected; log shows the alt-setting chosen (`uac_negotiator`)
- [ ] USB DAC Bit Depth Auto on a 24-bit DAC: 24-bit alt-setting chosen even with Hi-Res Output off
- [ ] 16 / 24 / 32 choices each select the matching alt-setting when the DAC has it
- [ ] Hardware volume follows the phone's volume keys
- [ ] Plug in during playback, unplug during playback: no crash, audio continues on the phone
- [ ] Test at least 3 DACs (e.g. an Apple USB-C dongle, a 24-bit dongle, a desktop DAC) before showing the switch in release builds

## 3. Bit-perfect

- [ ] Android 14+, USB DAC via AudioTrack: Audio Info shows "Active"; `dumpsys media.audio_flinger` shows the bit-perfect output
- [ ] USB exclusive route with Bit-Perfect on: Audio Info shows "Active — USB exclusive driver"; DSP shows bypassed
- [ ] **Null test:** record the DAC's digital output (USB loopback or recorder), invert against the source file: silence for 16-bit and 24-bit files
- [ ] Bit-Perfect off again: EQ and effects come back

## 4. Auto-Configure

- [ ] Auto-Configure Audio on the speaker: rate fixed to the speaker's rate, Hi-Res off, dither on; the message lists the reasons; the list shows the new values
- [ ] On wired headphones reporting high rates: Follow Track, Hi-Res on, dither off
- [ ] On a USB DAC with the EQ flat: bit-perfect on; with the EQ active: bit-perfect left off with that reason
- [ ] On Bluetooth: Hi-Res off, rate switching off
- [ ] Auto-Configure New Outputs: connecting a never-seen device configures it once; changing a setting and reconnecting keeps the change
- [ ] Turning Hi-Res on/off through Auto-Configure rebuilds the player without stopping the queue

## 5. Per-output profiles

- [ ] With Separate settings per output on: speaker and headphones keep different sample-rate and bit-perfect settings, swapped on plug/unplug
- [ ] Profiles saved before this update still restore their EQ and leave output settings alone

## 6. Connection behaviour

- [ ] Resume On Wired Headphones: unplug (pauses), plug back in → resumes; a pause by the user is **not** resumed
- [ ] Resume On Bluetooth: same with a Bluetooth headset
- [ ] Pause On USB DAC Connection: playing, connect a DAC → pauses

## 7. ReplayGain and analysis

- [ ] Rescan a library with Opus files tagged with `R128_TRACK_GAIN`: Audio Info shows the converted ReplayGain
- [ ] Preamp, untagged gain and Prevent Clipping change the level as expected
- [ ] Track analysis: an EBU test file reads −23.0 LUFS ±0.1

## 8. Regression

- [ ] Gapless album at a single rate: no gaps
- [ ] Crossfade on auto and manual skip
- [ ] Play/pause/seek fades
- [ ] Bluetooth playback, DVC on and off
- [ ] Lyrics, server mode, tag editor, Milkdrop still work

## Not testable yet

- DoP needs a DSD-capable USB DAC. Test it with the DAC volume low at first: DoP that reaches a DAC
  which does not recognise it plays as loud noise. The mixer is written to silence DoP in that case,
  but that is not confirmed on a device yet (section 17).

## 9. Library

- [ ] Ignore "The", "A", "An" When Sorting: artists, album artists, albums and composers re-sort at once when switched; see the test steps in [POWERAMP_LIBRARY_SETTINGS_PLAN.md](POWERAMP_LIBRARY_SETTINGS_PLAN.md)
- [ ] A `.mka` file (FLAC or Opus inside) is found by a rescan and plays; check whether its tags are read

## 10. FFmpeg demuxer (APE, WMA, TAK, WavPack, Musepack, TTA, DSF, DFF)

Get FFmpeg first. Either run **Actions → Build FFmpeg (demuxer libraries)** on GitHub and unzip the
`ffmpeg-android-prebuilt` artifact into `engine/src/main/jni/ffmpeg_demux/prebuilt/`, or build it
locally with the NDK on Linux, macOS, WSL, or Git Bash on Windows (it uses the NDK's own make and clang):

```
ANDROID_NDK_HOME=/path/to/ndk/28.2.13676358 ./scripts/build-ffmpeg-android.sh
```

- [ ] The **Build FFmpeg** workflow passes, including its "Compile engine with the demuxer" job (first real compile of the C++ and Kotlin code)
- [x] The APK contains `lib/arm64-v8a/libmadmax_ffmpeg.so` (and x86_64), and its JNI functions match `FfmpegDemuxer` (2026-12-23, local build on Windows)
- [ ] Logcat at start: `FfmpegSupport: FFmpeg demuxer available`
- [ ] Rescan: `.ape`, `.wma`, `.tak`, `.wv`, `.mpc`, `.tta`, `.dsf`, `.dff` files appear with tags (TAK has no tag support in TagLib: shows the file name)
- [ ] Each plays from start to end; logcat `FfmpegExtractor` line shows the format, codec, rate and bit depth
- [ ] Audio Info shows the right source format (APE, WMA, WAVPACK, MPC, TTA, TAK, DSD) and bit depth (16 / 24 / 32-bit float)
- [ ] Seek forward and back in a long APE and a WMA file: lands near the target, no glitch
- [ ] Gapless between two APE tracks of one album; crossfade into and out of a WavPack track
- [ ] 24-bit WavPack on the USB DAC with bit-perfect: Audio Info reports bit-perfect
- [ ] DSD64 `.dsf` plays as 176.4 kHz float (88.2 kHz with DSD to PCM rate = 88.2); DSD256 also plays (13th pass)
- [ ] Memory: play a 1-hour APE file; memory stays flat (loading pauses when the buffer is full)
- [ ] A file whose URI has no extension (opened from another app) still plays (detected by its header)
- [ ] Build **without** the FFmpeg files: app builds and runs, these formats are not scanned, nothing crashes

## 11. Sixth pass: count as played, video files, tempo, tone frequency, settings backup

- [ ] Library > Count As Played = "After 50%": play 40 % of a track and skip — play count unchanged; play past 50 % — count +1 once; Repeat One counts each loop once
- [ ] Count As Played = "When it starts" (default): behaves as before
- [ ] Library > Scan .ts And .webm Files off, then Scan: existing `.ts`/`.webm` entries disappear; on again + Scan: they return
- [ ] Speed knob reaches 3.0x; audio stays clean at 2.5x and 3.0x; with the pitch lock on, speed stops at 2.0x
- [ ] Audio > Tone > Bass Frequency 60 Hz with bass +10 dB: only deep bass rises; 500 Hz: low mids rise too. Treble 12 kHz vs 2 kHz audibly different. Changes apply without restarting playback, and survive an app restart
- [ ] About > Export Settings writes `madmax-settings.json`; change some settings; Import restores them; a random JSON file shows "not a MadMax settings backup"
- [ ] Exported file contains no licence/trial keys and no `saf_granted_tree_uris`

## 12. CUE sheets (7th pass)

- [ ] App update from DB v24: opens without losing the library (migration 24 → 25 adds `cue_start_ms`, `cue_end_ms`)
- [ ] Folder with `Album.flac` + `Album.cue` (several tracks): after Scan, the album shows its tracks with titles/performers from the sheet; the single whole-album entry is gone
- [ ] Sheet says `FILE "Album.wav"` but the file is `Album.flac`: still matched
- [ ] Non-UTF-8 sheet (Windows-1252 accents): titles show correctly
- [ ] Each track starts and stops at the right place; seeking stays inside the track; Next goes to the next CUE track (note any gap between tracks)
- [ ] Play counts, favourites and playlists work per CUE track and survive a rescan
- [ ] Delete a CUE track: the album file is NOT deleted (entry disappears until the next scan)
- [ ] Tag editor on a CUE track: refuses with the "comes from a CUE sheet" message
- [ ] Settings > Library > CUE Sheets off, then Scan: CUE tracks disappear, the whole-album file comes back
- [ ] Delete the `.cue` file, then Scan: same as above
- [ ] ReplayGain (track mode) on CUE tracks uses the file's gain; Audio Info shows FLAC, not "FLAC#MADMAX…"

## 13. Per-track resume (8th pass)

- [ ] Audio > Playback > Remember Track Position = "Tracks over 20 min" (default). Play a 1-hour file to 25:00, go to another track, come back: it continues at 24:55 (rewind 5 s)
- [ ] Same after pausing and force-closing the app, then playing that file again
- [ ] A 4-minute song never jumps: it always starts at 0:00
- [ ] Play a long track to the end: next time it starts at 0:00
- [ ] Reopening the app restores the last session's position as before (no double jump)
- [ ] Seeking within the first second after picking a long track is not overridden
- [ ] Rewind On Resume = 30 s and "Don't rewind" behave as labelled; Off disables it
- [ ] Forget Track Positions: long tracks start at 0:00 again
- [ ] Positions survive a full library rescan (keyed by the track's hash); a CUE track resumes inside its own range

## 14. Queue & playlist options (9th pass)

- [ ] Play Next Keeps Order on (default): send songs A, B, C to Play Next one after another; they play A, B, C right after the current song
- [ ] Same with the switch off: they play C, B, A (old behaviour)
- [ ] After A, B, C have played, a new Play Next goes straight after the playing song again
- [ ] Play Next on a song already in the queue moves it (no duplicate)
- [ ] When The Queue Ends = first song (default): repeat off, the last song ends, the player pauses on song 1 at 0:00
- [ ] When The Queue Ends = last song: it pauses on the last song at 0:00; Play plays it again
- [ ] Add a song that is already in a playlist (single and multi-select dialogs): it keeps its place, no duplicate
- [ ] Add To Playlists At Start on: new songs appear at the top, in the order picked; the rest keep their order below; manual reorder still works afterwards
- [ ] Remove Missing Songs: delete a file that is in a playlist, rescan, run it: the count shown matches, and the song leaves the playlist; hidden CUE album files are not removed

## 15. Headset buttons (10th pass)

Test with a wired one-button headset and with Bluetooth earbuds (they send different keys).

- [ ] One press: play / pause (after the press window, 350 ms by default)
- [ ] Two quick presses: next song; three: previous song (defaults); skip counts in stats as before
- [ ] Set Press Twice = Forward 10 seconds and Press Three Times = Nothing: two presses jump 10 s and one press responds without waiting for a third
- [ ] Set both to Nothing: one press plays/pauses immediately
- [ ] Hold = Next song: holding skips once; releasing does not also play/pause. Note phones where holding opens the voice assistant instead (expected for wired headsets on many phones)
- [ ] Time Between Presses 250 / 700 ms changes how quick the presses must be
- [ ] Custom Button Actions off: standard behaviour (one press play/pause, two presses next)
- [ ] App closed (swiped away): a single press still restarts playback of the last queue
- [ ] Next / Previous keys on earbuds and the notification buttons are unchanged

## 16. Dither types and USB driver in release (12th pass)

- [ ] Hi-Res off (16-bit output), Dither on: each Dither Type plays without clicks or level change; switching type mid-song is seamless
- [ ] Quiet fade-out of a 16-bit track: Noise shaped types sound quieter (hiss moves higher) than Triangular; at 96 kHz output they sound like Triangular (expected fallback)
- [ ] Bit-transparency: with every effect off and dither off, a 16-bit test file (e.g. a bit-perfect test signal) through the DSP comes out unchanged (needs a capture via USB DAC or loopback)
- [ ] Release build: Settings > Audio shows USB DAC with the experimental summary; turning it on with a USB DAC plays; off returns to the normal output

## 17. DSD: PCM and DoP (13th pass)

PCM (any output; needs the FFmpeg decoder):
- [ ] DSD64, DSD128, DSD256 `.dsf` and `.dff` play; Audio Info shows 176.4 kHz (88.2 kHz after changing DSD to PCM Rate, from the next file)
- [ ] Seeking in a DSD file is quick and clean; CPU use for DSD256 is acceptable (note the phone)
- [ ] No hiss or whistle that was not there before at 88.2 kHz (filter works)

DoP (DSD DAC on MadMax's USB driver; start with the DAC volume low):
- [ ] DSD Output = DoP, USB DAC on, Bit-Perfect on, USB bit depth Auto/24/32: a DSD64 file plays and the DAC shows DSD (LED/display), not PCM 176.4 kHz
- [ ] Same for DSD128 (352.8 kHz DoP) and DSD256 (705.6 kHz DoP) where the DAC supports them
- [ ] Without FFmpeg in the build, DoP still plays DSF/DFF
- [ ] Audio Info's Bit-perfect row says "DSD64 → DoP 176400 Hz over USB"; with Bit-Perfect off it says "→ PCM (DoP needs Bit-Perfect on)" and the file plays as PCM
- [ ] While a DoP track plays, turn on Night Mode (or change speed): sound goes silent, never noise; turn it off: the next DoP track plays (logcat `DoP block silenced`)
- [ ] Unplug the DAC during DoP: no noise from the phone speaker
- [ ] PCM track → DoP track → PCM track in a row: each switches cleanly (the output reopens at the DoP rate even with Gapless Rate Switch off)
- [ ] Seek inside a DoP track: no noise burst

## 18. DSD remastering (14th pass)

DSD DAC on MadMax's USB driver, USB bit depth Auto/24/32; start with the DAC volume low.
- [ ] DSD Remastering = DSD64: a 44.1 kHz FLAC plays and the DAC shows DSD64; Audio Info shows "DSD remastering: 44100 Hz → DSD64 (DoP 176400 Hz)"
- [ ] Same with DSD128 (DAC shows DSD128); a 96 kHz track also becomes DSD64/128
- [ ] EQ and effects still change the sound while remastering
- [ ] Level is about 6 dB lower than plain PCM (expected); no distortion on loud masters
- [ ] A DSD file sent as DoP (DSD Output = DoP) still plays as its own DSD, not remastered
- [ ] USB bit depth = 16: remastering stays off and Audio Info says why
- [ ] Seek, pause, next track: note any click from the DAC switching modes
- [ ] CPU / battery: note the phone and its use for DSD64 and DSD128 over 10 minutes
- [ ] DAC without DSD support: noise is expected (DoP not recognised). Do not leave this setting on for such DACs

## 19. Matrix recheck (15th pass)

Settings > Audio unless noted.
- [ ] Fade in / fade out / seek fade: each length is audible; Off gives an instant start/stop
- [ ] Fade curve and crossfade curve: Linear, Equal power and S-curve sound different on a long crossfade
- [ ] Manual skip crossfade length: with crossfade on, a skip uses the shorter length; "Same as automatic" uses the normal one
- [ ] Silence between tracks = 2 s with crossfade off: a 2 s gap between tracks; the time bar of the next track starts at 0:00
- [ ] Decode buffer = 60 s: playback from a slow SD card survives a short stall; Auto behaves as before
- [ ] Ignore audio focus, pause on duck, duck level, resume after call, resume after short interruption: test each with a call and a navigation prompt
- [ ] DVC on / on Bluetooth / max boost: the phone's volume keys now move the app's own volume (the system panel shows a 0–100 slider), the system volume stays at max, boost is limited by the setting; turning DVC off restores the old system volume
- [ ] All fade/focus/DVC settings off (defaults): the sound is bit-identical to before (Bit-Perfect test still passes, DoP still plays)
- [ ] Bass and treble Q: 0.71 sounds exactly as before; 2.0 gives an audible bump near the corner frequency
- [ ] EQ labels off hides the labels under the sliders
- [ ] Auto-save preset: apply one of your presets, move a slider, reopen the preset list, the preset has the new value; built-in presets never change
- [ ] Reset built-in presets restores them and keeps your own presets
- [ ] Resume on app start: kill the app, open it, the last track plays from where it was
- [ ] Pause on screen off pauses; Pause at volume 0 pauses at 0 and resumes when raised
- [ ] Wait for storage: play from an SD card, unmount and remount it, playback resumes
- [ ] System equalizer opens the device's panel, or shows a message when there is none
- [ ] Headset: grace period ignores the car's Play on Bluetooth connect; held Next skips once with "ignore held"; vibrate on double press; Recent Button Presses lists the keys
- [ ] Audio Info on the USB driver shows "USB DAC negotiated: rate, bits, channels" matching the DAC's display
- [ ] Audio Info shows "DSP score … · Output score …" and the latency line
- [ ] Track analysis on a 16-bit file saved as 24-bit shows "16-bit (padded to 24-bit)"
- [ ] Track analysis shows a spectrogram under the spectrum; a lossy file shows the cut-off as a dark band at the top
- [ ] Scrobbling on with a scrobbler app installed: tracks appear in its log; off sends nothing
- [ ] Headphone profiles list: with a matching Bluetooth headphone connected, its profile is first

Library (Settings > Library):
- [ ] Hide unknown entries hides "<unknown>" artists and albums
- [ ] Multi-disc album page shows "Disc 2 · 5/12"
- [ ] Tap the playing song restarts it (option on); search plays only the tapped song (option on)
- [ ] Add an album to the queue: "replace upcoming" and "keep order" options behave as described; adding a list to an empty queue keeps all songs
- [ ] Shuffle mode Albums: albums in random order, tracks in order inside each
- [ ] Delete a song that is in a playlist: it leaves the playlist
- [ ] Rescan on storage change: insert an SD card, the new songs appear after a few seconds
- [ ] Artist split = Never: "A & B" stays one artist; default splits as before

## 20. Live audit worked through (16th pass)

See `docs/MATRIX_16TH_PASS.md`. Built and unit-tested only; check each on a phone.

Bugs:
- [ ] Shuffle on, add songs with Play next / Add to queue, remove one, move one; turn shuffle off: the added songs are still there, the removed one is gone
- [ ] DSD file over a USB DAC in DoP mode: pause, seek and the end of the track make no click or burst

Library:
- [ ] Allow duplicates on: the same song can be added twice to a playlist and both rows play; off: the second add is skipped
- [ ] Update from an older install keeps every playlist and its order (database 25 → 26)
- [ ] Shuffle randomness 0% vs 100%: 0% spreads artists apart, 100% does not
- [ ] Tag encoding = Windows-1251 on a file with garbled Cyrillic tags shows readable text after a rescan
- [ ] Music folders "+" lists folders that hold music; picking one opens the folder picker inside it

Audio:
- [ ] MadMax volume on, EQ boosting +6 dB, Smooth EQ on: at full volume no clipping (limiter light off), at low volume the level is unchanged
- [ ] Dither Shibata at 44.1 and 48 kHz plays without hiss bursts; at 96 kHz Audio Info shows it working as triangular
- [ ] Separate settings per output: change dither, Hi-Res and MadMax volume on the speaker, plug headphones, change them, unplug: the speaker's values come back. "Saved output settings" lists both and forgets one
- [ ] USB DAC volume = DAC volume control: volume keys change the DAC level; Software: DAC stays at 0 dB and the level still follows the keys; Fixed: keys do nothing to the level
- [ ] USB warm-up 500 ms on a DAC that clips the start: the first notes are no longer cut
- [ ] USB 1.1 compatibility on with a 192 kHz file: Audio Info shows 96 kHz and it plays at the right speed
- [ ] Reset DAC volume on exit: after closing MadMax the DAC plays at full level in another app

General:
- [ ] UI scale 80% / 120% makes the whole app smaller / larger after the screen reloads
- [ ] Notification extra buttons: try shuffle, back 10 s, forward 10 s and None; the lock-screen controls show the same
- [ ] Lyrics server set to another LRCLIB-compatible address downloads from there; an invalid address is refused
- [ ] Lyrics on Wi-Fi only: on mobile data no lyrics download; on Wi-Fi they do
- [ ] A radio stream that refuses unknown players plays after setting its accepted User-Agent

## 21. Glitch-free setting changes, decoder, OpenSL ES, mixes, folder sort (2026-12-23)

Built and unit-tested only; none of this has been tried on a phone yet.

Audio:
- [ ] While a song plays, turn limiter, crossfeed, mono and dither on and off, change dither type, resampler quality and cutoff, on each output: AudioTrack, AAudio, Oboe, OpenSL ES. No click, crackle or gap
- [ ] Output buffer Normal vs Low latency on Oboe and AAudio: scroll the settings fast while playing; Normal never crackles
- [ ] Change Output Sink or Output buffer while playing: playback resumes at the same spot and only one stream plays
- [ ] Output Sink = OpenSL ES: Audio Info shows "OpenSL ES (Oboe)"; Bluetooth connect/disconnect keeps playing
- [ ] Decoder after updating from an older install shows Automatic; MP3/FLAC play with Android's decoder, APE/DSF/WavPack play through FFmpeg (Audio Info names the decoder)

Library:
- [ ] Mix size 200 on a big library: each mix holds 200 different songs; on a library of 30 songs Random Picks holds all 30 once; changing Mix size refreshes the mixes
- [ ] A folder with tracks named 1–12 sorts 1, 2, … 10, 11, 12 in Folders, Folder Hierarchy and the folder page; Reversed gives 12 … 1
- [ ] Folder Hierarchy sorted by "Number of songs (folders)": folders order by song count, the songs below by name
- [ ] Separate settings per output on: speaker set to OpenSL ES, wired headphones set to AAudio + Low latency. Plug and unplug while playing: Output Sink and Output buffer switch with the device, playback continues, and Audio Info names the right output

## 22. Full Art and Card player styles (2026-12-23)

Settings > Interface > Player interface: choose Full Art, then Card.

- [ ] Full Art: artwork fills the top, title/artist/album left-aligned and readable over the background; format pill sits centred between the two times
- [ ] Flat progress bar: drag moves the position smoothly; times update; a radio stream or a song with unknown length shows an empty bar and 0:00 without crashing
- [ ] Bottom bar on both styles: Library closes the player, Equalizer opens the equalizer, Search opens search, the last icon opens the queue/song menu
- [ ] Repeat and shuffle work from both styles; the old Simple, Faded and Carousel players still open and work
- [ ] Switching style while music plays: the new style shows the same song, position and play state
- [ ] A song with no artwork: the placeholder shows; nothing overlaps
- [ ] Card: tap the 4th star, skip to another song and back: 4 stars again; tap the 4th star again: rating cleared; ratings survive an app restart and a full rescan
- [ ] Card: queue position reads e.g. "12/340" and opens the queue
- [ ] Card: turn on Volume slider on player; the slider moves media volume, and the hardware volume keys move the slider; turn it off and it disappears; on a device with fixed volume it never shows
- [ ] Star ratings on player off: the stars disappear from the Card player

## 23. Audio Info rows and system effects (2026-12-23)

Open Audio Info (player menu, or Settings > Audio > Audio Info) while a song plays.

- [ ] New rows show: Library (Queue - n / total), Gapless, Equalizer mode, Bands, Effects, Tone, Preamp, RG preamp, Volume control, Crossfade, Flags, Output latency, Preset (with per-output profiles on), Rate, DSP score.
- [ ] Buffers says **(measured)** on AudioTrack, AAudio and Oboe, and the numbers change when Output buffer is switched between Normal and Low latency. On the USB DAC it says (estimate).
- [ ] Latency on Bluetooth is clearly higher than on the speaker (it now includes the device part on AAudio/Oboe).
- [ ] Each underlined row opens the right page: Gapless/Crossfade → Fade, Resampler → Resampler, Tone → Tone, RG preamp → ReplayGain, Volume control → DVC, Buffers/Output/Device → Output, Viz delay → Visualizer, EQ rows and Preamp → Equalizer. The gear opens Audio settings.
- [ ] Opening Audio Info from the Equalizer and tapping an EQ row just closes it (no second Equalizer).
- [ ] Rate row: on the speaker with a 44.1 kHz song it can show `44.1 kHz → Android → 48 kHz`; on Bluetooth, USB DAC and bit-perfect it shows no Android step.
- [ ] Flags: bit-perfect shows BIT_PERFECT NO_EQ NO_DVC; USB DAC shows EXCLUSIVE.
- [ ] DSP score is 0 with EQ off, tone flat, no resampling; it goes up when EQ is on with boosts.
- [ ] System effects: Settings > Audio > Playback > Allow system effects ON, output AudioTrack, then System Equalizer. With Dolby/the maker's EQ/Wavelet, its changes are heard in MadMax. Flags show SYSTEM_FX.
- [ ] With Allow system effects OFF the same panel no longer changes MadMax's sound.
- [ ] On AAudio, Oboe or USB DAC, SYSTEM_FX does not show and effects do not apply (expected).
- [ ] Audio Info now opens titled **Audio Info**, with stages Library → Track → Decoder → Resampler → DSP → Output → Output Device, an icon and a down-arrow line on the left of each.
- [ ] The Output Device icon matches the output: speaker, wired headphones, Bluetooth, USB.
- [ ] Underlined lines are big enough to tap; each opens its page. The gear opened from Settings > Audio just closes the dialog.
- [ ] Fidelity and DSP show as big numbers; **Show all details** reveals the old technical list and **Hide details** hides it again.
- [ ] In bit-perfect mode the DSP stage says "Bypassed for bit-perfect output" and Volume Control "No DVC (bit-perfect)".
- [ ] Light theme: icons, arrows and links are readable.

## 24. Resampler engines: SoX and FFmpeg SWR (2026-12-24)

- [ ] Settings > Audio > Resampler shows a **Resampler** row with SoX (libsoxr), FFmpeg SWR and MadMax built-in sinc.
- [ ] With the output at 48 kHz, play a 44.1 kHz track and switch between the three while it plays: sound continues (a tiny click at the switch is fine), no crackle, no speed or pitch change.
- [ ] Audio Info > Resampler says "SoX – very high quality (28-bit)" at High/Very High quality, "SoX – high quality (20-bit)" at Fast/Standard.
- [ ] Seek many times with SoX on: no old sound replays after the seek.
- [ ] Gapless album at a different rate from the output: no gaps or clicks between tracks with SoX and with SWR.
- [ ] CPU/battery: SoX at Very High stays smooth with the screen off.

## 25. Audio Info: file, decoder reason, underruns, copy (2026-12-24)

- [ ] Audio Info starts with a **File** stage: file name, "size · length", Lossless/Lossy, the path; under Tags: ReplayGain values, Artwork, Lyrics.
- [ ] Artwork and Lyrics lines appear a moment after opening (they are read in the background) and are right for a song with and without cover art / .lrc file.
- [ ] An ALAC .m4a says Lossless; an AAC .m4a says Lossy; a WMA shows no Lossless/Lossy line.
- [ ] The Decoder stage's second line matches the Decoder setting (Android / FFmpeg / Automatic). With "fall back to FFmpeg" on, a file Android can't decode says "Android's decoder failed on this file, so FFmpeg took over".
- [ ] Output > Underruns shows "None" during normal play; it counts up when playback stutters (e.g. heavy app switching with a small buffer); USB DAC output says "Not reported".
- [ ] The copy button (next to the gear) copies all of Audio Info; pasting into a notes app shows every stage, indented, then Fidelity and DSP.
- [ ] Nothing else changed: notification, seek, gapless, crossfade still work on AudioTrack output (the AudioTrack listener was changed).
- [ ] A WMA, Musepack (.mpc) or APE file: Decoder says "MadMax built-in FFmpeg decoder" and "FFmpeg decodes this format while reading the file"; MPC says Lossy, APE Lossless, WMA no line.
- [ ] Internet radio: no File stage, and no extra data use from opening Audio Info.
- [ ] With a phone connected, run `gradlew :repository:connectedDebugAndroidTest`: `AudioParcelTest` passes (a song keeps its size, path and ReplayGain after being passed between app parts).

## 26. Test files and the codec table (2026-12-24)

- [ ] Run `python scripts/make_test_audio.py`, copy `build/test-audio` to the phone's Music folder, rescan.
- [ ] For each file, Audio Info's Track and File stages match `EXPECTED.md` (bits, rate, channels, length, size, Lossless).
- [ ] `left_only_16bit_44k1.wav` is heard only on the left; with Mono on, in both ears.
- [ ] `sweep_24bit_44k1_stereo.wav` on a 48 kHz output: with SoX, SWR and built-in, a clean rising tone, no whistles going the other way.
- [ ] `silence_16bit_44k1_stereo.wav` with DSP off: no hiss. `full_scale_square_16bit_44k1.wav` (turn the volume down) with +6 dB EQ: no crackling.
- [ ] Tick the "Phone test" column in `docs/CODEC_SUPPORT_MATRIX.md` for each format you play (own MP3, AAC, ALAC, FLAC, Opus, APE, WavPack, DSD files).

## 27. Output buffer in ms and Output format (2026-12-24)

Settings > Audio > Output, with Output Sink set to AAudio, then Oboe, then OpenSL ES.
- [ ] Output buffer lists 40, 60, 80, 120, 200 (recommended), 300, 500 ms. An old install that had "Low latency" shows 40 ms; "Normal" shows 200 ms.
- [ ] Changing the buffer while playing restarts the output once, and Audio Info > Output Buffers roughly matches the choice (Bluetooth: never under 80 ms).
- [ ] 40 ms on the speaker: no crackle while scrolling the library. If it crackles, 60–80 ms should fix it.
- [ ] Output format 24-bit integer on Android 12+: Audio Info Output says "Stream: 24-bit integer"; music plays at the right pitch and loudness (no noise burst: that would mean wrong byte packing).
- [ ] 32-bit integer: same check, "Stream: 32-bit integer".
- [ ] 16-bit integer: plays; fade-outs stay smooth (dither).
- [ ] On OpenSL ES, or a phone that refuses: Audio Info says "32-bit float (phone refused 24-bit integer)" and sound still plays.
- [ ] Save an output profile for headphones with 24-bit + 80 ms, switch to the speaker and back: the profile's values come back.

## 28. Channel swap, limiter settings, compressor, live meter (2026-12-24)

Use the test files from section 26.
- [ ] Swap left and right on, `left_only_16bit_44k1.wav`: sound only in the RIGHT ear. Switching while playing: no click.
- [ ] Swap and Mono both on: sound in both ears.
- [ ] Limiter on, ceiling -3 dB, EQ +6 dB, `full_scale_square_16bit_44k1.wav` (volume down): Audio Info's live meter stays at or under -3 dB; no crackle.
- [ ] Limiter release 20 ms vs 500 ms on loud music with EQ boost: 20 ms is louder and may pump, 500 ms is smoother.
- [ ] Compressor on (defaults): loud and quiet passages come closer together; turning it on/off mid-song has no click.
- [ ] Compressor threshold -40 dB, ratio 20:1: heavily squeezed but no distortion; makeup 0 dB makes it quieter.
- [ ] Audio Info's live meter moves with the music, L and R differ on `tone_16bit_44k1_stereo.wav`, and falls to "—" within a second of pausing.

## 29. Sleep timer fade-out, reset settings, save diagnostics (2026-12-24)

- [ ] Sleep timer 1 min, Fade out 30 s, music playing: at 0:30 left the volume starts falling, reaches silence as the timer ends, and playback pauses. Press play: full volume again (fades in).
- [ ] Same, but stop the timer at 0:15 left: the volume comes back within half a second.
- [ ] Pause at 0:20 left, resume at 0:10 left: it continues fading and still ends silent.
- [ ] "Finish last song" on: no fade; the song plays to its end, then pauses.
- [ ] Fade out Off: the old behaviour (no fade).
- [ ] Do the first check on AAudio, on AudioTrack and on a USB DAC.
- [ ] Settings > About > Reset settings > Equalizer and effects, confirm: EQ bands flat, effects off, while playing the sound changes at once; Audio engine settings unchanged.
- [ ] Reset > Audio engine and output: Output sink, resampler, buffer back to defaults; playback keeps going (one output restart is fine). Output profiles still listed.
- [ ] Reset > Playback: fades, DVC and headset settings back to defaults; the phone's volume isn't changed.
- [ ] Save diagnostics: the file opens as text, has App, Device, Audio output, Audio Info and Audio settings, and has no `/storage`, `content://` or Bluetooth device names in it.
- [ ] Sleep fade running, seek: the volume dips and comes back, and the fade carries on from about where it was.
- [ ] Sleep fade running, turn Fade out to Off (or Finish last song on): the volume comes back.
- [ ] After the timer has paused playback, unplug and replug headphones or take a call, then let it resume: the music is not silent.
- [ ] Equalizer on a 31-band layout with a curve, Reset > Equalizer and effects: back to a flat 10-band EQ, and the EQ screen shows it.
- [ ] Resampler set to SoX, Reset > Audio engine: Audio Info shows the built-in resampler without restarting the app.

## 30. Scan when music files change (2026-12-24)

Settings > Library > Scan When Music Files Change on.
- [ ] With MadMax open, copy an album into a music folder (USB from a PC, or a file manager): about 10 s after the copy ends, the album shows in the library. Only one scan notification for the whole album.
- [ ] Delete a song with a file manager while MadMax is open: it leaves the library within about a minute.
- [ ] Delete the next song in the queue, then skip to it: playback moves on, and the song leaves the library shortly after.
- [ ] With the setting off: none of the above happens until a manual rescan.
- [ ] Music playing while a scan runs: no glitches or dropouts.
- [ ] Leave the phone idle for an hour with MadMax paused in the background: no repeating scan notifications.
- [ ] **Card out:** favourite a song on the SD card (or USB drive), take the card out, copy any audio file to the phone so a scan runs: the card's songs disappear from the library. Put the card back and rescan: they return, still favourited.
- [ ] Delete files while MadMax is in the background, come back a few minutes later: the library updates within about 10 s.
- [ ] Rotate the screen right after copying files: the scan still runs.

## 31. Known-bug fixes (2026-12-24)

- [ ] Songs sorted by title: a song with an empty title tag shows at the END, in both A–Z and Z–A, same as a song with no title. "Track 2" comes before "Track 10" in Songs, Favourites and playlists.
- [ ] Fresh install (or clear data), open Settings > Audio before playing anything: Decoder shows Automatic.
- [ ] Output Sink AudioTrack, playing: change Output buffer and Output format: the music doesn't stop or restart. Same with a USB DAC.
- [ ] Output Sink AAudio, buffer 200 ms, playing on the speaker: connect Bluetooth headphones: sound moves to them with no restart gap (the log shows "stream would be the same"). With 40 ms: one short restart is expected.
- [ ] Mono on, play a 44.1 kHz song then a 96 kHz song (gapless): no stereo blip at the start of the second song. Same with crossfeed and swap.
- [ ] Per-output profiles on: headphones with swap on and limiter -1 dB / 300 ms, speaker with swap off: switching outputs switches these too.

## 32. FxSound presets (2026-12-24)

- [ ] Fresh install (uninstall first; an update keeps your effects as they are): open Effects: Clarity 50 %, Spatial 30 %, Volume leveler 40 %, Bass enhance 40 % are on, Reverb is light (about 12 %). EQ stays flat.
- [ ] Equalizer > Presets lists "FxSound 60 RS" once (also after reopening the screen and restarting the app).
- [ ] Copy an FxSound preset (e.g. from C:\Program Files\FxSound LLC\FxSound\Factsoft) to the phone, Import it: the name dialog shows the preset's name; after saving, tap it: EQ shows 10 parametric peaks at 62.5 Hz ... 13.9 kHz with the file's gains, and the effects change.
- [ ] Pick an ordinary EQ preset afterwards: the effects stay as they were (only FxSound presets change them).
- [ ] Delete an imported FxSound preset: it's gone; importing again works.
- [ ] Import a file that isn't a preset (e.g. a photo): a "isn't a preset MadMax can read" message shows.
- [ ] Compare with FxSound on the PC using the same song and headphones; note which effect is too strong or weak.

## 33. Poweramp-style UI (2026-12-24)

- [ ] Fresh install: the app opens on the Full Art player once your queue is loaded; the Library button and Back show the library list; Back again leaves the app. With an empty queue it stays on the library list.
- [ ] Update over an older MadMax: your old home stays; Settings › User interface › Home › "Player" switches to the new start next launch.
- [ ] Library list shows counts on Songs, Albums, Artists, Genres, Folders and Queue, and they change after a rescan.
- [ ] An album page shows "01. Title", "02. Title"; a 2-disc album shows "2-01. …" on disc 2. Settings › Library › Track numbers › Off / Everywhere changes it.
- [ ] Queue header shows "12 / 140" and the first number follows the playing song.
- [ ] Equalizer: a faint spectrum moves behind the sliders while music plays (portrait and landscape). Go back to the player: its visualizer still works. Open the EQ from the player and back several times.
- [ ] The second EQ tab is titled "Tone & balance".
- [ ] Settings root order: User interface, Appearance, Audio, Library, Behavior, Configuration, Accessibility, About. Your settings are unchanged.
- [ ] Settings › User interface › Tap on song title: try Album, Artist, Queue, Song info. Long tap still shows song info.
- [ ] Previous restarts song: "Never" always goes to the previous song; "After 5 s" restarts after 5 s.
- [ ] Settings › Appearance › Player background › Theme colour removes the art behind the player at once; Blurred album art brings it back; Background blur Light/Strong is visibly different.
- [ ] Accent colours: Ocean, Crimson, Amber, Lime, Indigo, Steel apply everywhere and survive a restart.
- [ ] Search: search "abba", open a result, go back and clear the box: "abba" shows as a chip; tap fills the box; long tap removes it.
- [ ] TalkBack: player buttons, search, menu, sleep timer, equalizer, repeat, lyrics read their names; album art is skipped.
- [ ] Fresh install with a slow first scan: open Settings before the scan finishes; the player does not jump over Settings.
- [ ] A 2-disc album shows "1-01 …" on disc 1 and "2-01 …" on disc 2; a folder page shows track numbers.
- [ ] With "Previous restarts song" on Never, the headset button, notification and widget Previous go to the previous song even late in a song; with "After 5 s" they restart it.
- [ ] Library list Artists and Albums counts equal the number of rows on the Artists and Albums pages; adding songs to the queue updates the Queue count at once.

## 34. Proxima-inspired skin (2026-12-24)

- [ ] Settings › Appearance › Skin › Proxima-inspired, then open the player: large rounded artwork, centred title, wave seek bar, buttons in a rounded panel, floating bottom bar, coloured gradient behind.
- [ ] Change songs with different covers: the gradient colour follows the cover; a song without a cover uses the accent colour.
- [ ] Everything works in the Proxima player: play/pause/next/previous, seek, shuffle, repeat, favourite, lyrics, rating, volume slider (if on), Library, Equalizer, Search, Menu.
- [ ] Rotate to landscape: artwork left, controls right, nothing cut off (scrolls if needed).
- [ ] Library list shows rounded rows with counts in pills; rows without a count show no empty pill.
- [ ] Settings › User interface › Player style shows "Set by the Proxima skin".
- [ ] Switch Skin back to Poweramp-style: your chosen player style and blurred background come back; library rows are flat again. Your other settings are unchanged.
- [ ] Light theme: panel, rows and bottom bar are visible in both skins.

### 34b. Proxima skin options (2026-12-24)

With Skin = Proxima-inspired, Settings › Appearance shows nine options under Skin. Change each with the player open in split view, or go back to the player after each:
- [ ] Background colour strength Soft / Strong: the colour gets weaker / stronger; text stays readable.
- [ ] Background colour direction Diagonal / Glow behind the artwork: the gradient changes shape.
- [ ] Artwork corners Square → Large: the artwork's corners change; the shadow follows.
- [ ] Control buttons: rounded squares, only the play button with a background, no backgrounds; buttons still respond to taps and long-press seek.
- [ ] Control button size Small / Medium: buttons shrink, nothing overlaps.
- [ ] Seek bar Line (reopen the player): a thin bar instead of the wave; seeking works. Back to Wave: the wave shows after reopening.
- [ ] Player bottom bar Full width / Transparent, in portrait and landscape: buttons still reachable, nothing under the system bar.
- [ ] Library icons Circles / No backgrounds on the library list.
- [ ] Without touching any option the mini player and library icons look as before. Mini player shape Pill vs Like the rest of the app; also with "Margin around mini player" off.
- [ ] Switch Skin to Poweramp-style: the options disappear from the list, the mini player goes back to the app's corners.


## 35. Audio Info: Tone and Volume Control rows (2026-12-24)

- [ ] Audio Info › DSP › Tone shows two rows: `Bass 90 Hz, Q: 0.80 (flat)` and `Treble 10K, Q: 0.60 (flat)` (your values).
- [ ] Turn the Bass knob up: the Bass row shows the gain, e.g. `(+3.0 dB)`. Change the bass frequency and Q in Audio › Tone: the row follows.
- [ ] Tap either Tone row: Tone settings open.
- [ ] Volume Control shows `No DVC, Volume levels (N)` (or `DVC, …`); N is your phone's number of volume-key steps.
- [ ] With a USB DAC on the direct path it shows `USB DAC volume`.
- [ ] Equalizer bands read `10 (31 - 16K, Q: 1.50)` (your band count).

## 36. Settings row layout (2026-12-24)

- [ ] Settings › Audio › Output: Output Sink, Output buffer and Output format rows have the same shape: title and description across the full width, the value box below them lined up with the text. No narrow description column.
- [ ] Same on every settings screen (Appearance, Library, User interface, Behaviour …), in portrait and landscape, and with the largest font size.
- [ ] Tapping the value box still opens the list; the new value shows in the box.
- [ ] Long titles wrap instead of running under switches or off the screen.

## 37. Proxima player rebuilt, home Mixes (2026-12-24)

- [ ] Proxima skin player, top to bottom: square rounded artwork, thin seek bar with times under its ends, big centred title, artist, album, format pill (with queue position), row of small buttons (favourite, visualizer, sleep timer, repeat, shuffle, lyrics), large plain transport, volume with speaker icons, bottom bar.
- [ ] Transport order is previous, rewind, play/pause, forward, next; each does the right thing.
- [ ] New installs: plain buttons and the line seek bar by default; Settings › Appearance › Proxima options still switch to circles / wave.
- [ ] Volume row shows when "Volume slider on player" is on, follows the hardware keys.
- [ ] Landscape: artwork left, controls right (scrolls on short screens).
- [ ] Home (simple layout): Mixes section on top with Discover and Random Picks; each opens a list of up to 200 songs.
- [ ] Songs / Albums / Artists rows are gone from home; Settings › Panel visibility › Library turns each back on, and Mixes can be turned off.
- [ ] Most skipped now shows under Files when turned on.

## 38. FxSound effects tab, best sound, FFmpeg badge (2026-12-24)

- [ ] Equalizer page has a 4th tab (star icon) "Effects": Fidelity, Ambience, 3D Surround, Dynamic Boost, Bass Boost, each with a switch and an Amount slider; changes are heard while playing.
- [ ] "Use my FxSound 60 RS sound" sets the five effects to 60 RS; "Turn all effects off" switches them all off (EQ stays).
- [ ] Ambience switch off then on brings back the previous level.
- [ ] After installing this update, once: Settings › Audio › Decoder shows FFmpeg, Resampler shows SoX at the highest quality, dither and output limiter are on, the 60 RS effects are on.
- [ ] Settings › Audio › "Apply best sound" (second row) applies the same and shows what it set for the current output.
- [ ] MP3, M4A (AAC and ALAC), FLAC, OGG, OPUS, WAV all play with Decoder = FFmpeg; Audio Info › Decoder shows "MadMax built-in FFmpeg decoder" and the FF badge.
- [ ] A format FFmpeg can't decode falls back to Android's decoder and still plays (chip icon in Audio Info).
- [ ] Settings changed by hand after that stay as set (not reset on the next start).

## 39. FFmpeg codec name, Best sound step, Dashboard home, small APK (2026-12-24)

- [ ] Audio Info › Decoder reads "MadMax built-in FFmpeg <version> decoder (<codec>)", e.g. (flac), (mp3float), (aac), with the FF badge, for MP3, M4A, FLAC.
- [ ] Audio Info ends with "Best sound": decoder, resampler, dither, limiter each ✓ or "(best: …)"; tapping a line opens its settings.
- [ ] When something isn't best, "Tap here to apply best sound" applies it, shows "Best sound applied" and the lines turn ✓.
- [ ] After this update the app opens on the Dashboard (Mixes at the top); Settings › User interface › Home can still change it and the choice stays.
- [ ] The small release APK (arm64, minified) installs over the debug one and plays, scans, shows lyrics/art, EQ, Audio Info, FFmpeg formats (APE, WavPack, DSD) without crashing.

## 40. FxSound switch, PC "General" sound as default, effects in Audio Info (2026-12-24)

- [ ] After this update (once): Equalizer › Effects shows Fidelity 40 %, Surround 20 %, Dynamic Boost 50 %, Bass Boost 50 %, Ambience off; the EQ is parametric with 15 bands (+1 at 100 Hz, +2 at 160/250 Hz, −1 at 1 k, −1 at 4 k, −2 at 6.3 k, −1 at 10 k).
- [ ] Effects tab › "FxSound" switch: off makes every effect (and Ambience) stop at once while playing; on brings back the same settings.
- [ ] Effects tab › "Use my PC FxSound sound (General)" sets the five effects and the 15-band EQ again after changing them.
- [ ] Equalizer › Presets lists "FxSound General (my PC)" once; picking it gives the same sound and turns the FxSound switch on.
- [ ] Audio Info on Oboe/OpenSL and USB outputs: the DSP step's Effects line lists "Fidelity 40%, 3D Surround 20%, Dynamic Boost 50%, Bass Boost 50%" (none while the switch is off).
- [ ] The DSP number rises with effects on (about 40+ with the default sound) and falls toward 0 with the switch off and EQ off; both numbers show their one-line caption.
- [ ] Fidelity on Bluetooth stays lower (Bluetooth −25); on wired headphones with effects off it is higher.

## 41. Float from decoder to output on Oboe / OpenSL ES / AAudio, SoX to the phone's rate (2026-12-25)

- [ ] Output = Oboe, OpenSL ES or AAudio, a 24-bit FLAC playing: Audio Info › DSP reads "PCM 32-bit float" (was "PCM 16-bit").
- [ ] Output = AudioTrack with Hi-Res off: EQ/effects still work. (Superseded by section 42: DSP now reads float here too.)
- [ ] After this update, on Bluetooth buds or the speaker: Audio Info › Resampler shows SoX converting 44.1 kHz → 48 kHz (the phone's rate), not "No resampling"; Fidelity no longer lists "System mixer resamples".
- [ ] Wired headphones / USB DAC still follow each track's rate.
- [ ] Switching between AudioTrack, AAudio, Oboe and OpenSL ES while playing: sound continues on each, no silence or noise; OpenSL ES shows "OpenSL ES" in Audio Info › Output.
- [ ] Underruns in Audio Info › Output stay at 0 over a few songs on Oboe and OpenSL ES (no crackle).
- [ ] Tempo (speed) on every output: see section 42 (was a known gap here).

## 42. One processing chain on every output, speed everywhere, no re-processing (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

- [ ] Output = AudioTrack, Hi-Res **off**: EQ, bass/treble, FxSound effects and DVC all change the sound; Audio Info › DSP reads "PCM 32-bit float" (it read 16-bit before).
- [ ] Output = AudioTrack, Hi-Res **on**: the same settings now change the sound too (before, Hi-Res skipped all of them).
- [ ] Speed 0.5×, 1.5× and 2× on AudioTrack, AAudio, Oboe, OpenSL ES and USB: tempo changes on every one, pitch stays; the seek bar and lyrics stay in step; back to 1× sounds exactly as before.
- [ ] Vocal remover and "force stereo downmix" (a 5.1 file) work on AAudio, Oboe and USB, not only AudioTrack.
- [ ] Oboe / AAudio with a small buffer (40–80 ms) under load: no clicks or repeated fragments (the rest of a partly written block is no longer processed twice).
- [ ] USB DAC: a long play shows no skips; unplugging the DAC while playing does not freeze the app (audio is dropped after half a second).
- [ ] Crossfade between two loud tracks: no harsh clipping at the overlap (peak guard); quiet passages sound unchanged.
- [ ] Visualizer moves on every output.
- [ ] Bit-perfect on (where the phone supports it) with Hi-Res off: Audio Info still says bit-perfect, sound unchanged; speed is not applied in this mode (known).
- [ ] Pause / play / seek fades still smooth on every output.

## 43. Resampler: true engine, SoX steps and phase, no lost tails, real rates (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

- [ ] Resampler engine = SoX, a 44.1 kHz song on Bluetooth or the speaker: Audio Info › Resampler shows "SoX – very high quality (28-bit)" (or the step chosen), with no fallback line.
- [ ] Each of the four quality steps with SoX gives a different Audio Info line (16, 20, 28, 32-bit) and playback stays clean; 32-bit may use more battery.
- [ ] Settings › Resampler Phase = Minimum, then Intermediate: Audio Info adds "minimum phase" / "intermediate phase"; with the Built-in or SWR engine nothing about phase is shown.
- [ ] Changing resampler quality or phase while a song plays: no click or dropout at the change.
- [ ] The last note of the last song in the queue is not cut short (with resampling active).
- [ ] Gapless album with mixed rates (44.1 then 96 kHz) on wired/USB with gapless rate switch: the end of each track is complete before the output reopens.
- [ ] Starting a 44.1 kHz song on the speaker (48 kHz output) with Built-in sinc at Very High: no stutter at the start.
- [ ] Settings › Output sample rate on Bluetooth or a DAC that reports its rates: only those rates (plus Follow Track and the current choice) are listed.
- [ ] Audio Info › Resampler never shows "Output stream opened at …" in normal use; if it does, note the output and rates.

## 44. ReplayGain timing and DVC per output (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

- [ ] Auto ReplayGain on, fresh app start, play a tagged quiet track: it starts at its final level; no jump in the first second.
- [ ] Gapless album where the tracks' gains differ: each track's level changes exactly at its start, with no click; Audio Info shows the new track's gain.
- [ ] Shuffle or reorder the queue while a track plays: the next track still starts at its own gain.
- [ ] A track with a positive gain tag but no peak tag (peak protection on): loud passages don't distort; it plays a little quieter than the tag asks if it would clip.
- [ ] Bit-perfect on: Audio Info shows 0 dB ReplayGain.
- [ ] Turn DVC on with the system volume low: no loud burst; the level settles near where it was.
- [ ] DVC on, speaker at one level, headphones at another: unplug and replug; each output returns to its own MadMax volume.
- [ ] DVC on with Bluetooth excluded: move from speaker to Bluetooth, turn DVC off, go back to the speaker: the speaker's original system volume comes back (not stuck at max).
- [ ] DVC off, No DVC headroom = Auto, EQ with +6 dB boost: the level drops by about 6 dB; with a flat EQ nothing changes.
- [ ] No headroom gain switched on for headphones only: the speaker still gets the headroom.
- [ ] USB DAC (driver path) with DVC on: Audio Info › Volume says "DVC, then USB volume" and the volume keys change the level.


## 45. True bit-perfect and USB clock, rates and idle (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

- [ ] Bit-perfect on, DVC off, USB DAC with Hardware volume: Audio Info › Bit-perfect says Active with "no DSP, ReplayGain, fades, DVC or software volume".
- [ ] Same setup: pause and play, skip tracks: no fade is heard and pause is immediate.
- [ ] Bit-perfect on, then turn DVC on while playing: within a moment Audio Info says Not active (DVC) and the level does not jump to full volume.
- [ ] Bit-perfect on with USB volume mode Software: Audio Info says Not active and names the volume mode.
- [ ] Android 14+, USB headset via the platform route, Hi-Res Output off: a 16-bit track is bit-perfect; a 24-bit track says Not active with "24 bits".
- [ ] A 16-bit track followed by a 24-bit track at the same rate (bit-perfect on): the output reopens between them; Audio Info changes.
- [ ] Bit-perfect on with crossfade on: tracks play gapless; Audio Info › Crossfade says off.
- [ ] USB DAC: Audio Info › USB shows the clock (async with a measured rate near the nominal one, or host-paced) and "rate confirmed by the DAC".
- [ ] USB DAC that lacks 88.2 kHz: an 88.2 kHz track plays at the right speed; Audio Info's rate decision names the rate used and why.
- [ ] Long playback (30 min+) on an async DAC: no clicks or dropouts building up over time.
- [ ] Pause for longer than "Release DAC when paused", then play: playback resumes correctly at the right rate (a short delay is expected).
- [ ] "Release DAC when paused" = Never: a long pause, then play, resumes at once.

## 46. DSP bypass, limiter and safe EQ changes (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

- [ ] Settings › Audio › Equalizer & Tone › "Bypass all DSP" while a boosted EQ plays: the EQ stops within a moment, with no click; switching back brings it back with no click or burst.
- [ ] With the bypass on: volume, fades, ReplayGain and speed still work; Audio Info lists no effects.
- [ ] Bypass on for a while, then off: the first moment after switching back has no stale reverb or echo.
- [ ] Fresh install (or limiter never touched): the limiter switch shows on.
- [ ] Limiter on, EQ flat and no effects: a loud 0 dBFS master plays unchanged (Audio Info shows no Limiter row and no limiter gain).
- [ ] Limiter on, +12 dB bass boost on a loud track: no audible clipping or pumping; Audio Info shows limiter gain below 0 dB.
- [ ] Night Mode on with high makeup gain and the limiter on: peaks stay under the ceiling (Audio Info peak out).
- [ ] Parametric EQ: add an All-pass band; the level does not change; it saves and reloads.
- [ ] Import an AutoEQ / Equalizer APO file with an "AP" filter line: the band is imported as All-pass.
- [ ] 10-band EQ with +12 dB at 16 kHz on a 22.05 or 32 kHz file: no boost appears in the mids or lows.
- [ ] Drag EQ sliders and parametric nodes fast while playing: no crackles, bursts or dropouts.
- [ ] Change Bass Enhance cutoff, Loudness level and Spatial room size while playing: no crackles.

## 47. Dither at the real output depth and Float64 EQ (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

- [ ] AAudio, output format 16-bit, Dither on: Audio Info's stream line ends in "dither: … at 16 bits" with the chosen type.
- [ ] AAudio, output format 24-bit (if the phone opens it): Audio Info says "at 24 bits".
- [ ] AAudio or Oboe on a float stream: Audio Info says "dither: none by MadMax (float goes to Android …)".
- [ ] Oboe and OpenSL ES at 16-bit: same as AAudio; a quiet fade-out sounds smooth, not gritty.
- [ ] Dither type Shibata at 96 kHz: Audio Info says it fell back to triangular for 96 kHz.
- [ ] USB DAC (16-bit or 24-bit): the USB line in Audio Info ends in "dither: … at 16/24 bits"; playback is clean.
- [ ] USB DAC that is 24-bit in 32-bit slots: playback is clean (no loud noise, no level change) after the new 24-bit packing.
- [ ] USB DoP (DSD over PCM): the DAC still shows DSD, and Audio Info says "dither: off (DoP / DSD)".
- [ ] Bit-perfect on: Audio Info says "dither: off (bit-perfect)"; the DAC's bit-perfect indicator (if it has one) stays lit.
- [ ] Turning Dither off: Audio Info says "dither: off" on every route.
- [ ] Float64 equalizer on with a long parametric EQ: no click when switching it on and off while playing; "Float64 EQ" shows in the active effects; CPU use stays reasonable.

## 48. DSD to PCM converter and native DSD (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone or a DAC.

- [ ] DSF (DSD64) with DSD output PCM: plays at 176.4 kHz; Audio Info's decoder says "MadMax DSD converter".
- [ ] Same file at DSD to PCM rate 88.2 kHz: plays at 88.2 kHz, level the same as before.
- [ ] DFF (uncompressed) DSD64 and a DSD128 file: play; seeking is quick and clean.
- [ ] DSD256 and DSD512 files: play without stutter (CPU and battery acceptable).
- [ ] A 48 kHz-family DSD file (3.072 MHz): plays at 192 or 96 kHz.
- [ ] DST-compressed DFF: still plays (through FFmpeg).
- [ ] A DSD file sounds as loud as the FLAC of the same master (no level jump compared with the old build).
- [ ] DoP still works as before on a DSD DAC (DSD output: DoP).
- [ ] Native DSD on a DSD DAC that has a native mode (volume low first): the DAC shows DSD, Audio Info says "native DSD64 (raw data ...)", the music is clean.
- [ ] Native DSD on a DAC without a native mode: Audio Info says it was sent as DoP.
- [ ] Native DSD, then a PCM track after a DSD track (gapless): the PCM plays normally, no noise burst.
- [ ] 32-bit PCM on a DSD DAC that has a native DSD mode: plays as PCM (never noise).

## 49. Audio Info truth, per-device profiles, reset (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

- [ ] Speaker, AAudio: Output Device › Route says "reported by the output stream" and names the speaker.
- [ ] Bluetooth headset connected but media on the speaker (if the phone allows it): Audio Info names the speaker, not the headset.
- [ ] AudioTrack on Android 13+: Route says "Android's media route"; on Android 12 or older it says "guessed".
- [ ] USB DAC on MadMax's driver: Route says "opened by MadMax's USB driver".
- [ ] Output › Requested vs actual: output format 24-bit on a phone that refuses it shows "set 24-bit integer, running 32-bit float".
- [ ] Requested vs actual: sample rate and buffer rows match what was set on AAudio; AudioTrack shows its real format.
- [ ] Processing stages: with Bypass all DSP on, EQ/tone/effects/limiter say bypassed, volume and ReplayGain stay active.
- [ ] Processing stages: bit-perfect and DoP give the right states; tapping a line opens its setting.
- [ ] Change the output format with Audio Info open: it updates within about 2 seconds.
- [ ] Per-device on: two different headphones each keep their own EQ; a new headset starts from the Wired/Bluetooth settings.
- [ ] Saved device settings: lists the devices by name; forgetting one works.
- [ ] Reset audio settings: asks first; afterwards EQ is on and flat, bit-perfect off, defaults everywhere, the 60 RS effects on; profiles, presets and USB fixes are still there.

## 50. Signal tests and the four outputs (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

What the unit tests already check on the PC (no phone): the analysers against known signals; TPDF dither at −96.3 dBFS (16-bit) and −144.5 dBFS (24-bit) rms on the integer grid; dithered 16-bit THD+N at the theoretical floor; dither removing low-level distortion; noise shaping moving noise out of the midrange; 16/24/32-bit conversions bit-exact; the DSD converter's THD+N and its rejection of an ultrasonic tone that would alias.

What only the phone can check is below. **Settings › Audio › Signal test** runs the real native resampler and DSP on the phone with test signals. It measures MadMax's processing, not Android, the DAC or the headphones.

### Signal test (any output)

- [ ] Signal test runs in a few seconds, the app stays responsive, and music that is playing does not stop or change.
- [ ] Every line says PASS or INFO. Write down any FAIL with its value.
- [ ] Resampler THD+N (44.1 → 48, 48 → 44.1, 96 → 44.1) is −90 dB or lower with the default resampler, and with SoX if this build has it.
- [ ] Alias rejection is 90 dB or more; response at 10 kHz is within ±0.1 dB.
- [ ] DSP bit-exact says "exact" and DSP latency is a small, steady number of samples.
- [ ] EQ accuracy (sine and sweep) is +6 dB within 0.3 dB; limiter ceiling is −1 dBFS or lower.
- [ ] Dither 16-bit and 24-bit are on the grid at about −96.3 and −144.5 dBFS.
- [ ] "Bass and treble accuracy" is PASS (worst error 0.1 dB or less).
- [ ] "Noise-shaped dither 16-bit" is PASS (10 dB or more, on the grid).
- [ ] Change the resampler setting (type, quality, cutoff) and run it again: the resampler line names the new setting and the numbers change the way the setting should.

### Phone speaker

- [ ] Audio Info names the speaker; the requested vs actual rows match what was set.
- [ ] A −1 dBFS 1 kHz test tone at full volume does not distort more than other players do at the same level.
- [ ] Volume steps are even; no click when starting or pausing.

### Wired headphones (3.5 mm or a USB-C adapter used through Android)

- [ ] Audio Info names the wired output; the sample rate the phone runs matches Requested vs actual.
- [ ] Silence between tracks is silent (no hiss rising with dither off, a faint even hiss with dither on at 16-bit).
- [ ] A 20 Hz – 20 kHz sweep plays smoothly with no jumps in level or crackles.

### Bluetooth

- [ ] Audio Info names the headset and the codec Android reports; bit-perfect is shown as not possible.
- [ ] Sweep and test tone play without dropouts at the phone's usual distance.
- [ ] Switching from Bluetooth to the speaker and back keeps playing, and Audio Info follows within about 2 seconds.

### USB DAC

- [ ] With MadMax's USB driver and bit-perfect on: the DAC shows the file's own rate (44.1, 96, 192 kHz) for each test file.
- [ ] Bit-perfect on a DAC that can record (or a USB loopback): a recorded test file matches the original sample for sample (the PC check, with the recording and the file side by side).
- [ ] Without bit-perfect, at 24-bit output with dither on: the DAC shows 24-bit and Audio Info's dither line says 24-bit.
- [ ] Unplugging the DAC while playing: playback pauses or moves to the speaker without a loud burst.

## 51. Sound Effects and the main pipeline (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

- [ ] Signal test: "Volume Leveler keeps the volume" says PASS (about −20 dB).
- [ ] DVC on, 60 RS sound (leveler on): turn the volume down 10 steps; it stays down, with no slow creep back up over the next seconds.
- [ ] Pause and play with fades on, leveler on: the fade-out goes all the way down smoothly, and the fade-in has no jump at the end.
- [ ] A notification ducks the music, leveler on: the music stays ducked until the notification ends.
- [ ] Effects master switch off: Audio Info › Processing stages lists no effect, and the sound changes back.
- [ ] Bit-perfect on: Audio Info lists no effects, and the USB DAC shows the file's rate.
- [ ] "Allow system effects" off (default): the phone's own equalizer or Dolby setting does not change MadMax's sound on AudioTrack.

## 52. FxSound preset layer removed (2026-12-25)

Built and unit-tested only. Nothing here has been tried on a phone.

- [ ] Update over the previous build: the sound is the same as before the update (effects that were on stay on; with the old FxSound switch off, they stay off).
- [ ] Equalizer › Effects tab: Clarity, Reverb, Spatial Audio, Volume Leveler, Bass Enhance and "Turn all effects off"; no FxSound switch, no "my PC" or "60 RS" rows.
- [ ] Equalizer presets: "FxSound 60 RS" and "FxSound General (my PC)" are gone; your own presets and imported ones are still there.
- [ ] Importing a .fac file is refused like any unreadable file; AutoEQ / Equalizer APO files still import.
- [ ] Fresh install: every effect is off.
- [ ] Best sound: decoder, SoX, dither and limiter set as before; the EQ and effects are not changed.
- [ ] Audio Info lists the effects by the new names.

## 53. Skip silence for music and resume on reopen (2026-12-25, code only)

- [ ] Skip silence on: a song with silence at the start starts at its first sound; the silence at its end is cut.
- [ ] A song with short pauses (a quiet bridge, a classical rest) plays them in full.
- [ ] A song with a long hidden-track gap: the gap is shortened to about 2 seconds.
- [ ] Seeking into a pause inside a song plays the pause, it does not jump ahead.
- [ ] "Silence level" slider: −80 keeps quiet fade-outs; −40 also cuts tape hiss. Applies from the next song.
- [ ] Skip silence off: nothing is cut anywhere.
- [ ] Resume on app start on: pause, swipe the app away (service keeps running), reopen it: playback starts. Rotating the phone while paused does not start it.

## 54. Storage removal and USB volume range (2026-12-25, code only)

- [ ] Play a song from an SD card or USB drive, eject it in Settings: playback stops, no error, queue and position kept.
- [ ] Put the drive back with "Wait for storage" on: the song resumes where it stopped. With it off: it stays stopped until Play.
- [ ] Remove a drive that holds a song that is not playing: nothing happens to playback.
- [ ] USB DAC with a software volume: log shows "volume range … asked, … sent"; the DAC plays at full level, not stuck low.
- [ ] USB DAC with a hardware knob only: log shows the range was not answered; playback is unchanged.

## 55. Tracker modules (2026-12-25, code only; libopenmpt 0.8.11 source added, not built)

- [ ] Build log says "MadMax tracker modules (libopenmpt): enabled".
- [ ] A folder with .mod, .s3m, .xm and .it files: after a scan each shows with its title (or file name), artist when the file has one, the right length, and the format as genre.
- [ ] A camcorder .MOD video in the same folder is not added.
- [ ] A .j2b (Jazz Jackrabbit 2) file plays (needs zlib, which this build links).
- [ ] Each plays start to end and stops at its real end (no endless loop).
- [ ] Seeking to the middle and near the end lands at the right time.
- [ ] Audio Info: compression "Rendered from the score (tracker module)", decoder reason names libopenmpt, input 48 kHz.
- [ ] EQ, DVC, effects and crossfade work on modules like on any song.
- [ ] Memory: play a 10-minute module; the app's memory stays near what a FLAC uses (no jump of 100+ MB).

## 56. Drag to queue (2026-12-25, code only)

- [ ] Songs list: touch a song, move right: it lifts at once and follows the finger; "Add to queue" slides in at the right edge.
- [ ] Release on the target: "Added to queue"; the song is last in the queue; the playing song keeps playing from the same point.
- [ ] Release anywhere else, or move back left first: the song flies back to its row; the queue is unchanged; nothing starts playing.
- [ ] A plain tap still plays; up/down still scrolls (including a slightly sideways scroll); a long press still opens the menu.
- [ ] Same from: album, artist, playlist, folder, genre and year pages; Favorites, Recently added/played, Most played/skipped; Search results; the folder tree (songs and sub-folders).
- [ ] Dragging an album, artist, playlist, folder or genre row adds all its songs, in the order its page shows them.
- [ ] Grid layout: dragging a tile right works the same.
- [ ] The playing queue's own drag-to-reorder and swipe-to-remove are unchanged.
- [ ] Rotate or leave the screen right after a drop: no crash.

## 57. Balance at centre (2026-12-25, code only)

- [ ] Settings › Signal test: "Balance" passes (0.00 / 0.00 dB at centre) and "Balance change glides" passes; "DSP bit-exact (everything flat)" passes (it failed before this fix).
- [ ] With the balance untouched, a stereo track is about 3 dB louder than before the fix (same volume step).
- [ ] Turning the balance knob fully left/right silences the other side; moving it is smooth, no clicks.
- [ ] Balance at centre after a DSP bypass toggle, a track change and an output change: still unity.

## 58. No allocation on the mixer thread (2026-12-25, code only, roadmap R2)

- [ ] Play 10 minutes on each output (AudioTrack, AAudio, Oboe, USB DAC): no new glitches; Audio Info buffers and underruns still shown and updating.
- [ ] Android Studio memory profiler, steady playback on AAudio: no allocations on the mixer thread between track changes (allocations at a track/format change are expected).
- [ ] Speed 0.5× and 2×, with SoX and with SWR resampling (44.1 kHz track to a 48 kHz output): sound unchanged, no clicks.
- [ ] USB DAC: DSD remastering on/off and a DSD (DoP) file still behave as before; unplug and replug the DAC, then play again.
- [ ] Visualizer still moves with the music.
- [ ] `RealtimeAllocationContractTest`, `PcmUtilsReadAtTest`, `SinkStatsTest`, `SpeedStageTest` pass.

## 59. DSP settings from the UI thread (2026-12-25, code only, roadmap R4)

- [ ] While playing, drag every Equalizer, Tone, Width, Balance and Reverb slider quickly: each change is heard within a block (about 20 ms), and the final position is what plays.
- [ ] Switch graphic EQ and parametric EQ back and forth while playing: no crash, the right curve plays.
- [ ] Change the visualizer resolution while playing, several times: no crash, visualizer keeps moving.
- [ ] Play a 44.1 kHz then a 96 kHz track (the DSP is recreated) while moving a slider at the change: no crash, settings kept.
- [ ] Audio Info: the signal meter line appears from the second refresh on and updates.
- [ ] `DirtyBitsTest`, `DspThreadContractTest` pass.

## 60. Track changes with SoX/SWR, Bluetooth rate, folder tap (2026-12-25, code only)

- [ ] Resampler SoX, Very High; output fixed at 48 kHz; play a 44.1 kHz album gapless: Audio Info underruns do not rise at track changes.
- [ ] Same with FFmpeg SWR, and with a 96 kHz track after a 44.1 kHz one.
- [ ] Change the resampler quality during playback: the next track uses the new setting (Audio Info).
- [ ] Bluetooth earbuds: Audio Info Resampler shows the Android conversion when the codec is readable; otherwise the Connection line says "codec not readable".
- [ ] Folders: tap a song in a folder that has sub-folders: it plays at once, no "Play Songs?" box; the queue is this folder's songs from the tapped one. Shuffle still asks.
- [ ] `ResamplerHandoffTest` passes.

