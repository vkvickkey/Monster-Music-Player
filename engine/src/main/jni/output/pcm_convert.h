#pragma once
/**
 * Float → integer PCM for the AAudio and Oboe outputs (MadMax's own code).
 *
 * Same rules as core/output/OutputPcmFormat.kt, which unit-tests them: full scale is 2^15,
 * 2^23 or 2^31, values are rounded and clamped, NaN becomes silence. A 16- or 24-bit stream is
 * dithered with the user's dither type (output/dither.h) when a Ditherer is given, whatever
 * format was asked for: the dither follows the stream that really opened. 32-bit is never
 * dithered: a 32-bit integer holds every float sample exactly.
 */
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include "dither.h"

namespace madmax_pcm {

    inline double clean(float x) { return std::isfinite(x) ? static_cast<double>(x) : 0.0; }

    /**
     * Clamps first, then rounds, so a runaway sample can't overflow the rounding call
     * (`long` is 32-bit on armeabi-v7a and x86).
     */
    inline int64_t clampRound(double v, double lo, double hi) {
        return static_cast<int64_t>(std::llround(v < lo ? lo : (v > hi ? hi : v)));
    }

    inline int16_t toI16(double v) {
        return static_cast<int16_t>(clampRound(v, -32768.0, 32767.0));
    }

    inline void floatToI16(const float *src, int16_t *dst, int32_t n) {
        for (int32_t i = 0; i < n; ++i) dst[i] = toI16(clean(src[i]) * 32768.0);
    }

    /** Dithered 16-bit; [d] must be configured for 16 bits. */
    inline void floatToI16Dither(const float *src, int16_t *dst, int32_t n, int32_t channels,
                                 madmax_dither::Ditherer &d) {
        const int32_t ch = channels > 0 ? channels : 1;
        for (int32_t i = 0; i < n; ++i) dst[i] = static_cast<int16_t>(d.code(src[i], i % ch));
    }

    /** Dithered 24-bit packed; [d] must be configured for 24 bits. */
    inline void floatToI24PackedDither(const float *src, uint8_t *dst, int32_t n, int32_t channels,
                                       madmax_dither::Ditherer &d) {
        const int32_t ch = channels > 0 ? channels : 1;
        for (int32_t i = 0; i < n; ++i) {
            const auto v = static_cast<uint32_t>(d.code(src[i], i % ch));
            dst[3 * i] = static_cast<uint8_t>(v);
            dst[3 * i + 1] = static_cast<uint8_t>(v >> 8);
            dst[3 * i + 2] = static_cast<uint8_t>(v >> 16);
        }
    }

    /** Little-endian, 3 bytes per sample. */
    inline void floatToI24Packed(const float *src, uint8_t *dst, int32_t n) {
        for (int32_t i = 0; i < n; ++i) {
            const auto v = static_cast<uint32_t>(static_cast<int32_t>(
                    clampRound(clean(src[i]) * 8388608.0, -8388608.0, 8388607.0)));
            dst[3 * i] = static_cast<uint8_t>(v);
            dst[3 * i + 1] = static_cast<uint8_t>(v >> 8);
            dst[3 * i + 2] = static_cast<uint8_t>(v >> 16);
        }
    }

    inline void floatToI32(const float *src, int32_t *dst, int32_t n) {
        for (int32_t i = 0; i < n; ++i) {
            dst[i] = static_cast<int32_t>(
                    clampRound(clean(src[i]) * 2147483648.0, -2147483648.0, 2147483647.0));
        }
    }

    /** Bytes per sample for 16/24/32 (24 is packed), 0 for anything else. */
    inline int32_t bytesPerSample(int32_t bits) {
        return bits == 16 ? 2 : bits == 24 ? 3 : bits == 32 ? 4 : 0;
    }

    /** Grows [buf] to at least [bytes]; false when out of memory. */
    inline bool ensure(void *&buf, size_t &capacity, size_t bytes) {
        if (bytes <= capacity) return true;
        void *grown = std::realloc(buf, bytes);
        if (!grown) return false;
        buf = grown;
        capacity = bytes;
        return true;
    }

    /**
     * Converts [n] interleaved samples of [channels] channels into [dst] for an integer stream of
     * [bits]. With [dither] (not null) a 16- or 24-bit stream is dithered at that depth with
     * [ditherType] at [sampleRate]. Returns false for an unknown format.
     */
    inline bool convert(const float *src, void *dst, int32_t n, int32_t bits, int32_t channels,
                        madmax_dither::Ditherer *dither, int32_t ditherType, int32_t sampleRate) {
        switch (bits) {
            case 16:
                if (dither) {
                    dither->configure(ditherType, 16, sampleRate);
                    floatToI16Dither(src, static_cast<int16_t *>(dst), n, channels, *dither);
                } else {
                    floatToI16(src, static_cast<int16_t *>(dst), n);
                }
                return true;
            case 24:
                if (dither) {
                    dither->configure(ditherType, 24, sampleRate);
                    floatToI24PackedDither(src, static_cast<uint8_t *>(dst), n, channels, *dither);
                } else {
                    floatToI24Packed(src, static_cast<uint8_t *>(dst), n);
                }
                return true;
            case 32:
                floatToI32(src, static_cast<int32_t *>(dst), n);
                return true;
            default:
                return false;
        }
    }
}  // namespace madmax_pcm
