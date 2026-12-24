# MadMax codec support matrix

Date: 2026-12-24. Item 2 of `MADMAX_BASELINE_AUDIT.md`.

This table lists every format MadMax can open, **which code reads it and which code decodes it**,
taken from the code (not from a feature list). Status words as in the audit:
**Built** = code exists and builds, **not tested on a phone**. Nothing here is "Verified" until
the phone test in the last column is ticked.

## How a file gets played

1. **Reader (extractor)**, chosen by `engine/…/factories/AppExtractorsFactory.kt`:
   - Media3's `DefaultExtractorsFactory` (MP3, MP4/M4A, FLAC, Ogg, WAV, ADTS AAC, AC-3/E-AC-3, AMR, Matroska/WebM, MPEG-TS)
   - MadMax's `AiffExtractor` (AIFF/AIFC)
   - MadMax's `FfmpegExtractor` (FFmpeg n7.1.1 built by `scripts/build-ffmpeg-android.sh`) for the
     formats Media3 cannot open. A file with one of these extensions goes **straight** to it:
     `ape wma tak wv mpc mp+ mpp tta dsf dff` (`core/…/ffmpeg/FfmpegFormats.kt`). Without an
     extension it is tried **last**, by file header.
   - `DsdDopExtractor`, put first only when Settings > DSD output is DoP and DoP can be used.
2. **Decoder**:
   - Formats from `FfmpegExtractor` are **already decoded** by FFmpeg while reading (Media3 sees PCM).
   - Everything else goes to Android's MediaCodec, or to the Media3 FFmpeg extension
     (`org.jellyfin.media3:media3-ffmpeg-decoder:1.9.0+1`), following Settings > Decoder
     (`core/…/playback/DecoderPolicy.kt`): Android = MediaCodec only; FFmpeg = extension first;
     Automatic = MediaCodec, extension when Android has no decoder. If MediaCodec fails and
     "fall back to FFmpeg" is on, the track is retried on the extension.
3. Audio Info shows the reader's format, the decoder really used and why (Decoder stage).

## Formats

| Format (extensions) | Reader | Decoder | Lossless | Tags read (TagLib) | Seeking | Gapless | Status | Phone test |
|---|---|---|---|---|---|---|---|---|
| MP3 (`.mp3`) | Media3 | MediaCodec (MP3 is required on every Android) or FFmpeg ext. | Lossy | ID3v1/v2 | Yes (VBR uses Xing/VBRI table; CBR by bitrate) | LAME/iTunes gapless info | Built | [ ] |
| AAC (`.m4a`, `.mp4`, `.aac`) | Media3 (MP4, ADTS) | MediaCodec or FFmpeg ext. | Lossy | MP4 atoms | Yes | iTunes `iTunSMPB` | Built | [ ] |
| ALAC (`.m4a`) | Media3 MP4 | FFmpeg ext. (Android has no ALAC decoder), so needs Automatic or FFmpeg | Lossless | MP4 atoms | Yes | MP4 edit lists | Built | [ ] |
| FLAC (`.flac`, FLAC-in-Ogg) | Media3 | MediaCodec or FFmpeg ext. | Lossless | Vorbis comments | Yes (seek table or binary search) | Yes (sample-exact) | Built | [ ] |
| Ogg Vorbis (`.ogg`, `.oga`) | Media3 | MediaCodec or FFmpeg ext. | Lossy | Vorbis comments | Yes | Yes | Built | [ ] |
| Opus (`.opus`, Ogg/WebM) | Media3 | MediaCodec or FFmpeg ext. | Lossy | Vorbis comments | Yes | Pre-skip honoured | Built | [ ] |
| WAV (`.wav`: 8/16/24/32-bit int, 32-bit float) | Media3 | None (PCM) | Lossless | RIFF INFO / ID3 chunk | Yes | Yes | Built | [ ] |
| AIFF / AIFC (`.aif`, `.aiff`, `.aifc`) | MadMax `AiffExtractor` | None (PCM) | Lossless | ID3 chunk | Yes | Yes | Built | [ ] |
| AC-3 / E-AC-3 / TrueHD / DTS (in MKV/MP4/TS) | Media3 | FFmpeg ext. (some phones have MediaCodec) | Lossy (TrueHD lossless) | Container tags | Yes | — | Built | [ ] |
| AMR (`.amr`) | Media3 | MediaCodec | Lossy | — | Yes | — | Built | [ ] |
| Monkey's Audio (`.ape`) | FFmpeg reader | FFmpeg (while reading) | Lossless | APEv2 | Yes (FFmpeg `av_seek_frame`) | Not checked | Built | [ ] |
| WMA / WMA Pro / WMA Lossless (`.wma`) | FFmpeg reader | FFmpeg (while reading) | Lossy, or lossless for WMA Lossless | ASF | Yes | Not checked | Built | [ ] |
| WavPack (`.wv`) | FFmpeg reader | FFmpeg (while reading) | Lossless, or hybrid (lossy) | APEv2 | Yes | Not checked | Built | [ ] |
| Musepack (`.mpc`, `.mp+`, `.mpp`) | FFmpeg reader | FFmpeg (while reading) | Lossy | APEv2 | Yes | Not checked | Built | [ ] |
| TAK (`.tak`) | FFmpeg reader | FFmpeg (while reading) | Lossless | APEv2 | Yes | Not checked | Built | [ ] |
| TTA (`.tta`) | FFmpeg reader | FFmpeg (while reading) | Lossless | ID3 / APEv2 | Yes | Not checked | Built | [ ] |
| DSD (`.dsf`, `.dff`) as PCM | FFmpeg reader | FFmpeg, then MadMax decimator to the DSD-to-PCM rate | Lossless (1-bit) | ID3 (DSF) | Yes | Not checked | Built | [ ] |
| DSD as DoP (`.dsf`, `.dff`) | `DsdDopExtractor` | None (DoP frames to a DoP-capable DAC) | Bit-exact | ID3 (DSF) | Yes | — | Built, needs a DoP DAC | [ ] |
| CUE sheets (`.cue` + one image file) | CUE indexer, then the image's reader | Image's decoder | As the image | CUE text | Within the image | Track joins inside one image | Built | [ ] |

