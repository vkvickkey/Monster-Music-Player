# MadMax audio engine audit (2026-12-25)

Read-only audit of the real code paths, done before the "Poweramp-level audio engine" batches
(Phase 18: audit first). Each claim was followed from the Kotlin preference through the
processor and JNI into C++. Nothing here is device-tested.

Status words:
- **WORKING**: the setting really changes the audio or the output.
- **PARTIAL**: real, but something listed is missing or wrong.
- **MISSING**: not there.
- **MISLEADING**: a setting or label exists, but the engine does something else.

## The pipeline after Batch A (built and unit-tested 2026-12-25, not device-tested)

```
File → Extractor → Decoder (FFmpeg first, or Android MediaCodec)
     → VirtualAudioSink (one per player; byte-swap, any PCM → float)
     → SharedAudioMixer: channel matrix (also the forced surround → stereo downmix)
                          → resampler (Built-in / SoX / SWR) × (ReplayGain × software volume)
                          → crossfade gains → sum → float (16-bit only for an engaged bit-perfect stream; no soft clip)
     → MadMaxAudioSink.runChain, the same on every route, once per block:
         vocal remover → DVC / fades / ducking → native DSP → Night Mode → peak guard (above −0.18 dBFS only)
         → visualizer → speed and pitch (Media3 Sonic, float)
       The processed block is kept until the output has taken all of it (no re-processing on a retry).
     → AudioTrack (float, no Media3 processors) | AAudio / Oboe / OpenSL ES | USB driver (+ software volume,
       DSD remaster; waits when the ring buffer is full, drops only after 500 ms of no progress)
Bit-perfect integer stream on AudioTrack: passed through untouched. DoP: no gain, effects or speed.
```

Not changed by Batch A, still open: Night Mode runs after the DSP's limiter (its overs are now caught by the
peak guard, not by the limiter) → Batch E. DVC and fades still apply in bit-perfect → Batch D. No route
dithers now (every route takes float; the Dither row is no longer listed as active) → Batch F. Speed is not
applied to a bit-perfect stream or DoP. The service's unused renderers factory still builds an old-style
chain; no player uses it.

## FxSound preset layer removed (code only 2026-12-25: not built yet, not device-tested)

FxSound itself was never part of MadMax: no FxSound or DFX code, library, native file, Gradle
dependency, manifest entry, asset or service. What existed was MadMax's own layer that read FxSound
preset numbers and set MadMax's effects from them. Removed on request:

- `.fac` preset import (`core/eq/FxSoundPreset`, its two tests) and the effects stored with
  imported presets. Presets already imported keep their EQ, as ordinary presets.
- `FxSoundPreferences`: the fresh-install "60 RS" default, "Use my PC FxSound sound", "Use my
  FxSound 60 RS sound", and the two presets it added by itself ("FxSound 60 RS", "FxSound General
  (my PC)"; deleted once from phones that have them, only if MadMax had recorded adding them).
- The FxSound master switch and the FxSound names. The Effects tab now shows MadMax's own effects
  under their own names: Clarity, Reverb, Spatial Audio, Volume Leveler, Bass Enhance, plus "Turn all
  effects off". Audio Info uses the same names.
- "Best sound" no longer changes the EQ or effects; "Reset audio settings" now leaves every effect off.
- NOTICE: the FxSound preset-format credit is gone with the import.

At start-up `EffectsPreferences.removeFxSoundSettingsOnce` deletes the old keys. If the old master
switch was off, the effects it silenced are first switched off one by one, so nobody hears a change.
Kept untouched: EQ, bass and treble, the five effects and their DSP, Volume Leveler (with the fix
below), resampler, ReplayGain, DVC, bit-perfect, outputs and USB.

## Sound Effects audit (built and unit-tested 2026-12-25, not device-tested)

Checked whether the Sound Effects (the FxSound-style Effects tab and Android's system effects)
conflict with the main pipeline. Found from the code:

- **No Android AudioEffect objects.** MadMax creates no Equalizer, BassBoost, Virtualizer,
  LoudnessEnhancer or DynamicsProcessing. Media3's spatializer is off
  (`SPATIALIZATION_BEHAVIOR_NEVER`). Android's own effects (MusicFX, Dolby, the phone maker's)
  are only told about MadMax's AudioTrack session when "Allow system effects" is on, which is
  off by default (`AudioPreferences.isSystemEffectsAllowed`, `SessionAnnouncer`), and Audio Info
  counts them only on AudioTrack without bit-perfect. No change.
- **MadMax's effects run once, inside the DSP**, after EQ and tone and before reverb, Night Mode and
  the limiter (`dsp-engine.cpp`, stage 6a). They are skipped by the global DSP bypass,
  bit-perfect and DoP (`MadMaxAudioSink.runChain`), and the limiter acts whenever one is on.
  Bass Enhance, Clarity, Spatial Audio and Ambience (reverb) shape the sound by design and touch
  no other setting. No change.
- **Loudness** has no control in the app and is off by default, so it never runs. No change.
- **Volume Leveler: real conflict, fixed.** It is an automatic gain control (0.4 s RMS, up to
  ±12 dB) that runs after the volume stage (DVC volume, ducking, fades, no-DVC headroom). It
  measured the signal after that gain, so turning the volume down, a fade-out or ducking read as
  quieter music and the leveler raised it back, up to +12 dB over about 2.5 s. With the leveler
  at 100 % and the volume 20 dB down, the code's numbers give an output only about 13 dB down. Headroom kept for
  EQ boosts was undone the same way. It is on by default through the "60 RS" starting sound.
  Fix: before each block the sink passes the volume stage's gain
  (`VolumeFadeProcessor.appliedGain`) to the DSP (`DspProcessor.setLevelerInputGain`, new JNI),
  and the leveler divides it out of what it measures (`levelerInputGain`; when muted it keeps the
  last reading). The leveler now levels the music, and the volume, fades, ducking and headroom
  pass through unchanged. Nothing was removed.
