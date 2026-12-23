# Glitch-free setting changes, decoder/output choices, 200-song mixes, folder sorting — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Stop crackles when audio settings change, add an Automatic decoder and an OpenSL ES output, let mixes hold up to 200 songs, and sort folder lists in natural number order.

**Architecture:** Pure decisions (buffer size, ramp step, decoder mode, mix size, natural order) live in `core` with JUnit tests. The engine and UI call them. Native changes mirror the Kotlin reference, as `Dither.kt` / `dsp-engine.cpp` already do.

**Tech Stack:** Kotlin, C++ (NDK 28.2, Oboe, AAudio), Media3 1.11.1, Gradle 9.8.1, JUnit 4.

**Spec:** `docs/superpowers/specs/2026-12-23-glitch-decoder-mixes-sort-design.md`

## Global Constraints

- Output buffer: *Normal* (default) about 200 ms, standard performance mode, shared; *Low latency* = today's 40 ms exclusive mode. Bluetooth uses Normal's size or larger.
- Fades: about 20 ms for crossfeed and mono on/off; the limiter glides its gain to 1 over about 20 ms before it stops.
- Output-stage settings reach the native engine only at the start of an audio block on the audio thread.
- Decoder: Automatic (new default) = Media3 extension renderer mode "on"; Android = "off"; FFmpeg = "prefer". A one-time move switches existing users to Automatic.
- Output sink default stays AudioTrack. New choice OpenSL ES = Oboe forced to `oboe::AudioApi::OpenSLES`.
- Mix size choices 20, 50, 100, 150, 200; default 200. No repeated songs, no invented songs.
- Natural order: digit runs compare as numbers, case ignored; used for name and path sorts in Folders, Folder Hierarchy and folder pages.
- No Poweramp code, text or artwork. Do not push. Code is "built and unit-tested", never "device-tested".
- Build command (PowerShell; the cache is on C: and the project on D:, so KSP needs non-incremental):
  `$env:JAVA_HOME='D:\22\tools\jdk-21'; $env:ANDROID_HOME='D:\22\tools\android-sdk'; & .\gradlew.bat --continue '-Pksp.incremental=false' <tasks>`

## Review Focus

- Switching sink or buffer mode while playing: the old stream closes before the new one opens; no double playback. (Task 2 relies on the existing `switchAudioMode()` path; its phone check is in Task 8.)
- A device whose stream capacity is below 200 ms: the buffer is capped at capacity, never fails to open. (Task 2 test `capsAtCapacity`.)
- Toggling a stage twice within 20 ms: the ramp reverses from where it is, no jump. (Task 3 test `reversesMidRamp`.)
- Folder or song names without digits, or empty / null titles: still sort, nulls last. (Task 7 tests `plainText`, `nullsLast`.)
- A library smaller than the mix size: the mix holds every eligible song once. (Task 6 test `smallLibraryUsesAll`.)

---

### Task 0: Save the previous pass as its own commit

The 16th-pass changes (built green, 200 tests) are uncommitted in files this plan edits. Commit them first so each task commit holds only that task.

- [ ] **Step 1:** `git add -A` then check that `git status --short` lists only source, resources, schemas and docs (no build output, APKs or `prebuilt/`).
- [ ] **Step 2:** Commit with the message `feat: live-audit pass (queue sync, playlist duplicates, Shibata dither, USB DAC options, UI scale, notification buttons)` plus the Co-Authored-By line.

### Task 1: Pure helpers in core

**Files:**
- Create: `core/src/main/java/com/madmax/player/core/output/OutputBuffer.kt`, `core/src/main/java/com/madmax/player/core/dsp/StageRamp.kt`, `core/src/main/java/com/madmax/player/core/playback/DecoderPolicy.kt`, `core/src/main/java/com/madmax/player/core/library/MixSize.kt`, `core/src/main/java/com/madmax/player/core/library/NaturalOrder.kt`
- Test: the matching `*Test.kt` under `core/src/test/java/com/madmax/player/core/...`

