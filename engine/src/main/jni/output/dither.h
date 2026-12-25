#pragma once
/**
 * MadMax's one dither engine, used wherever MadMax itself turns float samples into integers:
 * the DSP's own quantizer (dsp-engine.cpp), the AAudio / Oboe / OpenSL ES converters
 * (pcm_convert.h) and the USB driver (usb_iso_stream.cpp). Same numbers and maths as the Kotlin
 * reference `com.madmax.player.core.dsp.Dither.Quantizer`, which is unit-tested.
 *
 * Rectangular and triangular dither turn the harsh distortion of rounding into a smooth, very low
 * noise floor. The noise-shaped types also feed the rounding error back through a filter so the
 * noise moves to frequencies where hearing is least sensitive. The sample path is double, so the
 * ±1 LSB dither isn't itself rounded away at 24 bits (float only has 24 bits of precision).
 *
 * Not thread-safe: one Ditherer per stream, used only by that stream's audio thread.
 */
#include <cmath>
#include <cstdint>
#include <cstring>

namespace madmax_dither {

/* Dither types; the numbers match Kotlin `com.madmax.player.core.dsp.Dither`. */
constexpr int kDitherRectangular = 0;
constexpr int kDitherTriangular = 1;
constexpr int kDitherTriangularHighPass = 2;
constexpr int kDitherShapedLipshitz = 3;
constexpr int kDitherShapedFWeighted = 4;
constexpr int kDitherShapedEWeighted = 5;
constexpr int kDitherShapedShibata = 6;
constexpr int kDitherShapedShibataLow = 7;
constexpr int kDitherShapedShibataHigh = 8;
constexpr int kDitherMaxType = kDitherShapedShibataHigh;
constexpr int kDitherMaxChannels = 8;
constexpr int kDitherHistory = 20;
/** Noise shaping is only used up to this rate; the filters are designed for 44.1/48 kHz. */
constexpr int kDitherShapingMaxRate = 50000;

/** Lipshitz, Vanderkooy & Wannamaker, "Minimally audible noise shaping", JAES 1991. */
static const float kDitherLipshitz[5] = {2.033f, -2.165f, 1.959f, -1.590f, 0.6149f};
/** Wannamaker, "Psychoacoustically optimal noise shaping", JAES 1992 (9-tap F-weighted). */
static const float kDitherFWeighted[9] = {2.412f, -3.370f, 3.937f, -4.174f, 3.353f, -2.205f, 1.281f, -0.569f, 0.0847f};

/*
 * Improved E-weighted, Shibata, low Shibata and high Shibata noise-shaping filters with the
 * rate each is designed for, from SoX's dither effect (src/dither.c, Copyright (c) 2008-9
 * robs@users.sourceforge.net, GNU LGPL 2.1 or later). Used when the output rate is within
 * 5% of the design rate, as SoX does; otherwise the type falls back to triangular.
 */
static const float kSox_iew44[9] = {
        2.847f, -4.685f, 6.214f, -7.184f,
        6.639f, -5.032f, 3.263f, -1.632f,
        .4191f,
};
static const float kSox_shi48[16] = {
        2.8720729351043701172f, -5.0413231849670410156f, 6.2442994117736816406f, -5.8483986854553222656f,
        3.7067542076110839844f, -1.0495119094848632812f, -1.1830236911773681641f, 2.1126792430877685547f,
        -1.9094531536102294922f, 0.99913084506988525391f, -0.17090806365013122559f, -0.32615602016448974609f,
        0.39127644896507263184f, -0.26876461505889892578f, 0.097676105797290802002f, -0.023473845794796943665f,
};
static const float kSox_shi44[20] = {
        2.6773197650909423828f, -4.8308925628662109375f, 6.570110321044921875f, -7.4572014808654785156f,
        6.7263274192810058594f, -4.8481650352478027344f, 2.0412089824676513672f, 0.7006359100341796875f,
        -2.9537565708160400391f, 4.0800385475158691406f, -4.1845216751098632812f, 3.3311812877655029297f,
        -2.1179926395416259766f, 0.879302978515625f, -0.031759146600961685181f, -0.42382788658142089844f,
        0.47882103919982910156f, -0.35490813851356506348f, 0.17496839165687561035f, -0.060908168554306030273f,
};
static const float kSox_shl48[16] = {
        2.3925774097442626953f, -3.4350297451019287109f, 3.1853709220886230469f, -1.8117271661758422852f,
        -0.20124770700931549072f, 1.4759907722473144531f, -1.7210904359817504883f, 0.97746700048446655273f,
        -0.13790138065814971924f, -0.38185903429985046387f, 0.27421241998672485352f, 0.066584214568138122559f,
        -0.35223302245140075684f, 0.37672343850135803223f, -0.23964276909828186035f, 0.068674825131893157959f,
};
static const float kSox_shl44[15] = {
        2.0833916664123535156f, -3.0418450832366943359f, 3.2047898769378662109f, -2.7571926116943359375f,
        1.4978630542755126953f, -0.3427594602108001709f, -0.71733748912811279297f, 1.0737057924270629883f,
        -1.0225815773010253906f, 0.56649994850158691406f, -0.20968692004680633545f, -0.065378531813621520996f,
        0.10322438180446624756f, -0.067442022264003753662f, -0.00495197344571352005f,
};
static const float kSox_shh44[20] = {
        3.0259189605712890625f, -6.0268716812133789062f, 9.195003509521484375f, -11.824929237365722656f,
        12.767142295837402344f, -11.917946815490722656f, 9.1739168167114257812f, -5.3712320327758789062f,
        1.1393624544143676758f, 2.4484779834747314453f, -4.9719839096069335938f, 6.0392003059387207031f,
        -5.9359521865844726562f, 4.903278350830078125f, -3.5527443885803222656f, 2.1909697055816650391f,
        -1.1672389507293701172f, 0.4903914332389831543f, -0.16519790887832641602f, 0.023217858746647834778f,
};

struct DitherRatedFilter {
    int type;
    int rate;
    int taps;
    const float *coeffs;
};

/** In SoX's order; the first one within 5% of the output rate is used. Mirrors Kotlin Dither. */
static const DitherRatedFilter kSoxDitherFilters[] = {
        {kDitherShapedEWeighted,   46000, 9,  kSox_iew44},
        {kDitherShapedShibata,     48000, 16, kSox_shi48},
        {kDitherShapedShibata,     44100, 20, kSox_shi44},
        {kDitherShapedShibataLow,  48000, 16, kSox_shl48},
        {kDitherShapedShibataLow,  44100, 15, kSox_shl44},
        {kDitherShapedShibataHigh, 44100, 20, kSox_shh44},
};

static inline const DitherRatedFilter *soxDitherFilter(int type, int sampleRate) {
    for (const auto &f: kSoxDitherFilters) {
        if (f.type == type && std::fabs(static_cast<double>(sampleRate - f.rate)) <= f.rate * 0.05) return &f;
    }
    return nullptr;
}

/** xorshift32: fast, good-enough uniform random numbers for dither noise. */
inline uint32_t nextRandom(uint32_t &state) {
    uint32_t x = state;
    x ^= x << 13;
    x ^= x >> 17;
    x ^= x << 5;
    state = x;
    return x;
}

/** Uniform random value in [-0.5, 0.5) LSB. */
inline double uniform(uint32_t &seed) {
    return static_cast<double>(nextRandom(seed)) / 4294967296.0 - 0.5;
}

/** The dither type used at [sampleRate]: shaped types fall back to triangular where unsupported. */
static inline int effectiveType(int type, int sampleRate) {
    if (type < kDitherRectangular || type > kDitherMaxType) return kDitherTriangular;
    if ((type == kDitherShapedLipshitz || type == kDitherShapedFWeighted) && sampleRate > kDitherShapingMaxRate) {
        return kDitherTriangular;
    }
    if (type >= kDitherShapedEWeighted && soxDitherFilter(type, sampleRate) == nullptr) {
        return kDitherTriangular;
    }
    return type;
}

/** Whether dither is worth doing at [bits]: 16 and 24. A 32-bit integer holds float exactly. */
inline bool usefulAt(int bits) { return bits == 16 || bits == 24; }

struct Ditherer {
    int type = kDitherTriangular;   ///< As asked.
    int bits = 0;                   ///< 16 or 24; 0 = not configured.
    int rate = 0;
    int effType = kDitherTriangular;///< What really runs at [rate].
    const float *coeffs = nullptr;
    int taps = 0;
    double scale = 0.0;             ///< LSBs per unit (2^(bits-1)).
    uint32_t seed = 0x9E3779B9u;
    float hist[kDitherMaxChannels][kDitherHistory] = {};
    uint32_t lastRandom[kDitherMaxChannels] = {};