- Still true by design: the leveler also evens out loudness between songs, which overlaps with
  ReplayGain (applied earlier, in the mixer). With both on, ReplayGain sets the track level and
  the leveler then moves it toward its target by its amount. It is the user's choice; turn the
  leveler off to keep ReplayGain's album levels exactly.

Checks: a JVM test that the volume stage reports the gain it applied, and a new Signal test line,
"Volume Leveler keeps the volume" (−20 dB volume must give −20 dB out, ±0.5 dB, leveler at 100 %).

## Batch I, signal tests (built and unit-tested 2026-12-25, not device-tested)

**Signal toolkit** (`core/signal`, MadMax's own code from the textbook definitions):
- `SignalGen`: sine, exponential (Farina) sweep, seeded white noise, impulse.
- `SignalAnalysis`: radix-2 FFT, power spectrum (rectangular for coherent tones, 7-term
  Blackman-Harris otherwise), THD+N over 20 Hz – 20 kHz with the worst single spur and where it is,
  tone level, RMS/peak, impulse position, integer-grid check, bit-exact compare with delay search,
  and frequency response from any input (sweep, noise or impulse).
- Checked against signals with known answers (a −60 dB harmonic reads −60.00 dB, a two-tap filter's
  response matches its formula within 0.05 dB).

**Signal tests on the PC** (unit tests):
- Dither and quantizer: TPDF gives −96.3 dBFS rms at 16-bit and −144.5 at 24-bit, on the
  integer grid. Dithered 16-bit THD+N of a −1 dBFS sine sits at the theoretical floor (−92.7 dB).
  At −90 dBFS, plain rounding makes harmonics and TPDF leaves only noise. Shibata noise shaping
  puts less noise at 2–5 kHz than at 17–20 kHz.
- Integer conversions: every 16- and 24-bit code survives; 32-bit holds every float exactly.
- DSD converter: a DSD64 sine comes out at the right level and clean; a 76.4 kHz tone that would
  fold to 11.8 kHz at 88.2 kHz is removed by more than 98 dB.

**Signal test on the phone** (Settings › Audio › Signal test, `engine/diagnostics/SignalTest`).
Separate instances of the real native code, fed with generated signals, off the main thread; playback
is not touched and nothing plays:
- Resampler with the user's settings: THD+N of 1 kHz at 44.1 → 48, 48 → 44.1 and 96 → 44.1 kHz
  (limit −90 dB), alias rejection of 23.5 kHz at 48 → 44.1 kHz (limit 90 dB), level at 10 kHz
  (±0.1 dB) and 20 kHz (shown), and the engine that really ran.
- DSP: impulse latency; bit-exact with everything flat, every sample compared after that delay;
  EQ +6 dB at 1 kHz with sines and with a sweep (±0.3 dB); limiter ceiling with the boost on a
  −1 dBFS sine; native dither at 16 and 24 bits on the grid at the expected noise level.
- PASS/FAIL against the limit, INFO for readings without one. The text also goes to logcat.

What it does not measure: anything after MadMax (Android's mixer, the codec, the DAC, headphones).
That needs a recording of the output, which the device checklist (section 50) covers per output.

## Batch H, Audio Info truth, per-device profiles, reset (built and unit-tested 2026-12-25, not device-tested)

**The real output device.** Audio Info used to name the highest-priority connected device (USB, then
Bluetooth, then wired, then speaker), which is wrong whenever Android routes media elsewhere. Now, in
order of trust (`core/audioinfo/RoutedDevice`):

1. MadMax's USB driver: the DAC it opened itself.
2. The device the open AAudio or Oboe/OpenSL ES stream reports (`AAudioStream_getDeviceId`,
   `oboe::AudioStream::getDeviceId`, new JNI calls, read on the mixer thread with the other stream stats).
3. Android's media route (`AudioManager.getAudioDevicesForAttributes`, Android 13+), also used for the
   AudioTrack route and for switching per-output profiles.
4. Only then the old priority guess, and Audio Info says it is a guess.

The Output Device stage has a "Route" line saying which of these it was.

**Requested vs actual** (Output stage, `core/audioinfo/RequestedActual`): output engine (setting against the
route that really runs), sample rate (what MadMax asked for against the rate the stream, the AudioTrack or
the USB DAC really opened at), sample format (the output format setting against the stream's real format;
for AudioTrack, float against what the AudioTrack was created with; for USB, the bit-depth setting against
what the DAC negotiated, or native DSD), buffer (the setting against the measured buffer, native routes),
resampler (chosen engine against the one running), bit-perfect (set against engaged) and, for a DSD file,
the DSD output mode against PCM/DoP/native DSD. A row says "as set", "set X, running Y" or "not reported
back"; an unknown value is never shown as a match.

**Every stage's state** (new "Processing stages" stage, `core/audioinfo/StageStatus`): ReplayGain,
resampler, preamp, equalizer, tone, effects, digital volume, limiter and dither, each active, bypassed,
off, not possible or not reported, with the reason: off in settings; bit-perfect output; "Bypass all DSP
is on" (preamp, EQ, tone, effects, limiter; volume and ReplayGain keep working, as in the engine);
"DoP must reach the DAC bit for bit"; track already at the output rate; every EQ band at 0 dB; nothing in
the chain can raise peaks (limiter idle); float output, Android converts it, or 32-bit (dither not
needed). Tapping a line opens that setting.

**Refresh on settings change.** A change to any audio setting (the reset list, kept audio keys, profile
keys) rebuilds Audio Info at once and again 1.5 s later, after the output has reopened with it.

**Per-device profiles** (new switch "Separate settings per device", needs "Separate settings per
output"). Inside each category, every wired headphone, Bluetooth headset and USB DAC gets its own profile;
the phone speaker stays one. The profile id is the category plus a CRC-32 of the device's type, name and
address (`OutputProfilePreferences.deviceProfileId`); the address itself is never stored. A device seen
for the first time starts from its category's profile. "Saved device settings" lists them and forgets one
or all. Audio Info's Preset line names the device's own profile.

Profiles now also carry, stored with their type: resampler engine, quality, phase and cutoff; allowed
sample rates; crossfeed, mono, DSP bypass, Float64; DSD output mode and DSD to PCM rate; width, balance,
saturation, reverb; tone frequencies and Q; graphic EQ band count and every band layout's gains; ReplayGain
on/off, mode, preamp, untagged gain and peak protection; and every effect setting. Older profiles without
them leave the current values alone.

**Reset audio settings** (Settings, Output, last row, asks first). Removes every sound and output setting
(`preferences/AudioSettingsReset`, 100+ keys and the EQ band and effect key families), so each falls back
to its default and the engine follows through its listeners, then gives back MadMax's starting sound (the
"60 RS" effects a fresh install gets). Kept on purpose: saved output and device profiles and their
switches, EQ presets, the USB driver switch and its DAC fixes (volume mode, warm-up, full speed, volume
reset, idle release), and playback behaviour (resume, headset buttons, queue). `AudioSettingsResetTest`
reads every key in the audio preference files and fails if one is neither reset nor kept on purpose.

Tests: `RoutedDeviceTest`, `StageStatusTest`, `RequestedActualTest` (core), `AudioSettingsResetTest`,
`OutputProfileIdTest` (preferences), `AudioInfoStagesTest` (new stage, rows and route line), and
`OutputNativeContractTest` covers the two new JNI calls.

Still open: whether every phone's AAudio reports the device id (0 falls through to Android's route);
Android 12 and older still guess for AudioTrack.

## Batch G, DSD to PCM filter and native DSD (built and unit-tested 2026-12-25, not device-tested)

**DSD to PCM, before:** FFmpeg's DSD decoder (a short 8:1 filter to DSD rate / 8), then MadMax's second
stage: a Kaiser filter about 70 dB down, -6 dB at the output's Nyquist frequency, so the band just above it
folded back into the top octave.

**Now:** MadMax reads uncompressed DSF/DSDIFF itself (`DsdExtractor`, no FFmpeg needed) and converts the bits
with its own converter (`dsd/DsdBitDecoder`):

- Stage 1 filters the 1-bit stream and divides by 8 in one step. A DSD bit is +1 or -1, so each byte of
  history is a table lookup (256 entries per 8 taps): about 128 taps at DSD64 for 16 lookups per sample. It
  keeps the band up to the output's Nyquist frequency free of aliases with 120 dB of rejection.
- Then halving stages (`dsd/DsdPcmDecimator`): every stage but the last is a half-band filter (every other
  tap is zero and skipped); the last is flat (well under 0.001 dB) to 0.2268 x the output rate (40 kHz at
  176.4 kHz, 20 kHz at 88.2 kHz) and 120 dB down at the output's Nyquist frequency. Nothing folds back, and
  DSD's ultrasonic noise is removed. All Kaiser-windowed linear-phase FIRs (`dsd/DsdFilterDesign`, MadMax's
  own design from the textbook formulas).