**Interfaces (produces):**
- `OutputBuffer.MODE_NORMAL = 0`, `MODE_LOW_LATENCY = 1`, `NORMAL_MS = 200`, `LOW_LATENCY_MS = 40`, `BLUETOOTH_LOW_LATENCY_MS = 80`; `fun targetMs(mode: Int, bluetooth: Boolean): Int`; `fun frames(targetMs: Int, sampleRate: Int, burst: Int, capacity: Int): Int` (round up to whole bursts, at least 2 bursts, at most `capacity`); `fun useSharedMode(mode: Int, bluetooth: Boolean): Boolean` (true for Normal or Bluetooth).
- `StageRamp.RAMP_MS = 20`; `fun step(sampleRate: Int): Float` (= 1 / (sampleRate × 0.020)); `fun advance(current: Float, target: Float, step: Float): Float` (moves toward target by at most `step`, never overshoots).
- `DecoderPolicy.ANDROID = 0`, `FFMPEG = 1`, `AUTOMATIC = 2` (same numbers as `AudioPreferences`); `fun extensionMode(decoder: Int): Int` returning Media3's values `0` off, `1` on, `2` prefer (Android→0, FFmpeg→2, Automatic or unknown→1).
- `MixSize.CHOICES = intArrayOf(20, 50, 100, 150, 200)`, `DEFAULT = 200`; `fun coerce(size: Int): Int` (unknown → DEFAULT).
- `NaturalOrder.compare(a: String?, b: String?): Int` and `val COMPARATOR: Comparator<String?>`.

- [ ] **Step 1: Write the failing tests**

```kotlin
// OutputBufferTest
assertEquals(200, OutputBuffer.targetMs(OutputBuffer.MODE_NORMAL, bluetooth = false))
assertEquals(40, OutputBuffer.targetMs(OutputBuffer.MODE_LOW_LATENCY, bluetooth = false))
assertEquals(200, OutputBuffer.targetMs(OutputBuffer.MODE_NORMAL, bluetooth = true))
assertEquals(80, OutputBuffer.targetMs(OutputBuffer.MODE_LOW_LATENCY, bluetooth = true))
assertEquals(9_600, OutputBuffer.frames(200, 48_000, 192, 100_000))   // 50 bursts
assertEquals(384, OutputBuffer.frames(1, 48_000, 192, 100_000))       // floor of 2 bursts
// capsAtCapacity
assertEquals(4_096, OutputBuffer.frames(200, 48_000, 192, 4_096))
assertTrue(OutputBuffer.useSharedMode(OutputBuffer.MODE_NORMAL, false))
assertFalse(OutputBuffer.useSharedMode(OutputBuffer.MODE_LOW_LATENCY, false))

// StageRampTest
assertEquals(1f / 960f, StageRamp.step(48_000), 1e-9f)
assertEquals(0.5f, StageRamp.advance(0.4f, 1f, 0.1f), 1e-6f)
assertEquals(1f, StageRamp.advance(0.95f, 1f, 0.1f), 0f)               // no overshoot
// reversesMidRamp
assertEquals(0.3f, StageRamp.advance(0.4f, 0f, 0.1f), 1e-6f)

// DecoderPolicyTest
assertEquals(0, DecoderPolicy.extensionMode(DecoderPolicy.ANDROID))
assertEquals(2, DecoderPolicy.extensionMode(DecoderPolicy.FFMPEG))
assertEquals(1, DecoderPolicy.extensionMode(DecoderPolicy.AUTOMATIC))
assertEquals(1, DecoderPolicy.extensionMode(99))

// MixSizeTest
assertEquals(200, MixSize.coerce(7)); assertEquals(50, MixSize.coerce(50))

// NaturalOrderTest
assertEquals(listOf("1.a", "2.b", "10.c", "11.d"), listOf("11.d", "1.a", "10.c", "2.b").sortedWith(NaturalOrder.COMPARATOR))
assertTrue(NaturalOrder.compare("Track 2", "track 10") < 0)
// plainText
assertTrue(NaturalOrder.compare("abc", "abd") < 0)
// nullsLast
assertEquals(listOf("a", null), listOf(null, "a").sortedWith(NaturalOrder.COMPARATOR))
assertTrue(NaturalOrder.compare("007", "7") != 0 || NaturalOrder.compare("7", "007") == 0) // equal numbers: shorter text first, stable
```

