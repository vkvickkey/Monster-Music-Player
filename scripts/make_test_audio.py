#!/usr/bin/env python3
"""
Makes MadMax's test audio files: WAV files whose rate, bit depth, channels and length are known
exactly, so Audio Info, the resamplers and the DSP can be checked against them on a phone.

Uses only the Python standard library (no downloads). Every file is read back and checked after
it is written. A manifest (EXPECTED.md) lists what Audio Info should show for each file.

    python scripts/make_test_audio.py [output folder]

Default output folder: ./build/test-audio (not committed; copy the folder to the phone's Music).

FLAC, ALAC, Opus and other formats are not made here: they need an encoder (e.g. the official
`flac` tool). See docs/CODEC_SUPPORT_MATRIX.md.
"""

import math
import os
import struct
import sys
import wave

SECONDS = 10.0


def tone(freq, rate, i):
    return math.sin(2.0 * math.pi * freq * i / rate)


def sweep(rate, i, n, f0=20.0, f1=20000.0):
    """Logarithmic sine sweep from f0 to f1 over n samples (for resampler alias checks)."""
    t = i / rate
    total = n / rate
    k = math.log(f1 / f0)
    return math.sin(2.0 * math.pi * f0 * total / k * (math.exp(t / total * k) - 1.0))


def to_int(x, bits):
    full = (1 << (bits - 1)) - 1
    return max(-full - 1, min(full, int(round(x * full))))


def write_pcm(path, rate, bits, channels, frames):
    """frames: list of tuples of floats in -1..1 (one value per channel)."""
    width = bits // 8
    out = bytearray()
    for fr in frames:
        for x in fr:
            out += to_int(x, bits).to_bytes(width, "little", signed=True)
    with wave.open(path, "wb") as w:
        w.setnchannels(channels)
        w.setsampwidth(width)
        w.setframerate(rate)
        w.writeframes(bytes(out))


def write_float(path, rate, channels, frames):
    """32-bit IEEE float WAV (format tag 3); the stdlib wave module only writes integer PCM."""
    data = b"".join(struct.pack("<" + "f" * channels, *fr) for fr in frames)
    fmt = struct.pack("<HHIIHH", 3, channels, rate, rate * channels * 4, channels * 4, 32)
    fact = struct.pack("<I", len(frames))
    body = (b"WAVE" + b"fmt " + struct.pack("<I", len(fmt)) + fmt
            + b"fact" + struct.pack("<I", 4) + fact
            + b"data" + struct.pack("<I", len(data)) + data)
    with open(path, "wb") as f:
        f.write(b"RIFF" + struct.pack("<I", len(body)) + body)


def check_pcm(path, rate, bits, channels, n):
    with wave.open(path, "rb") as w:
        got = (w.getframerate(), w.getsampwidth() * 8, w.getnchannels(), w.getnframes())
    assert got == (rate, bits, channels, n), f"{path}: wrote {(rate, bits, channels, n)}, read {got}"