- Output 88.2 or 176.4 kHz (the DSD to PCM rate setting), 96 or 192 kHz for the 48 kHz DSD family. DSD64 to
  DSD512. Same level as before (full modulation = full scale). Seeking restarts the filters on DSD silence.
- DST-compressed DSDIFF still goes through FFmpeg, now followed by the new halving stages.
- Audio Info names the decoder ("MadMax DSD converter ...") and, for a DSD file, says what happened to it
  ("DSD64 -> PCM 176.4 kHz by MadMax's DSD converter (120 dB alias-free filter); not DoP: ...").

**Native DSD (new DSD output choice, off by default, experimental):** "Native DSD over USB when the DAC
offers it, else DoP". Same conditions as DoP (bit-perfect, nothing that changes samples). Inside MadMax
the stream stays DoP, so every DoP safety check still applies. When DoP reaches the USB sink and the DAC's
descriptors offer a UAC2 alt-setting with the raw-data format bit (and no PCM bit) in 32-bit slots, the sink
switches the DAC to it at the DoP rate / 2 (DSD64: 88.2 kHz words) and the USB driver repacks each two DoP
frames into one 32-bit big-endian word per channel, oldest bit first (DSD_U32_BE). A sample without a valid
DoP marker goes out as DSD silence (0x69), so nothing but DSD reaches the raw input. When the audio stops
being DoP the DAC goes back to its PCM alt-setting. Audio Info says "native DSD64 (raw data, 88200 Hz x
32-bit words ...)" or why it used DoP. Not known: whether a given DAC wants exactly this word rate and byte
order (XMOS-style DACs do; some others use little-endian), which is why it is opt-in and the summary says
to lower the volume the first time.