### Playlists (not audio, listed because the plan asks)

| Format | Import | Export | Status |
|---|---|---|---|
| M3U / M3U8 | Yes (`core/…/m3u/PlaylistFileParser.kt`) | M3U | Built |
| PLS | Yes | No | Built |
| WPL | Yes | No | Built |

## Not supported

| Format | Why |
|---|---|
| MIDI, tracker modules (MOD/XM/IT/S3M) | No decoder in the build (status doc Step 7: libopenmpt) |
| Real Audio, Shorten (`.shn`), OptimFROG | Not enabled in the FFmpeg build |
| DRM-protected files (old iTunes `.m4p`, protected WMA) | Can't be decoded by any app without the licence |
| MQA unfolding | Proprietary; MQA files play as normal FLAC |

## What is not proven yet

- **Seeking and gapless for the FFmpeg-reader formats** are only as good as FFmpeg's own seek
  (`engine/src/main/jni/ffmpeg_demux/ffmpeg_demux.cpp`, `av_seek_frame`). Nobody has listened
  for gaps between APE/WavPack tracks yet.
- **ALAC** depends on the Media3 FFmpeg extension having ALAC compiled in. The extension checks this
  when it runs (`FfmpegLibrary.supportsFormat`). It has not been checked on a phone.
- **Malformed and truncated files**: no corrupt-file tests exist yet (plan §11).
- **Multichannel** (5.1 FLAC/WAV): the mixer downmixes; not tested.

## Test files

`scripts/make_test_audio.py` writes WAV files with exact, known values, using only Python's
standard library, and checks each file after writing:

```
python scripts/make_test_audio.py D:\22\tools\downloads\madmax-test-audio
```

It makes 11 files:
- 16-bit 44.1 kHz in stereo and mono
- 24-bit at 48, 96 and 192 kHz
- 32-bit float at 96 kHz
- a 20 Hz – 20 kHz sweep (for resampler checks)
- left-only, silence, a full-scale square wave, and a 0.5 s file

It also writes `EXPECTED.md`, which says what Audio Info should show for each file. Copy the
folder to the phone's Music folder and compare.

Other formats need an encoder (for example the official `flac` tool, or `ffmpeg` for ALAC, Opus and APE).
They are not made yet, because getting an encoder means a download.