def check_float(path, rate, channels, n):
    with open(path, "rb") as f:
        b = f.read()
    assert b[:4] == b"RIFF" and b[8:12] == b"WAVE", path
    tag, ch, sr, _, _, bits = struct.unpack("<HHIIHH", b[20:36])
    size = struct.unpack("<I", b[b.index(b"data") + 4:b.index(b"data") + 8])[0]
    got = (tag, sr, bits, ch, size // (4 * ch))
    assert got == (3, rate, 32, channels, n), f"{path}: read {got}"


# name, rate, bits ("f32" = float), channels, seconds, signal(rate, i, n) -> tuple per frame, what to look for
FILES = [
    ("tone_16bit_44k1_stereo.wav", 44100, 16, 2, SECONDS,
     lambda r, i, n: (0.5 * tone(440, r, i), 0.5 * tone(1000, r, i)),
     "CD quality. Left 440 Hz, right 1 kHz (checks balance, mono, channel order)."),
    ("tone_16bit_44k1_mono.wav", 44100, 16, 1, SECONDS,
     lambda r, i, n: (0.5 * tone(440, r, i),), "Mono: Audio Info says Mono."),
    ("tone_24bit_48k_stereo.wav", 48000, 24, 2, SECONDS,
     lambda r, i, n: (0.5 * tone(440, r, i), 0.5 * tone(1000, r, i)), "Usual phone output rate: no resampling expected."),
    ("tone_24bit_96k_stereo.wav", 96000, 24, 2, SECONDS,
     lambda r, i, n: (0.5 * tone(440, r, i), 0.5 * tone(1000, r, i)), "Hi-res 96 kHz."),
    ("tone_24bit_192k_stereo.wav", 192000, 24, 2, SECONDS,
     lambda r, i, n: (0.5 * tone(440, r, i), 0.5 * tone(1000, r, i)), "Hi-res 192 kHz."),
    ("tone_float32_96k_stereo.wav", 96000, "f32", 2, SECONDS,
     lambda r, i, n: (0.5 * tone(440, r, i), 0.5 * tone(1000, r, i)), "32-bit float WAV."),
    ("sweep_24bit_44k1_stereo.wav", 44100, 24, 2, SECONDS,
     lambda r, i, n: (0.5 * sweep(r, i, n),) * 2,
     "20 Hz to 20 kHz sweep. Resampled to 48 kHz, no whistles or extra tones should be heard."),
    ("left_only_16bit_44k1.wav", 44100, 16, 2, 5.0,
     lambda r, i, n: (0.5 * tone(1000, r, i), 0.0), "Sound only in the LEFT ear."),
    ("silence_16bit_44k1_stereo.wav", 44100, 16, 2, 5.0,
     lambda r, i, n: (0.0, 0.0), "Digital silence: no hiss added by MadMax with DSP off."),
    ("full_scale_square_16bit_44k1.wav", 44100, 16, 2, 3.0,
     lambda r, i, n: ((1.0 if tone(100, r, i) >= 0 else -1.0),) * 2,
     "Full-scale square (LOUD, turn volume down): with EQ boost on, the limiter must stop clipping."),
    ("short_0.5s_16bit_44k1.wav", 44100, 16, 2, 0.5,
     lambda r, i, n: (0.5 * tone(440, r, i),) * 2, "Very short file: plays, gapless to the next track."),
]


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join("build", "test-audio")
    os.makedirs(out, exist_ok=True)
    rows = []
    for name, rate, bits, ch, secs, sig, note in FILES:
        n = int(rate * secs)
        frames = [sig(rate, i, n) for i in range(n)]
        path = os.path.join(out, name)
        if bits == "f32":
            write_float(path, rate, ch, frames)
            check_float(path, rate, ch, n)
            depth = "32 bit float"
        else:
            write_pcm(path, rate, bits, ch, frames)
            check_pcm(path, rate, bits, ch, n)
            depth = f"{bits} bit"
        size = os.path.getsize(path)
        chan = "Mono" if ch == 1 else f"{ch} Channels"
        rows.append(f"| `{name}` | WAV | {depth} | {rate / 1000:g} kHz | {chan} | {secs:g} s | {size:,} bytes | Lossless | {note} |")
        print(f"ok {name}")
    with open(os.path.join(out, "EXPECTED.md"), "w", encoding="utf-8") as f:
        f.write("# MadMax test audio: what Audio Info should show\n\n")
        f.write("Made by `scripts/make_test_audio.py`. Each file was read back and checked after writing.\n\n")
        f.write("| File | Format | Bits | Rate | Channels | Length | Size | Compression | What to check |\n")
        f.write("|---|---|---|---|---|---|---|---|---|\n")
        f.write("\n".join(rows) + "\n")
    print(f"Wrote {len(rows)} files and EXPECTED.md to {os.path.abspath(out)}")


if __name__ == "__main__":
    main()
