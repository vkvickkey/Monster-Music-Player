# MadMax Full Application Redesign Plan

Incremental, non-destructive plan using MadMax's existing XML + Fragments + ViewBinding + `ThemeManager` architecture. Audio engine (`MadMaxPlayerService.kt`, `MadMaxAudioSink.kt`, `SharedAudioMixer.kt`, `dsp-engine.cpp`, FFmpeg, SoX, `OpenSL ES Output`) remains untouched during UI phases.

| Phase | Scope | Status |
|---|---|---|
| 1 | Complete source code and UI audit + documentation | **DONE** |
| 2 | Centralized design tokens: 68 gradient accents, 16 background themes, gradient picker, `Zenith`/`Lynx` layout switch | **DONE (640/640 tests passing)** |
| 3 | Application shell, bottom/floating navigation, Home (`SimpleHome`, `Dashboard`, `ArtFlowHome`, `TiledHome`) | Pending |
| 4 | Complete Music Library (`Songs`, `Albums`, `Artists`, `Folders`, `FoldersHierarchy`, `Genres`, `Playlists`, detail pages) | Pending |
| 5 | Mini Player & Now Playing parity across `ProximaPlayer`, `SimplePlayer`, `PlayerCard`, `PlayerFullArt`, `PlayerFaded` | Partial (`ProximaPlayer` done) |
| 6 | Queue & Lyrics (`PlayingQueue`, `Lyrics`, `LyricsSearch`, `LrcEditor`) | Pending |
| 7 | Equalizer & DSP UI (`Equalizer`, `EqualizerPresets`, `EffectsTabRows`, linear EQ/spectrum polish) | Pending |
| 8 | Audio Info & Audio Engine Settings (`AudioPipelineDialog`, `AudioInfoStages`, `SettingsAudioEnginePanel`) | **DONE** (`Upsampling`, `Volume Control`, `OpenSL ES Output`) |
| 9 | Complete Settings redesign (`Appearance`, `Behavior`, `Configuration`, `Library`, `UserInterface`, `Accessibility`, `About`) | Pending |
| 10 | Customization Studio (live preview, apply/cancel/reset, save/import/export presets) | Pending |
| 11 | Notification, Lock Screen & additional Home Screen Widgets (Compact, Standard, Large, Minimal) | Pending |
| 12 | Remaining dialogs, menus, tag editor, sleep timer, onboarding & permission screens | Pending |
| 13 | UI performance optimization (layout overdraw, artwork cache, smooth theme transitions) | Pending |
| 14 | Full regression testing & on-device APK verification | Pending (no ADB device connected) |