- [ ] **Step 2:** Run `:core:test`. Expected: FAIL, unresolved references.
- [ ] **Step 3:** Implement the five objects with the signatures above. `NaturalOrder`: walk both strings; for digit runs compare by value (strip leading zeros, then length, then digits), otherwise compare lowercase chars; when everything ties, shorter run first; null sorts after any string.
- [ ] **Step 4:** Run `:core:test`. Expected: PASS.
- [ ] **Step 5:** Commit the core files and tests: `feat(core): buffer, ramp, decoder, mix size and natural-order helpers`.

### Task 2: Output buffer setting (Oboe, AAudio)

**Files:**
- Modify: `preferences/.../AudioPreferences.kt`, `engine/.../processors/OboeOutputProcessor.kt`, `engine/.../processors/AAudioOutputProcessor.kt`, `engine/src/main/jni/oboe/oboe-player.cpp`, `engine/src/main/jni/aaudio/aaudio-player.cpp`, `engine/.../audio/MadMaxAudioSink.kt`, `engine/.../services/MadMaxPlayerService.kt`, `music/.../extensions/fragments/SettingsAudioEnginePanel.kt`, `shared/src/main/res/values/strings_parity.xml`

**Interfaces:**
- Consumes: `OutputBuffer.*` (Task 1).
- Produces: `AudioPreferences.OUTPUT_BUFFER = "output_buffer_mode"`, `getOutputBufferMode(): Int` (default `OutputBuffer.MODE_NORMAL`), `setOutputBufferMode(mode: Int)`. Native create functions become `nativeOboeCreate(sampleRate: Int, channelCount: Int, shared: Boolean, targetMs: Int, forceOpenSl: Boolean)` and `nativeAaudioCreate(sampleRate: Int, channelCount: Int, shared: Boolean, targetMs: Int)`; constructors take the same extra parameters.

