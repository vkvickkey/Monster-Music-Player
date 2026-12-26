# MadMax UI File Replacement & Upgrade Map

Note: MadMax uses **in-place upgrades** via `ThemeManager` and `ProximaPreferences` rather than deleting working Fragments. No working file is removed before its replacement is verified.

| Existing File | Purpose | Action / Upgrade | Safe to Remove? |
|---|---|---|---|
| `core/.../ui/GradientAccentCatalog.kt` | 68 original gradient accent presets | **Added (Phase 2)** | N/A |
| `core/.../ui/ProximaOptions.kt` | Proxima skin option tokens | **Extended (Phase 2):** added `LAYOUT_ZENITH` / `LAYOUT_LYNX` | No |
| `theme/.../themes/dark/ProximaBackgroundThemes.kt` | 4 new dark background themes | **Added (Phase 2):** `Obsidian`, `VelvetNight`, `DeepOcean`, `ForestDusk` | N/A |
| `theme/.../constants/ThemeConstants.kt` | Theme IDs | **Extended (Phase 2):** constants `15..18` | No |
| `theme/.../managers/ThemeManager.kt` | Central theme & accent registry | **Extended (Phase 2):** 68 gradient accents + 16 background themes | No |
| `theme/.../managers/ThemeUtils.kt` | Theme resolution & night mode | **Extended (Phase 2):** resolves themes `15..18` | No |
| `preferences/.../ProximaPreferences.kt` | Persisted skin settings | **Extended (Phase 2):** added `PLAYER_LAYOUT` | No |
| `music/.../adapters/preference/AdapterAccentColors.kt` | Accent picker cards | **Upgraded (Phase 2):** full-width diagonal gradient swatches | No |
| `music/.../adapters/preference/AdapterTheme.kt` | Theme picker list | **Upgraded (Phase 2):** lists all 16 themes + Auto modes | No |
| `music/.../ui/player/ProximaPlayer.kt` | Proxima Now Playing fragment | **Upgraded (Phase 2):** live `Zenith` / `Lynx` layout switching | No |
| `music/.../extensions/fragments/SettingsAppearancePanel.kt` | Appearance settings rows | **Extended (Phase 2):** Player layout (`Zenith` / `Lynx`) row | No |
| `music/.../dialogs/app/audioinfo/AudioInfoStages.kt` | Audio Info stage builder | **Upgraded (Phase 8):** `Volume Control`, `Upsampling`/`Downsampling`, `OpenSL ES Output` | No |
| `music/.../ui/home/*.kt` | Home screens | Scheduled Phase 3 (unify styling) | No |
| `music/.../ui/panels/*.kt` | Library & EQ screens | Scheduled Phases 4, 6, 7 | No |
| `music/.../widget/BlurWidgetProvider.kt` | Home screen widget | Scheduled Phase 11 (add widget styles) | No |
| `engine/.../services/MadMaxPlayerService.kt` | Playback service | **Preserved** (warning cleanup + `OpenSL ES Output` label only) | No |
| `engine/.../audio/MadMaxAudioSink.kt` | Audio output sink | **Preserved** (`AudioSinkConfig` migration + `OpenSL ES Output` lock only) | No |
| `engine/.../jni/dsp-engine.cpp` | C++ DSP engine | **Preserved untouched** | No |