    /** Clears the noise-shaping and high-pass history (new type, word length or stream). */
    void reset() {
        memset(hist, 0, sizeof(hist));
        memset(lastRandom, 0, sizeof(lastRandom));
    }

    /** Sets type, word length and rate; clears the history only when something changed. */
    void configure(int newType, int newBits, int newRate) {
        if (newType == type && newBits == bits && newRate == rate) return;
        type = newType;
        bits = newBits;
        rate = newRate;
        effType = effectiveType(newType, newRate);
        coeffs = nullptr;
        taps = 0;
        if (effType == kDitherShapedLipshitz) {
            coeffs = kDitherLipshitz;
            taps = 5;
        } else if (effType == kDitherShapedFWeighted) {
            coeffs = kDitherFWeighted;
            taps = 9;
        } else if (effType >= kDitherShapedEWeighted) {
            const DitherRatedFilter *f = soxDitherFilter(effType, newRate);
            if (f) {
                coeffs = f->coeffs;
                taps = f->taps;
            }
        }
        scale = (newBits > 1 && newBits < 32) ? static_cast<double>(1u << (newBits - 1)) : 0.0;
        reset();
    }

    /**
     * The integer code for sample [x] (full scale 1.0) on channel [c], dithered and clamped to
     * [-2^(bits-1), 2^(bits-1) - 1]. NaN and infinity become silence. [configure] first.
     */
    inline int32_t code(float x, int c) {
        const double in = std::isfinite(x) ? static_cast<double>(x) * scale : 0.0;
        float *h = (c >= 0 && c < kDitherMaxChannels) ? hist[c] : nullptr;
        double feedback = 0.0;
        if (coeffs && h) {
            for (int k = 0; k < taps; ++k) feedback += static_cast<double>(coeffs[k]) * h[k];
        }
        const double v = in - feedback;
        double d;
        if (effType == kDitherRectangular) {
            d = uniform(seed);
        } else if (effType == kDitherTriangularHighPass && h) {
            const uint32_t r = nextRandom(seed);
            const uint32_t prev = lastRandom[c];
            lastRandom[c] = r;
            d = (static_cast<double>(r) - static_cast<double>(prev)) / 4294967296.0;
        } else {
            d = uniform(seed) + uniform(seed);
        }
        double y = std::floor(v + d + 0.5);
        const double maxCode = scale - 1.0;
        if (y > maxCode) y = maxCode;
        else if (y < -scale) y = -scale;
        if (coeffs && h) {
            // Error of this sample, clamped so a clipped burst cannot run away.
            double e = y - v;
            if (e > 2.0) e = 2.0;
            else if (e < -2.0) e = -2.0;
            for (int k = kDitherHistory - 1; k > 0; --k) h[k] = h[k - 1];
            h[0] = static_cast<float>(e);
        }
        return static_cast<int32_t>(y);
    }
};

}  // namespace madmax_dither