**Fixed on the way:** the USB alt-setting chooser could pick a DAC's raw DSD alt-setting for a 32-bit PCM
request (both have 4-byte slots), which would play PCM as loud noise. PCM requests now never get a raw
alt-setting and native DSD requests only get one.

Tests: `DsdBitDecoderTest` (lookup tables equal plain bit convolution; DSD silence is silent and full
modulation is full scale; a 1 kHz sigma-delta sine comes out within 0.05 dB at DSD64 to 176.4/88.2 kHz and
DSD256 to 176.4 kHz; streaming in pieces equals one call; stage 1 at least 119 dB down everywhere that would
alias), `DsdPcmDecimatorTest` (flat within 0.001 dB at 1/20/40 kHz, tones past Nyquist folded back at least
110 dB down), `NativeDsdPackerTest` (DoP becomes the original DSD bytes in order; non-DoP becomes DSD
silence; native word rate rules; native still needs every DoP condition; the native code keeps the same
rules).

Still open: the converter runs in Kotlin on the loading thread (fast enough in the unit tests, not measured
on a phone at DSD512). Native DSD has not been tried on a DAC.

## Batch F, dither at the real output depth and Float64 EQ (built and unit-tested 2026-12-25, not device-tested)

Where MadMax turns float into integers, and what it does there now:

| Route | Who converts | Dither |
|---|---|---|
| AAudio / Oboe / OpenSL ES, 16-bit stream | MadMax (`jni/output/pcm_convert.h`) | The user's type, at 16 bits, whatever format was asked for (a 16-bit stream the phone forced on a float request is dithered too). |
| AAudio / Oboe / OpenSL ES, 24-bit packed stream | MadMax | The user's type, at 24 bits. Before, 24-bit had none. |
| AAudio / Oboe / OpenSL ES, 32-bit integer or float stream | MadMax (32-bit) / Android (float) | None. 32-bit holds every float sample exactly; a float stream is converted by Android, which MadMax can't dither. Audio Info says which. |
| AudioTrack (always float since Batch A) | Android | None by MadMax, said so in Audio Info and in the setting's summary. |
| USB DAC driver | MadMax (`UsbIsoStream::convertAndPack`, on the USB thread) | The user's type at the DAC's real depth: 16 in 2-byte slots, 24 in 3-byte slots, 24 for a 24-bit DAC in 4-byte slots (rounded at 24 and shifted up, where it used to be rounded at 32 and cut by the DAC), none for a 32-bit DAC. Before, USB had no dither at all. |
| USB DoP, remastered DSD, bit-perfect (any route) | - | Never. Kotlin hands the output "off" and the USB stream also checks its own DoP state. |

