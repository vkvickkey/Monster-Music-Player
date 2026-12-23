# MadMax Music Player

A local music player for Android with a custom audio engine, a native DSP and a hi-res output path.

![](https://img.shields.io/badge/Minimum%20SDK-29%20(Android%2010)-839192?logo=android&logoColor=white)
![](https://img.shields.io/badge/Target%20SDK-36%20(Android%2016)-566573?logo=android&logoColor=white)
![](https://img.shields.io/badge/License-AGPL%20v3-red)

## Download

Builds are published on the [GitHub releases page](https://github.com/vkvickkey/Monster-Music-Player/releases).

## Features

### Custom Audio Engine

- **Dual Decoder** utilizing both hardware and software decoding through FFmpeg.
- **Custom DSP:** The entire audio processing chain (EQ, Bass, Reverb) is written in C++ via JNI. It
  utilizes ARM NEON SIMD auto-vectorization to process audio arrays with absolute minimum CPU
  overhead.
    - Supports bass, treble and more.
    - Native downmixing support to pass multichannel audio to stereo output.
- **Advanced Effects:** Integrated spatial effects including stereo widening and tape saturation for
  an analog feel.
- **10-band and Parametric Equalizer:** Up to +/-15 dB per band with dedicated PreAmp support, plus
  AutoEq / Equalizer APO preset import.
- **Gapless Playback:** Seamless transition between tracks without any gaps or interruptions.
- **High-Resolution Audio Support:** Support for high-resolution audio formats such as FLAC, ALAC,
  and DSD.
- **Output control:** Follow-track sample rate, base-rate scaling, and bit-perfect USB output on
  Android 14+ (in development).
- **Multi-Channel Audio Support:** 5.1 and 7.1 surround formats.
- **Milkdrop Visualizer:** Twin buffer enabled Milkdrop visualizer support powered by a native DSP,
  rendering on GL surface at native fps in real-time.
- **Track analysis:** EBU R128 loudness, loudness range, true peak, DR, spectrum and source checks.

### User Interface

- **Fully custom-built and highly optimized** interface.
- **Dynamic Theming:** The app's theme adapts to the album art of the currently playing track.
- **Custom Animations** throughout the app.
- **Themes:** Light, dark, AMOLED black, Material You and others.
- **Core:** Predictive back, edge to edge and adapted to all modern Android UI features.
- **Embedded Lyrics:** On-the-fly LRC extraction and online downloading from LrcLib.
- **Dual Fast Scroll:** Slide to scroll and jump to letter.
- **Realtime Audio Visualizer:** A lock-free, zero-allocation visualizer rendering on the Canvas at
  native fps, powered by a native PFFFT implementation.

### Library Management

- **Realtime Library Updates:** The library updates as tracks are added or removed on the device.
- **Auto Scanning:** New music files are picked up without manual refreshes.
- **Server Mode:** Host MadMax as a local server to share a central music library with other devices
  over Wi-Fi.

### Smart Core

- **True Randomized Shuffle:** Choose between Miller and Fisher-Yates shuffle algorithms.

This feature list is not exhaustive and only main features are listed.

## Audio engine roadmap

See [docs/AUDIO-ENGINE-UPGRADE-PLAN.md](docs/AUDIO-ENGINE-UPGRADE-PLAN.md) for the plan and the
current status of each item.

## License and credits

**MadMax Music Player** is a modified version of **Felicity** by Hamza Rizwan
([Hamza417](https://github.com/Hamza417)), used under the GNU AGPL v3.

- Original work Copyright © 2026 Hamza Rizwan.
- Modifications Copyright © 2026 the MadMax Music Player contributors.

MadMax Music Player is released as open source software under
the [GNU AGPL v3](https://www.gnu.org/licenses/agpl-3.0.en.html) license, see the [LICENSE](./LICENSE)
file for the full text and [NOTICE](./NOTICE) for attribution. Anyone who distributes this app must
also make its source code available under the same license.