- [ ] **Step 1:** Add the preference and the two constructor parameters. `MadMaxAudioSink` computes `shared = OutputBuffer.useSharedMode(mode, bt)` and `targetMs = OutputBuffer.targetMs(mode, bt)` where it now computes `useSafeBuffers`. Pass `forceOpenSl = false` for now (Task 5 sets it).
- [ ] **Step 2:** In both native `openStream` paths: `shared` picks PerformanceMode None + Shared (else LowLatency + Exclusive, with today's fallback to Shared), and buffer frames use `ctx->targetMs` with the same burst rounding and capacity cap as `OutputBuffer.frames`. Replace the hard-coded `40 : 80`.
- [ ] **Step 3:** In `MadMaxPlayerService.onSharedPreferenceChanged`, handle `AudioPreferences.OUTPUT_BUFFER` like `OUTPUT_SINK` (`switchAudioMode()`).
- [ ] **Step 4:** Settings row `choicePopup(R.string.output_buffer, R.string.output_buffer_summary, intArrayOf(MODE_NORMAL, MODE_LOW_LATENCY), …)` after the Output Sink row. Strings: "Output buffer"; "Normal keeps about 0.2 s of sound ready, so a busy moment in the app can't make it crackle. Low latency reacts faster but can crackle on some phones."; "Normal (recommended)"; "Low latency".
- [ ] **Step 5:** Build: `:engine:testDebugUnitTest :music:assembleFossDebug`. Expected: BUILD SUCCESSFUL, native libraries for 4 ABIs.
- [ ] **Step 6:** Commit: `fix(audio): normal-size output buffer stops crackles when the app is busy`.

### Task 3: Smooth output-stage changes on the audio thread

**Files:**
- Modify: `engine/.../processors/NativeDspAudioProcessor.kt`, `engine/src/main/jni/dsp/dsp-engine.h`, `engine/src/main/jni/dsp/dsp-engine.cpp`
- Test: extend `core/.../dsp/StageRampTest.kt` only if Task 1 left a case out (the native code mirrors `StageRamp`).

**Interfaces:**
- Consumes: `StageRamp` (Task 1).
- Produces: `NativeDspAudioProcessor.setCrossfeed/setMonoOutput/setLimiter` keep their signatures but only store values; `processInPlace` pushes changed values to native at the start of the block (the dither pattern at lines ~439–443). New native context fields `float crossfeedMix, monoMix` (0..1, ramped) and `bool limiterReleasing`.

- [ ] **Step 1:** Kotlin: add `applied*` copies like `appliedDitherType`; send to native only when changed, from `processInPlace`.
- [ ] **Step 2:** Native: crossfeed and mono always run while their mix is above 0 or the target is on. Output = dry × (1 − mix) + processed × mix. Per sample, mix moves by `step = 1 / (sampleRate × 0.020)` toward the target (same rule as `StageRamp.advance`). Limiter off: set `limiterReleasing`; keep applying, moving `limiterGain` toward 1 by the same step; clear `limiterEnabled` once it reaches 1. Limiter on: unchanged (starts at gain 1).
- [ ] **Step 3:** Build: `:core:test :engine:testDebugUnitTest :music:assembleFossDebug`. Expected: BUILD SUCCESSFUL, all tests pass.
- [ ] **Step 4:** Commit: `fix(dsp): fade crossfeed, mono and limiter changes over 20 ms on the audio thread`.

### Task 4: Automatic decoder and one-time move

**Files:**
- Modify: `preferences/.../AudioPreferences.kt`, `engine/.../services/MadMaxPlayerService.kt` (`buildPlayer` ~line 500 and the rebuild ~line 803), the decoder row in `SettingsAudioEnginePanel.kt`, strings.

**Interfaces:**
- Consumes: `DecoderPolicy` (Task 1).
- Produces: `AudioPreferences.AUTOMATIC_DECODER = 2`; `getAudioDecoder()` default `AUTOMATIC_DECODER`; `fun migrateDecoderToAutomaticOnce()` using key `decoder_auto_migrated`.

- [ ] **Step 1:** Both extension-mode sites call `DecoderPolicy.extensionMode(AudioPreferences.getAudioDecoder())`. The FFmpeg retry path (`retryWithFfmpegFallback`) stays as it is.
- [ ] **Step 2:** Call `migrateDecoderToAutomaticOnce()` in the service's `onCreate` before `buildPlayer()`: if the key is unset, write `AUTOMATIC_DECODER` and set the key.
- [ ] **Step 3:** Decoder popup gets "Automatic" first with the summary "Android's decoder for everything it can play; FFmpeg only for the rest."
- [ ] **Step 4:** Build `:music:assembleFossDebug`; expected success. Commit: `feat(decoder): Automatic decoder, Android first with FFmpeg as needed`.

### Task 5: OpenSL ES output choice

**Files:**
- Modify: `AudioPreferences.kt` (`SINK_OPENSL = 3`), `MadMaxAudioSink.kt` (`targetSinkType()`: `SINK_OPENSL` → the Oboe route with `forceOpenSl = true`), `oboe-player.cpp` (`builder.setAudioApi(oboe::AudioApi::OpenSLES)` when forced), the Output Sink popup in `SettingsAudioEnginePanel.kt` (lines ~100–130), strings.

**Interfaces:**
- Consumes: `forceOpenSl` parameter (Task 2).

- [ ] **Step 1:** Add the constant, the route mapping and the native flag. `isOboeEnabled()` stays true only for `SINK_OBOE`; add `isOpenSlEnabled()`.
- [ ] **Step 2:** Popup item "OpenSL ES": "Android's older audio path, through Oboe. Try it if the other outputs crackle or are silent on your phone." Audio Info already shows Oboe's actual backend name.
- [ ] **Step 3:** Build `:music:assembleFossDebug`; expected success. Commit: `feat(output): OpenSL ES output choice`.

### Task 6: Mix size up to 200

**Files:**
- Modify: `preferences/.../HomePreferences.kt` (`MIX_SIZE = "mix_size"`, `getMixSize(): Int = MixSize.coerce(...)`, `setMixSize(size: Int)`), `music/.../viewmodels/panels/MixesViewModel.kt`, a settings row (Library panel, next to the other list rows), strings.
- Test: `repository/src/test/java/com/madmax/player/repository/engines/OfflineRecommendationEngineTest.kt` (create).

**Interfaces:**
- Consumes: `MixSize` (Task 1).

- [ ] **Step 1: Write the failing test.** Build 30 `AudioWithStat` items with `isAvailable = true`, `playCount = 1`, then check:
  - `recommendRandomPicks(lib, 200).size == 30` (smallLibraryUsesAll)
  - the ids are distinct
  - `recommendRandomPicks(lib, 10).size == 10`
  - `recommendOverallMix(lib, 200).map { it.audio.id }.toSet().size == 30`
- [ ] **Step 2:** Run `:repository:testDebugUnitTest`. Expected: PASS for the engine already (the limit is a parameter). If any recommender repeats songs, add `distinctBy { it.audio.id }` before `take(limit)`.
- [ ] **Step 3:** `MixesViewModel` passes `HomePreferences.getMixSize()` to all three recommenders, and re-generates when `MIX_SIZE` changes (bump `refreshTrigger`).
- [ ] **Step 4:** Settings row: Mix size, values 20/50/100/150/200, label "%d songs", summary "Songs per mix. Mixes use only songs in your library, without repeats; Recommended uses songs you have played."
- [ ] **Step 5:** Build, then commit: `feat(mixes): mix size setting, up to 200 songs`.

### Task 7: Natural-order folder sorting

**Files:**
- Modify: `repository/.../sort/FolderSort.kt`, `repository/.../sort/FolderHierarchySort.kt`, `repository/.../sort/PageSort.kt` (`sortedForFolderPage` only), `shared/src/main/res/values/strings_parity.xml`

**Interfaces:**
- Consumes: `NaturalOrder.COMPARATOR` (Task 1).

- [ ] **Step 1:** Name and path sorts use `sortedWith(compareBy(NaturalOrder.COMPARATOR) { … })` and its reversed form, for folders and songs. In `sortedHierarchySongs`, `BY_NUMBER_OF_SONGS` sorts the songs by title in the chosen direction.
- [ ] **Step 2:** `sortedForFolderPage` uses natural order for `BY_TITLE` and `BY_PATH`; other fields stay as they are.
- [ ] **Step 3:** `FolderHierarchySort.setCurrentSortStyle` shows "Number of songs (folders)" for `BY_NUMBER_OF_SONGS` (new string `number_of_songs_folders`).
- [ ] **Step 4:** Build `:core:test :repository:testDebugUnitTest :music:assembleFossDebug`; expected success. Commit: `fix(sort): natural number order in folder lists`.

### Task 8: Verify, document, review

- [ ] **Step 1:** Full build and tests:
  `:core:test :engine:testDebugUnitTest :repository:testDebugUnitTest :music:testFossDebugUnitTest :music:testPlayDebugUnitTest :music:assembleFossDebug :music:assemblePlayDebug`
  Expected: BUILD SUCCESSFUL, 0 failures, `libmadmax_ffmpeg.so` in both APKs.
- [ ] **Step 2:** Add section 21 to `docs/DEVICE_TESTING_CHECKLIST.md`:
  - toggle limiter, crossfeed, mono, dither, dither type and resampler while playing on AudioTrack, AAudio, Oboe and OpenSL ES, and listen for clicks
  - change sink or buffer while playing: only one stream plays
  - Automatic decoder plays MP3/FLAC natively and APE/DSF through FFmpeg
  - mixes at 200 on a large library and on a small one
  - folder with tracks 1–12 sorts in number order
- [ ] **Step 3:** Write `docs/MADMAX_FINAL_ERROR_REPORT.md`: each screenshot issue, its cause in the code, the fix and the commit, plus what is still open (the Poweramp-style redesign, the items listed as open in `docs/MATRIX_16TH_PASS.md`).
- [ ] **Step 4:** Run `/code-review` on the branch diff since Task 0, then fix confirmed findings.
- [ ] **Step 5:** Commit the docs: `docs: error report and phone checks for the glitch/decoder/mixes/sort pass`. Do not push.