- One dither engine (`jni/output/dither.h`, `madmax_dither::Ditherer`) serves the DSP, the AAudio/Oboe/OpenSL ES
  converter and the USB driver: the same 9 types (rectangular, TPDF, high-pass TPDF, Lipshitz, F-weighted,
  improved E-weighted and 3 Shibata shapes, the SoX tables keeping their LGPL attribution), per-channel error
  history, double maths (a float can't carry ±1 LSB on top of a loud sample at 24 bits). Shaped types that have
  no table for the rate fall back to TPDF, and Audio Info says so.
- No double dither: the DSP's own dither only ever ran on Media3's integer chain, which no route uses for output
  now; the output converters are the single place. The old "native 16-bit dithers instead of the DSP" rule
  (`OutputPcmFormat.outputDithers`) is gone, replaced by `core/output/OutputDither`.
- The settings reach the audio threads through `engine/output/OutputDitherSetting`, set by
  `AudioProcessorManager.applyOutputStages`. The sink hands each route its type before every write; only a
  change crosses JNI.
- The AAudio/Oboe writers now take a sample count from Kotlin, so a part-written block no longer copies the
  array on the audio thread.
- Audio Info: the stream format line ends in what dither really does ("dither: Shibata noise shaping at 16
  bits", "dither: not needed (32-bit …)", "dither: none by MadMax (float goes to Android …)", "dither: off
  (bit-perfect)"). The USB DAC line does the same at the DAC's depth, from the driver.
- **Float64 equalizer** (Settings › Equalizer & Tone, off by default): the EQ bands (graphic or up to 64
  parametric) and the bass and treble shelves run as one 64-bit cascade, widened once and rounded to 32-bit
  float once at the end, instead of after every band. NEON two-lane f64 on arm64. Same filter state as the
  float path, so switching is seamless. Scope, said plainly: only that cascade. The rest of the chain stays
  32-bit float (each biquad already computed its sum in double before). Shown as "Float64 EQ" in the active
  effects when it is doing work.

Tests: `OutputDitherTest` (depth, type, DoP/bit-perfect, USB depth, Audio Info wording),
`OutputNativeContractTest` (dither type numbers against `dither.h`; every AAudio/Oboe/USB/DSP `external fun`
has its JNI function; the writers take the count), `PcmQuantizerTest.usbSlotsTakeTheDacsRealDepth`, and the
existing `DitherTest` on the double-maths Kotlin reference. Native code is checked by the NDK build only (no
host compiler here).

Still open: the AudioTrack route can't be dithered by MadMax (Android converts float). The Float64 option
does not extend to the other stages. Nothing here has been heard on a phone or measured with a DAC.

## Batch E, DSP bypass, limiter and safe parameter changes (built and unit-tested 2026-12-25, not device-tested)

Processing order on every route now:

```
DVC / fades / ducking → [ karaoke → DSP up to the limiter → Night Mode → limiter → dither ] → peak guard
                         └──────────── skipped by the global DSP bypass (20 ms blend) ────────────┘
```

- **Global DSP bypass** (Settings › Audio › Equalizer & Tone, "Bypass all DSP"). Turns off the
  preamp, EQ, tone, every effect, Night Mode, karaoke and the limiter. Volume, fades, ReplayGain,
  resampling, speed and the final peak guard keep working. Switching it blends processed and
  unprocessed audio over 20 ms (`DspBypassFade`). When processing comes back after a full bypass, every
  filter, effect, reverb and limiter memory is cleared first (`nativeDspResetState`), so no stale
  audio plays. While bypassed, Audio Info lists no effects, and auto setup counts the DSP as not in use.
- **Night Mode before the limiter.** The native chain is split into a main stage and a finish stage
  (limiter, dither, output meter, visualizer feed). The sink runs main → Night Mode → finish, so
  Night Mode's makeup gain can no longer push past the limiter's ceiling. Dither no longer has to be
  switched off for Night Mode.
- **Look-ahead limiter.** 1.5 ms look-ahead: the gain for each sample is the average, over the
  look-ahead window, of the smallest gain any sample in that window needs, then released by the
  chosen release time. The gain is already down when a peak arrives and moves smoothly (the old
  limiter dropped in one sample). The 1.5 ms delay is always there, on or off, so switching it
  never jumps. A layout with more than 2 channels uses the old instant limiter.
- **Limiter on by default, auto.** The switch now defaults to on. The limiter only acts when
  something in the chain can raise peaks (preamp boost, EQ or tone, width, balance, saturation,
  reverb, crossfeed, mono, an effect, Night Mode or karaoke). With nothing on, audio is left exactly
  as it is, so a master peaking at 0 dBFS is not touched. Audio Info's meters and stage list follow
  the real state. Auto headroom itself was already in Batch C (no-DVC headroom Auto and DVC "Smooth
  EQ at high volume").
- **All-pass filter** (parametric EQ type 7, RBJ). Flat level, phase turns through 180° at the
  frequency. In the band editor, and read from AutoEQ / Equalizer APO files ("AP").
- **Nyquist guard.** A band at or above 0.49 × sample rate is left flat: before, a 16 kHz graphic
  band at 22.05 or 32 kHz was built above Nyquist and boosted a folded-down frequency, and a
  parametric peak was moved to just under Nyquist. High-pass, band-pass and low shelf are built at
  the guard frequency instead, since they act on everything below.
- **Safe parameter changes.** EQ and tone settings are handed to the audio thread with a seqlock:
  the settings thread writes a whole new set under its own lock; the audio thread takes it only
  when it is complete and never waits. A filter can no longer run with half of one setting and half
  of another (which can be unstable). Bass Enhance, Loudness and Spatial room changes are rebuilt on
  the audio thread instead of under it. EQ, bass and treble filter memory is cleared when a stage
  starts again after being skipped.
- **Real-time.** The DSP now works on the caller's array with its length (no per-block copy when
  the scratch array is larger), pinned with `GetPrimitiveArrayCritical`. The EQ setters copy their
  arrays with `Get…ArrayRegion`.

Tests: `DspBypassFadeTest` (5), `DspNativeContractTest` (4: filter types and stages match
`dsp-engine.h`). Full check: build successful, 507 unit tests, 0 failures. The first fade test
run found a real rounding defect (the blend stopped a hair short of its end); fixed. The native limiter, all-pass and Nyquist guard have no host-side test (no host
C++ compiler here); they need the device checks in checklist section 46.

Still open after Batch E: going to a flat EQ or tone still stops that filter at once while its
coefficients are still gliding (a possible faint click). The bypass blend briefly mixes audio that
differs by the limiter's 1.5 ms delay. Dither at the real output depth: see Batch F above.

## Batch D, true bit-perfect and USB (built and unit-tested 2026-12-25, not device-tested)

Bit-perfect:
- While bit-perfect is engaged nothing changes the samples on any route: no DVC, fade, duck,
  headroom, ReplayGain, DSP, compressor, peak guard, speed or USB software volume. Fades still
  complete at once, so pause and skip don't wait for a fade nobody hears. DoP gets the same
  pass-through (fades used to never finish on DoP).
- Bit-perfect is refused, and Audio Info says why, when:
  - DVC is on for the output (it pins the device volume at maximum, so skipping its gain would be
    full volume);
  - the USB volume mode is Software (it scales the samples);
  - on Android's bit-perfect mixer, the track is decoded at more than 16 bits and the stream would
    be 16-bit (it used to be cut to 16 bits). With Hi-Res Output on, a float stream is asked for.
  Refused means MadMax's normal processing runs.
- The decision is checked a few times a second while playing. Turning DVC on, switching the USB
  volume mode or the bit-perfect switch reopens the output at once (it used to wait for the next
  track). A 24-bit track after a 16-bit one (or the reverse) reopens it too, so the policy decides
  again for the new depth.
- Crossfade is off while bit-perfect is engaged (tracks play gapless); Audio Info shows it off.
- The USB status now says what is true: no DSP, ReplayGain, fades, DVC or software volume; volume
  on the DAC.

USB driver:
- The rate the DAC reports after a rate change is read back. UAC2 read-backs used the UAC1
  request code (0x81), which UAC2 devices stall on, so they never ran; now they use CUR (0x01).
  When the DAC stays at another rate, negotiation fails instead of streaming at the wrong speed:
  the rate is marked as not accepted and the output reopens at a rate the DAC takes (from its
  list, or the rate it said it runs at). A differing answer is read again after 50 ms (some DACs
  report the old rate at first); answers within 1 %, zero or out of range count as firmware noise;
  after 3 refusals on one connection the DAC's answer is no longer trusted, so a DAC that
  misreports still plays.
- The DAC's rates are read: UAC1 from its format descriptors, UAC2 with a RANGE request on its
  clock source. Ranges are expanded onto the standard rates. The output then picks the track rate
  when the DAC takes it, else the lowest accepted rate above it in the same family (44.1 or 48 kHz),
  then any higher rate, then the highest below. Audio Info's rate decision says why.
- Async feedback: the feedback endpoint (usage type feedback, or the OUT endpoint's synch address)
  is read continuously. Its value (16.16 at high speed, 10.14 at full speed; the other formats DACs
  are known to send are accepted when within 12.5 % of the nominal rate) sets the frames per packet,
  so the DAC's own clock paces the stream. Without one, packets follow the nominal rate as before.
- Audio Info › USB: clock mode (async with the measured DAC clock, or host-paced) and whether the
  DAC confirmed the rate.
- Release when paused: after a set time paused (Settings › USB DAC › Release DAC when paused;
  default 60 s, or Never) the streaming interface goes to its zero-bandwidth setting so the DAC can
  idle. Play programs the format again.

Still open after Batch D: an integer 24- or 32-bit bit-perfect stream on Android's mixer (now
refused, not used). The UAC2 clock-valid flag is still only logged. Feedback values are not
smoothed (each report is used as it comes). Native code (rate read-back, RANGE parsing, feedback
parsing) has no unit tests; it needs a DAC to test. Audio focus ducking does nothing while
bit-perfect is engaged.

## Batch C, ReplayGain timing and DVC (built and unit-tested 2026-12-25, not device-tested)

ReplayGain:
- Every decoded buffer carries its own track's gain from the moment it reaches the sink. The
  manager hands each sink the gains of the playing track and the next one, and the sink counts
  decoder stream changes (Media3's `setOutputStreamOffsetUs`) against player transitions, so a
  gapless track's gain starts at its first sample, not when the player reports the transition.
- The next track's gain is looked up when the current one starts. A first sample whose gain is
  still being looked up waits up to 300 ms (backpressure to the decoder) instead of playing at
  0 dB and jumping; after that it plays at unity and the real gain ramps in.
- Gain changes ramp over 20 ms in the mixer, after the resampler. The first audio after a flush
  starts at its gain with no ramp. DoP and bit-perfect output get no ReplayGain at all.
- Clip guard: a boosted track whose tag has no peak (with peak protection on) has its gain
  lowered, for the rest of the track, to the level at which its loudest block so far reaches
  just under full scale. The peak is measured before the gain, so the cut is exact.
- Audio Info shows 0 dB of ReplayGain while output is bit-perfect.

DVC:
- The system volume DVC replaces is saved per output (speaker, wired, Bluetooth, USB). Turning
  DVC off gives the current output its volume back; any other output DVC had pinned gets its own
  back the next time it is used without DVC. The old single saved value is moved to the current
  output once.
- The DVC step is remembered per output.
- Turning DVC on, or moving to another output while it is on, sets the digital gain at once
  (no smoothing) and raises the system volume 400 ms later, after audio at that gain has
  passed the output buffer. Previously the system volume went to max first.
- No-DVC headroom has an Auto choice: the level drops by exactly the largest boost of the active
  EQ (graphic layout in use, or enabled parametric peaking/shelf bands) plus preamp and tone, up
  to 12 dB. Smooth EQ uses the same boost figure. The headroom bypass is now stored per output.
- Audio Info: "DVC, then USB volume" on the USB driver path (DVC was shown as off there while
  it applied), and DVC counted as applied only when the gain really runs.

Still open after Batch C: DVC, fades and USB software volume still apply in bit-perfect on routes
other than an AudioTrack integer stream (Batch D). If the decoder gets more than one track ahead
(tracks shorter than about a second) the extra track plays at unity until it is playing. The
clip guard lets the one block that first crosses full scale ramp down over 5 ms (the output's
peak guard catches it). Output categories are per type, not per device.

## Batch B, resampler (built and unit-tested 2026-12-25, not device-tested)

- Audio Info names the engine that really runs (read from the running resampler), and says so when
  the chosen one could not start and the built-in one runs instead.
- SoX has four distinct quality recipes (16, 20, 28, 32-bit; 32-bit uses SoX's double-precision
  core) and a phase setting (linear, intermediate, minimum). Built-in and SWR stay linear phase and
  their labels don't claim otherwise. The built-in label names its stopband (80/100/120/150 dB), not
  "taps".
- The filter's tail (its last few milliseconds) is written out instead of dropped: when the
  resampler is rebuilt for a settings change or a new source rate into the same output, before a
  gapless rate switch reopens the output, and at the end of the last track.
- The built-in filter table is built on the player's thread when the track's format arrives and
  kept in a small shared cache (3 tables), so the mixer thread doesn't stall at track start.
- The fixed output-rate menu lists only rates the current output reports (all of them when it
  reports none), plus the one already chosen.
- Audio Info flags an output stream whose read-back rate differs from the rate MadMax writes.

Still open after Batch B: SoX and SWR still set up their own filters on the mixer thread when created
(only the built-in table is prepared ahead). The prewarm assumes the output stays at its current
rate; after a rate switch the table is built on first use. The "current output" for the rate menu is
still the priority guess noted under Audio Info. A stream opened at the wrong rate is shown, not
corrected.

## The pipeline before Batch A (as audited)

```
File → Extractor → Decoder (FFmpeg first, or Android MediaCodec)
     → VirtualAudioSink (one per player; byte-swap, any PCM → float)
     → SharedAudioMixer: channel matrix → resampler (Built-in / SoX / SWR) × (ReplayGain × software volume)
                          → crossfade gains → sum → write float or 16-bit
     → MadMaxAudioSink, which picks the route:
         AudioTrack:          Media3 DefaultAudioSink chain (ToInt16 → downmix → karaoke → native DSP
                              → night mode → visualizer → Sonic speed) → AudioTrack
         AAudio/Oboe/OpenSL:  DVC/fades → native DSP → compressor → visualizer → native stream
         USB driver:          DVC/fades → native DSP → compressor → software volume → USB iso stream
Native DSP order: preamp → EQ (graphic or parametric) → bass shelf → treble shelf → width → balance
     → saturation → bass enhance → loudness → clarity → spatial → leveler → reverb → crossfeed
     → swap → mono → limiter → dither
```

## Status by phase

| Phase | Area | Status | Key facts |
|---|---|---|---|
| 1 | One pipeline, float inside | **PARTIAL** | AudioTrack route without Hi-Res: the mixer writes 16-bit with no dither and soft-clips from −1.4 dBFS, *before* EQ/DVC. With Hi-Res on, Media3 skips the whole chain (verified in Media3 1.11.1 bytecode): no DSP, DVC, compressor, visualizer or speed. Night Mode runs after the limiter and dither, with up to +24 dB makeup gain. |
| 2 | Resampler engines | **WORKING** | Built-in Kaiser sinc, SoX (libsoxr 0.1.3), FFmpeg SWR, each a separate native class. Cutoff 80–99.5 %, default 97 %. Same-rate bypass works. |
| 2 | Resampler details | **PARTIAL** | SoX: two of the four quality steps are duplicates (16 = 32 = HQ, 64 = 128 = VHQ). No phase setting. Built-in "taps" are really stopband levels. A failed SoX/SWR start silently falls back to Built-in while Audio Info still names SoX. A rate change or settings change drops the filter tail (glitch). The end-of-stream tail is never flushed. The coefficient table is built on the mixer thread. |
| 3 | Dither | **PARTIAL** | Types: rectangular, TPDF, HP-TPDF, Lipshitz, F-weighted, E-weighted, Shibata ×3. On AudioTrack it dithers audio the mixer has already rounded to 16-bit. On AAudio/Oboe/USB the dither switch and type do nothing (Oboe adds plain TPDF at 16-bit only; USB adds none). No 32-bit integer dither. |
| 4A | AudioTrack | **PARTIAL** | Underruns and recovery work. The buffer setting doesn't apply. The real rate and format aren't read back. The routed device is a priority guess. |
| 4B/C | AAudio / Oboe / OpenSL ES | **PARTIAL** | Exclusive → shared fallback, integer → float fallback, OpenSL forcing and the actual API name are real. Blocking writes, not callbacks. **A partial write re-runs DVC, DSP, compressor and visualizer on the unwritten tail (glitch).** The recovery thread can use freed memory. The real stream rate isn't checked against the request. |
| 4D | USB DAC driver | **PARTIAL** | UAC1/UAC2, bit-depth scoring and warm-up are real. **No backpressure: the push result is ignored, so the ring buffer drops audio.** No async feedback endpoint. UAC2 rate ranges aren't read. A rate mismatch is only logged, and Audio Info then shows the requested rate as negotiated. Doesn't release the DAC on pause. Hardware volume has no min/max. |
| 4E | Bluetooth | **PARTIAL** | The codec is read by reflection on a hidden API, which is usually refused. Then only the app's own rate is shown. |
| 5 | Output sample rate | **WORKING** | Follow Track, fixed rate, 44.1/48 base rate, allowed-rates mask, gapless rate switch. Rates offered are 44.1–384 kHz whatever the device supports, so an unsupported rate can be shown. |
| 6 | Bit-perfect | **MISLEADING** | Android 14 mixer attributes and USB exclusive exist, and DSP, ReplayGain, resampling and soft clip are bypassed. **But DVC gain, no-DVC headroom, fades, USB software volume, karaoke and crossfade still apply** while Audio Info says bit-perfect is active. |
| 7 | DVC | **PARTIAL** | It really pins system volume and applies −60 dB..+6 dB of digital gain with smoothing. Only the Bluetooth toggle is per output. Headroom only applies when the EQ is on, with no auto mode. On enable, the system volume jumps to max before the gain has settled. Other devices stay pinned at max after DVC is turned off. Audio Info calls DVC off on USB while it is applied. |
| 8 | ReplayGain | **PARTIAL** | Tags, R128, modes, fallback, preamp and peak cap are correct, and gain is applied once in the mixer. **On a cache miss, the first play starts at 0 dB and then jumps. Gapless updates arrive late, with no ramp.** No clip guard without a peak tag. Audio Info shows gain applied even in bit-perfect. |
| 9 | EQ and tone | **WORKING** | Graphic EQ 5/10/15/31 bands. Parametric: 64 bands with peaking, shelves, LP, HP, BP and notch, per channel L/R/both. Tone shelves with frequency and Q. All-pass is missing. The 10-band path has no Nyquist guard. **No global DSP bypass.** The limiter is off by default and there is no auto headroom. Coefficient updates race the audio thread. |
| 10 | Float64 | **MISSING** | Only biquad coefficients and state are double. |
| 11 | DSD | **WORKING / PARTIAL** | DSF/DFF, DSD64–512 → PCM (decimator stopband about 70 dB), DoP over USB with guards, PCM → DSD remaster. No native DSD. |
| 12 | Per-output profiles | **PARTIAL** | Per category (speaker/wired/BT/USB), not per device. The resampler, allowed rates, ReplayGain, crossfeed, mono, width and balance aren't stored. Applied at the next stream open. |
| 13 | Buffer and latency | **PARTIAL** | 40–500 ms presets on native routes only. Real frames on AudioTrack, AAudio and Oboe. USB has no stats and a guessed latency. |
| 14 | Audio Info | **PARTIAL** | Many real values: decoder, stream format requested vs actual, USB format, bit-perfect reason, rate decision. Guessed values are shown as facts: 16-bit when unknown, device bit depth taken from capabilities, device from a priority list, "device rate" from the HAL property. No refresh on settings change. No per-stage unsupported/reason field. |
| 15 | Settings UI | **PARTIAL** | Every row is read by the engine (no dead rows). No "Reset audio settings". The "per-output headroom bypass" is really one global key. |
| — | Tempo / speed | **MISLEADING** | Works only on AudioTrack without Hi-Res. It does nothing on AAudio, Oboe, OpenSL ES, USB, or Hi-Res AudioTrack, although the player reports the new speed. Karaoke and forced stereo downmix are AudioTrack-only too. |
| — | Real-time safety | **PARTIAL** | A direct ByteBuffer is allocated per buffer on the AudioTrack DSP path. SoX/SWR vectors grow during processing. The mixer lock is shared with the decoder thread. |

## Most important defects, in fix order

1. **Default AudioTrack route degrades every track.** Undithered 16-bit rounding plus a −1.4 dBFS soft clip before the DSP, then dither on top.
2. **Hi-Res AudioTrack skips all DSP, DVC, compressor and speed.** Auto-setup turns Hi-Res on for wired outputs. With DVC on, the system volume is pinned to max and no app gain is applied.
3. **Native routes re-process the tail after a partial write** (glitches). The USB route has no backpressure (dropped audio).
4. **Bit-perfect still applies DVC, headroom, fades and USB software volume** while saying it doesn't.
5. **ReplayGain starts at 0 dB, then jumps.** Gapless gain changes land late, with no ramp.
6. **Speed, karaoke and stereo downmix do nothing** on the native and USB routes.
7. **Dither settings do nothing on native and USB routes.** SoX has duplicate quality levels. A resampler fallback is hidden.
8. **Audio Info shows guesses as facts:** device bit depth, routed device, device rate, DVC on USB, and RG in bit-perfect.
9. **No global DSP bypass, no auto headroom, no Float64, no native DSD, no "Reset audio settings".**

## Batch plan

| Batch | Contents | Defects |
|---|---|---|
| **A (part 1, built 2026-12-25)** | Float from decoder to output on AAudio/Oboe/OpenSL ES. Speaker and Bluetooth fixed to the phone's own mixer rate, so MadMax resamples instead of Android. Oboe's own converter at High quality. | Part of 1 |
| **A (part 2, built 2026-12-25)** | One float post-mix chain in MadMaxAudioSink for **every** route, AudioTrack included, which then always takes float: DVC/fades → DSP → compressor before the limiter → visualizer → speed (Sonic). Process each block once and keep it until the output accepts all of it. Remove the mixer's 16-bit soft clip. USB backpressure. | 1, 2, 3, 6 |
| **B (built 2026-12-25)** | Resampler fallback reported truthfully. Distinct SoX quality steps plus a phase setting. Keep the filter tail on rate change. Flush at end of stream. Build coefficient tables off the audio thread. Offer only rates the device supports. Read back the real stream rate. | 7, 8 |
| **C (built 2026-12-25)** | DVC per output, auto headroom, no jump on enable, restore every device's volume. ReplayGain known before the first sample, with a ramped gapless change. Clip guard without a peak tag. | 5 |
| **D (built 2026-12-25)** | True bit-perfect: bypass DVC, fades, headroom and software volume, or refuse with a reason. USB rate verification, async feedback, release on pause, UAC2 rate ranges. | 4 |
| **E (built 2026-12-25)** | Global DSP bypass, all-pass filter, Nyquist guard, limiter-on default with auto headroom, atomic coefficient updates. Night Mode before the limiter; look-ahead limiter. | 9 |
| **F (built 2026-12-25)** | Dither where MadMax converts to integers (AAudio/Oboe/OpenSL ES and USB) at the real output depth, never on 32-bit, DoP or bit-perfect, with no double dither. Optional Float64 EQ cascade. | 7, 9 |
| **G (built 2026-12-25)** | MadMax's own DSD → PCM converter (120 dB, alias-free), no FFmpeg for uncompressed DSD. Native DSD (UAC2 raw data, DSD_U32_BE) where the DAC offers it, opt-in. PCM never sent to a raw DSD alt-setting. | 9 |
| **H (built 2026-12-25)** | Audio Info: requested vs actual, the real routed device (stream id, Android 13 media route, else a labelled guess), every stage active/bypassed/off/not possible with the reason, refresh on settings change. Per-device profiles with more settings stored. "Reset audio settings". | 8, 9 |
| **I (built 2026-12-25)** | Signal tests (sine, sweep, noise, impulse; THD+N, aliasing, bit-exact): on the PC for the Kotlin DSP and DSD converter, and in the app on the phone for the native resampler, EQ, limiter and dither. The device checklist on speaker, wired, Bluetooth and USB DAC. | all |

Each batch: compile, unit tests, release build, and an entry in `DEVICE_TESTING_CHECKLIST.md`.
A batch is "done" only after phone testing.
