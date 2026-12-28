#pragma clang diagnostic push
#pragma ide diagnostic ignored "modernize-loop-convert"
/**
 * @file dsp-engine.cpp
 * @brief JNI bridge and implementation for the MadMax unified native DSP engine.
 *
 * Exposes a single hot-path JNI function, [nativeDspProcessAudio], that applies the full
 * DSP chain — 10-band EQ (gated by the EQ enable switch), bass/treble shelves (always active),
 * stereo widening, pan, tape saturation, and Freeverb-style stereo reverb — to a caller-provided
 * [jfloatArray] entirely in-place. Zero heap allocations occur on the audio hot path; the input
 * array is pinned with [GetFloatArrayElements] and committed back with mode 0 via
 * [ReleaseFloatArrayElements].
 *
 * The reverb stage uses a classic Freeverb topology:
 *   - 4 parallel comb filters per channel with high-frequency damping in the feedback path.
 *   - 2 series all-pass diffusers per channel (constant feedback 0.5).
 *   - Left and right channels have slightly different delay lengths (+23 samples at 44100 Hz)
 *     for natural stereo decorrelation.
 *   - Reverb is placed AFTER all tone-shaping stages so it adds pure spatial depth without
 *     interacting with the equalization or saturation character.
 *
 * EQ filters run in 64-bit double precision (float64x2_t NEON on arm64). ARM NEON SIMD acceleration is used for the biquad EQ, stereo widening, balance, and
 * saturation stages. The reverb hot path uses a scalar loop because the feedback-dependent
 * data hazards in ring-buffer processing prevent effective SIMD vectorization.
 *
 * Output-latency compensation for the visualizer:
 *   The fully-processed mono downmix is written into a circular pre-delay ring buffer
 *   ([DspContext::vizDelayBuf]) before it is accumulated in the FFT window. The read
 *   cursor lags the write cursor by [DspContext::outputLatencySamples], a value derived
 *   from the hardware audio output latency reported by the Kotlin layer via
 *   [nativeDspSetOutputLatency]. This ensures that the FFT frame emitted to the visualizer
 *   corresponds to the audio the listener is actually hearing at that instant, eliminating
 *   the visual-leads-audio artifact on sharp transients (e.g., kick-drum bass impact)
 *   that is otherwise observable when the hardware buffer is large (e.g., Bluetooth A2DP).
 *
 * @author Hamza417
 */

#include <jni.h>
#include <android/log.h>
#include <cmath>
#include <cstring>
#include <cstdlib>
#include <new>

#include "dsp-engine.h"
#include "fft-context.h"
#include "pffft/pffft.h"

#if defined(__ARM_NEON) || defined(__ARM_NEON__)
#include <arm_neon.h>
#define DSP_NEON_ENABLED 1
#else
#define DSP_NEON_ENABLED 0
#endif

#define DSP_TAG "MadMaxDspEngine"
#define DSP_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, DSP_TAG, __VA_ARGS__)
#define DSP_LOGI(...) __android_log_print(ANDROID_LOG_INFO,  DSP_TAG, __VA_ARGS__)

/** Minimum drive magnitude treated as active saturation (avoids divide-by-zero in compensation). */
static constexpr float kSatDriveEpsilon = 0.001f;

/** Minimum gain deviation from neutral (direct = 1, cross = 0) to apply the M/S matrix. */
static constexpr float kWidenEpsilon = 0.0001f;

/** Pan gains within this distance of 1.0 are treated as unity (center). */
static constexpr float kPanEpsilon = 0.0001f;

/**
 * Returns the identity biquad coefficient set: b0 = 1, all others = 0.
 * Applying this to any input returns the input unmodified.
 */
static inline BiquadCoeffs identityBiquad() {
    BiquadCoeffs c;
    c.b0 = 1.f;
    c.b1 = c.b2 = c.a1 = c.a2 = 0.f;
    return c;
}

/**
 * Computes normalized RBJ peaking EQ biquad coefficients for a single band.
 *
 * When [gainDb] is within [kDspFlatThresholdDb] of 0 dB the identity coefficients
 * are returned, avoiding unnecessary floating-point work per sample.
 *
 * RBJ peaking-EQ formulas (a0-normalized):
 *   A = 10^(gain / 40)      alpha = sin(w0) / (2Q)
 *   b0 = 1 + alpha*A        b1 = b2_a1 = -2*cos(w0)     b2 = 1 - alpha*A
 *   a0 = 1 + alpha/A        a2 = 1 - alpha/A
 *
 * @param f0       Center frequency in Hz.
 * @param gainDb   Gain in dB, range [-15, +15].
 * @param sampleHz Sample rate in Hz.
 * @return Normalized BiquadCoeffs for the requested band.
 */
/**
 * Highest centre frequency a filter is built at, as a fraction of the sample rate. A peak or
 * cut centred above it would fold back below Nyquist (a 16 kHz band at 22.05 kHz would boost
 * 6 kHz), so such a band is left flat: the frequencies it would change aren't in the signal.
 */
static constexpr float kNyquistGuard = 0.49f;

static BiquadCoeffs computePeakingEq(float f0, float gainDb, int sampleHz) {
    if (fabsf(gainDb) < kDspFlatThresholdDb) {
        return identityBiquad();
    }
    if (sampleHz <= 0 || f0 >= kNyquistGuard * static_cast<float>(sampleHz)) {
        return identityBiquad();
    }
    const double A = pow(10.0, static_cast<double>(gainDb) / 40.0);
    const double omega = 2.0 * M_PI * static_cast<double>(f0) / static_cast<double>(sampleHz);
    const double sinOmega = sin(omega);
    const double cosOmega = cos(omega);
    const double alpha = sinOmega / (2.0 * static_cast<double>(kDspBandQ));
    const double a0_inv = 1.0 / (1.0 + alpha / A);

    BiquadCoeffs c;
    c.b0 = (1.0 + alpha * A) * a0_inv;
    c.b1 = (-2.0 * cosOmega) * a0_inv;
    c.b2 = (1.0 - alpha * A) * a0_inv;
    c.a1 = (-2.0 * cosOmega) * a0_inv;
    c.a2 = (1.0 - alpha / A) * a0_inv;
    return c;
}

/**
 * Same as [computePeakingEq] but accepts an explicit Q factor instead of using the
 * fixed [kDspBandQ] constant. Used exclusively by the parametric EQ path where the user
 * can dial both frequency and bandwidth independently for each band.
 *
 * @param f0       Center frequency in Hz.
 * @param gainDb   Gain in dB, range [-15, +15].
 * @param q        Q (resonance) factor — higher values produce a narrower peak.
 * @param sampleHz Sample rate in Hz.
 * @return Normalized BiquadCoeffs for the requested band.
 */
static BiquadCoeffs
computePeakingEqWithQ(float f0, float gainDb, float q, int sampleHz, int filterType) {
    const bool gainless = filterType >= kPeqTypeLowPass && filterType <= kPeqTypeAllPass;
    if (!gainless && fabsf(gainDb) < kDspFlatThresholdDb) {
        return identityBiquad();
    }
    if (sampleHz <= 0) return identityBiquad();

    // Above the guard a band's frequency isn't in the signal. Filters that leave everything
    // below their frequency alone (peak, high shelf, low-pass, notch, all-pass) are then flat.
    // The others (high-pass, band-pass, low shelf) act on everything below, so they are built
    // at the guard frequency instead, which keeps them stable and close to what was asked.
    const float maxFreq = static_cast<float>(sampleHz) * kNyquistGuard;
    if (f0 >= maxFreq) {
        switch (filterType) {
            case kPeqTypeHighPass:
            case kPeqTypeBandPass:
            case kPeqTypeLowShelf:
                f0 = maxFreq;
                break;
            default:
                return identityBiquad();
        }
    }
    if (f0 < 1.0f) f0 = 1.0f;

    if (gainless) {
        /*
         * RBJ cookbook low-pass, high-pass, band-pass (0 dB peak) and notch. These shape the
         * response by frequency and Q only; the band's gain is ignored.
         */
        const double omega = 2.0 * M_PI * f0 / static_cast<double>(sampleHz);
        const double cosOmega = cos(omega);
        const double safeQ = (q < 0.01f) ? 0.01 : static_cast<double>(q);
        const double alpha = sin(omega) / (2.0 * safeQ);
        const double a0_inv = 1.0 / (1.0 + alpha);

        BiquadCoeffs c;
        switch (filterType) {
            case kPeqTypeLowPass:
                c.b0 = (1.0 - cosOmega) * 0.5 * a0_inv;
                c.b1 = (1.0 - cosOmega) * a0_inv;
                c.b2 = c.b0;
                break;
            case kPeqTypeHighPass:
                c.b0 = (1.0 + cosOmega) * 0.5 * a0_inv;
                c.b1 = -(1.0 + cosOmega) * a0_inv;
                c.b2 = c.b0;
                break;
            case kPeqTypeBandPass:
                c.b0 = alpha * a0_inv;
                c.b1 = 0.0;
                c.b2 = -alpha * a0_inv;
                break;
            case kPeqTypeAllPass:
                c.b0 = (1.0 - alpha) * a0_inv;
                c.b1 = -2.0 * cosOmega * a0_inv;
                c.b2 = 1.0; // (1 + alpha) / (1 + alpha)
                break;
            default: // kPeqTypeNotch
                c.b0 = a0_inv;
                c.b1 = -2.0 * cosOmega * a0_inv;
                c.b2 = a0_inv;
                break;
        }
        c.a1 = -2.0 * cosOmega * a0_inv;
        c.a2 = (1.0 - alpha) * a0_inv;
        return c;
    }

    if (filterType == 1) { // Low Shelf
        // RBJ Low Shelf (using Q to adjust slope S, S=1 is Q=1/sqrt(2))
        const double A = pow(10.0, static_cast<double>(gainDb) / 40.0);
        const double omega = 2.0 * M_PI * static_cast<double>(f0) / static_cast<double>(sampleHz);
        const double cosOmega = cos(omega);
        const double sinOmega = sin(omega);
        const double safeQ = (q < 0.01f) ? 0.01 : static_cast<double>(q);
        const double alpha = sinOmega / (2.0 * safeQ);

        const double twoSqrtAAlpha = 2.0 * sqrt(A) * alpha;
        const double a0_inv = 1.0 / ((A + 1.0) + (A - 1.0) * cosOmega + twoSqrtAAlpha);

        BiquadCoeffs c;
        c.b0 = A * ((A + 1.0) - (A - 1.0) * cosOmega + twoSqrtAAlpha) * a0_inv;
        c.b1 = 2.0 * A * ((A - 1.0) - (A + 1.0) * cosOmega) * a0_inv;
        c.b2 = A * ((A + 1.0) - (A - 1.0) * cosOmega - twoSqrtAAlpha) * a0_inv;
        c.a1 = -2.0 * ((A - 1.0) + (A + 1.0) * cosOmega) * a0_inv;
        c.a2 = ((A + 1.0) + (A - 1.0) * cosOmega - twoSqrtAAlpha) * a0_inv;
        return c;
    } else if (filterType == 2) { // High Shelf
        const double A = pow(10.0, static_cast<double>(gainDb) / 40.0);
        const double omega = 2.0 * M_PI * static_cast<double>(f0) / static_cast<double>(sampleHz);
        const double cosOmega = cos(omega);
        const double sinOmega = sin(omega);
        const double safeQ = (q < 0.01f) ? 0.01 : static_cast<double>(q);
        const double alpha = sinOmega / (2.0 * safeQ);

        const double twoSqrtAAlpha = 2.0 * sqrt(A) * alpha;
        const double a0_inv = 1.0 / ((A + 1.0) - (A - 1.0) * cosOmega + twoSqrtAAlpha);

        BiquadCoeffs c;
        c.b0 = A * ((A + 1.0) + (A - 1.0) * cosOmega + twoSqrtAAlpha) * a0_inv;
        c.b1 = -2.0 * A * ((A - 1.0) + (A + 1.0) * cosOmega) * a0_inv;
        c.b2 = A * ((A + 1.0) + (A - 1.0) * cosOmega - twoSqrtAAlpha) * a0_inv;
        c.a1 = 2.0 * ((A - 1.0) - (A + 1.0) * cosOmega) * a0_inv;
        c.a2 = ((A + 1.0) - (A - 1.0) * cosOmega - twoSqrtAAlpha) * a0_inv;
        return c;
    }

    // Default: Peaking (filterType == 0)
    const double safeQ = (q < 0.01f) ? 0.01 : static_cast<double>(q);
    const double A = pow(10.0, static_cast<double>(gainDb) / 40.0);
    const double omega = 2.0 * M_PI * static_cast<double>(f0) / static_cast<double>(sampleHz);
    const double sinOmega = sin(omega);
    const double cosOmega = cos(omega);
    const double alpha = sinOmega / (2.0 * safeQ);
    const double a0_inv = 1.0 / (1.0 + alpha / A);

    BiquadCoeffs c;
    c.b0 = (1.0 + alpha * A) * a0_inv;
    c.b1 = (-2.0 * cosOmega) * a0_inv;
    c.b2 = (1.0 - alpha * A) * a0_inv;
    c.a1 = (-2.0 * cosOmega) * a0_inv;
    c.a2 = (1.0 - alpha / A) * a0_inv;
    return c;
}

/**
 * Computes normalized RBJ low-shelf biquad coefficients (shelf slope S = 1).
 *
 * @param f0       Shelf frequency in Hz.
 * @param gainDb   Gain in dB, range [-12, +12].
 * @param sampleHz Sample rate in Hz.
 * @return Normalized BiquadCoeffs for the low-shelf filter.
 */
static BiquadCoeffs computeLowShelf(float f0, float gainDb, int sampleHz, float q = 0.70710678f) {
    if (fabsf(gainDb) < kDspFlatThresholdDb) {
        return identityBiquad();
    }
    const double A = pow(10.0, static_cast<double>(gainDb) / 40.0);
    const double omega = 2.0 * M_PI * static_cast<double>(f0) / static_cast<double>(sampleHz);
    const double cosOmega = cos(omega);
    const double sinOmega = sin(omega);
    const double sqrtA = sqrt(A);
    // Shelf Q: 1/sqrt(2) is RBJ slope S = 1 (the classic shelf); higher Q gives a bump near f0.
    const double alphaS = sinOmega / (2.0 * static_cast<double>(q > 0.1f ? q : 0.1f));
    const double twoSqrtA = 2.0 * sqrtA * alphaS;
    const double a0_inv = 1.0 / ((A + 1.0) + (A - 1.0) * cosOmega + twoSqrtA);

    BiquadCoeffs c;
    c.b0 = A * ((A + 1.0) - (A - 1.0) * cosOmega + twoSqrtA) * a0_inv;
    c.b1 = 2.0 * A * ((A - 1.0) - (A + 1.0) * cosOmega) * a0_inv;
    c.b2 = A * ((A + 1.0) - (A - 1.0) * cosOmega - twoSqrtA) * a0_inv;
    c.a1 = -2.0 * ((A - 1.0) + (A + 1.0) * cosOmega) * a0_inv;
    c.a2 = ((A + 1.0) + (A - 1.0) * cosOmega - twoSqrtA) * a0_inv;
    return c;
}

/**
 * Computes normalized RBJ high-shelf biquad coefficients (shelf slope S = 1).
 *
 * @param f0       Shelf frequency in Hz.
 * @param gainDb   Gain in dB, range [-12, +12].
 * @param sampleHz Sample rate in Hz.
 * @return Normalized BiquadCoeffs for the high-shelf filter.
 */
static BiquadCoeffs computeHighShelf(float f0, float gainDb, int sampleHz, float q = 0.70710678f) {
    if (fabsf(gainDb) < kDspFlatThresholdDb) {
        return identityBiquad();
    }
    const double A = pow(10.0, static_cast<double>(gainDb) / 40.0);
    const double omega = 2.0 * M_PI * static_cast<double>(f0) / static_cast<double>(sampleHz);
    const double cosOmega = cos(omega);
    const double sqrtA = sqrt(A);
    const double sinOmega = sin(omega);
    // Shelf Q: 1/sqrt(2) is RBJ slope S = 1 (the classic shelf); higher Q gives a bump near f0.
    const double alphaS = sinOmega / (2.0 * static_cast<double>(q > 0.1f ? q : 0.1f));
    const double twoSqrtA = 2.0 * sqrtA * alphaS;
    const double a0_inv = 1.0 / ((A + 1.0) - (A - 1.0) * cosOmega + twoSqrtA);

    BiquadCoeffs c;
    c.b0 = A * ((A + 1.0) + (A - 1.0) * cosOmega + twoSqrtA) * a0_inv;
    c.b1 = -2.0 * A * ((A - 1.0) + (A + 1.0) * cosOmega) * a0_inv;
    c.b2 = A * ((A + 1.0) + (A - 1.0) * cosOmega - twoSqrtA) * a0_inv;
    c.a1 = 2.0 * ((A - 1.0) - (A + 1.0) * cosOmega) * a0_inv;
    c.a2 = ((A + 1.0) - (A - 1.0) * cosOmega - twoSqrtA) * a0_inv;
    return c;
}

/**
 * Bass shelf frequency for [ctx]: the user's choice, or [kDspBassShelfHz] if none was set,
 * kept well below Nyquist so the filter stays stable at low sample rates.
 */
static float bassShelfHzFor(const DspContext *ctx) {
    const float hz = ctx->bassShelfHz > 0.f ? ctx->bassShelfHz : kDspBassShelfHz;
    return fminf(hz, 0.45f * static_cast<float>(ctx->sampleRate));
}

/** Treble shelf frequency for [ctx]; see [bassShelfHzFor]. */
static float trebleShelfHzFor(const DspContext *ctx) {
    const float hz = ctx->trebleShelfHz > 0.f ? ctx->trebleShelfHz : kDspTrebleShelfHz;
    return fminf(hz, 0.45f * static_cast<float>(ctx->sampleRate));
}

/**
 * Zeros all biquad states (w1, w2) for all channels and bands in [ctx].
 * Called whenever the audio format changes to prevent discontinuities.
 *
 * @param ctx DSP context whose filter states are to be reset.
 */
static void clearAllBiquadState(DspContext *ctx) {
    for (int ch = 0; ch < kDspMaxChannels; ++ch) {
        for (int b = 0; b < kDspMaxEqBands; ++b) {
            ctx->eqState[ch][b] = BiquadState{};
        }
        ctx->bassState[ch] = BiquadState{};
        ctx->trebleState[ch] = BiquadState{};
    }
}

/**
 * Applies a single Direct Form II Transposed biquad stage to one sample (scalar fallback).
 *
 * Recurrence:
 *   y  = b0*x + w1
 *   w1' = b1*x - a1*y + w2
 *   w2' = b2*x - a2*y
 *
 * @param x     Input sample.
 * @param c     Biquad coefficients.
 * @param state Filter state {w1, w2}, updated in-place.
 * @return Filtered output sample.
 */
static inline float applyBiquadScalar(float xf, const BiquadCoeffs &c, BiquadState &state) {
    const double x = static_cast<double>(xf);
    const double y = c.b0 * x + state.w1;
    state.w1 = c.b1 * x - c.a1 * y + state.w2;
    state.w2 = c.b2 * x - c.a2 * y;
    return static_cast<float>(y);
}

/**
 * Applies a biquad filter to a stereo interleaved buffer using ARM NEON intrinsics.
 *
 * The buffer layout is [L0, R0, L1, R1, ...]. On arm64 a [float64x2_t] vector holds {L_i, R_i}
 * for one stereo frame, allowing the left and right channels to be processed in parallel
 * by a single NEON instruction — two independent biquad instances sharing the same
 * coefficient set but maintaining separate per-channel state in {stL, stR}.
 *
 * Filter math and state are 64-bit double; samples are widened from float on load and
 * narrowed back on store. State is stored back to [stL] and [stR] after all frames.
 *
 * A scalar 64-bit fallback path is compiled for non-arm64 targets (x86_64 emulator builds).
 *
 * @param buf       Pointer to the start of the interleaved stereo PCM buffer.
 * @param numFrames Total number of stereo frames (total samples / 2).
 * @param c         Biquad coefficients shared by both channels.
 * @param stL       Left-channel biquad state, updated in-place.
 * @param stR       Right-channel biquad state, updated in-place.
 */
static void applyBiquadStereo(float *__restrict buf, int numFrames,
                              const BiquadCoeffs &c,
                              BiquadState &stL, BiquadState &stR) {
#if defined(__aarch64__)
    /**
     * 64-bit path: a float64x2_t register holds {L, R} for one frame, so both channels run
     * through the double-precision biquad with one instruction each. Samples are widened
     * from float on load and narrowed back on store; everything in between is 64-bit.
     */
    float64x2_t vW1 = {stL.w1, stR.w1};
    float64x2_t vW2 = {stL.w2, stR.w2};
    const float64x2_t vB0 = vdupq_n_f64(c.b0);
    const float64x2_t vB1 = vdupq_n_f64(c.b1);
    const float64x2_t vB2 = vdupq_n_f64(c.b2);
    const float64x2_t vA1 = vdupq_n_f64(c.a1);
    const float64x2_t vA2 = vdupq_n_f64(c.a2);

    for (int i = 0; i < numFrames; ++i) {
        const float64x2_t x = vcvt_f64_f32(vld1_f32(buf + 2 * i));
        /** y = b0*x + w1 */
        const float64x2_t y = vfmaq_f64(vW1, vB0, x);
        /** w1' = b1*x - a1*y + w2 */
        vW1 = vfmsq_f64(vfmaq_f64(vW2, vB1, x), vA1, y);
        /** w2' = b2*x - a2*y */
        vW2 = vsubq_f64(vmulq_f64(vB2, x), vmulq_f64(vA2, y));
        vst1_f32(buf + 2 * i, vcvt_f32_f64(y));
    }

    stL.w1 = vgetq_lane_f64(vW1, 0);
    stR.w1 = vgetq_lane_f64(vW1, 1);
    stL.w2 = vgetq_lane_f64(vW2, 0);
    stR.w2 = vgetq_lane_f64(vW2, 1);
#else
    /** Scalar 64-bit fallback (x86_64 emulator and any non-arm64 target). */
    for (int i = 0; i < numFrames; ++i) {
        buf[2 * i] = applyBiquadScalar(buf[2 * i], c, stL);
        buf[2 * i + 1] = applyBiquadScalar(buf[2 * i + 1], c, stR);
    }
#endif
}

/**
 * Applies a biquad filter to a mono buffer.
 * Used when [DspContext::channelCount] == 1.
 *
 * @param buf      Pointer to the mono PCM sample array.
 * @param numSamples Total number of samples.
 * @param c        Biquad coefficients.
 * @param st       Mono biquad state, updated in-place.
 */
static void applyBiquadMono(float *__restrict buf, int numSamples,
                            const BiquadCoeffs &c, BiquadState &st) {
    for (int i = 0; i < numSamples; ++i) {
        buf[i] = applyBiquadScalar(buf[i], c, st);
    }
}

/**
 * Applies the M/S stereo-widening matrix to a stereo interleaved buffer using NEON.
 *
 * Matrix per frame:
 *   out_L = directGain * L + crossGain * R
 *   out_R = crossGain  * L + directGain * R
 *
 * [float32x4_t] covers two stereo frames (4 samples) per NEON instruction.
 * Each frame pair {L0, R0, L1, R1} is loaded; the reversed pair {R0, L0, R1, L1}
 * is computed by reversing each 64-bit lane and combined with the direct path.
 *
 * @param buf        Pointer to interleaved stereo PCM buffer.
 * @param numFrames  Total number of stereo frames.
 * @param directGain Direct (same-channel) gain coefficient.
 * @param crossGain  Cross (opposite-channel) gain coefficient.
 */
static void applyStereoWidening(float *__restrict buf, int numFrames,
                                float directGain, float crossGain) {
#if DSP_NEON_ENABLED
    /**
     * Build a 4-lane gain vector alternating {direct, cross, direct, cross}
     * and its pair {cross, direct, cross, direct} to apply the M/S matrix across
     * two interleaved stereo frames in a single vmulq_f32 + vmlaq_f32.
     */
    const float32x4_t vDirect = {directGain, directGain, directGain, directGain};
    const float32x4_t vCross  = {crossGain,  crossGain,  crossGain,  crossGain};

    int i = 0;
    for (; i <= numFrames - 2; i += 2) {
        /** Load 4 samples: {L0, R0, L1, R1} */
        float32x4_t f01  = vld1q_f32(buf + 2 * i);
        float32x2_t f0   = vget_low_f32(f01);   /** {L0, R0} */
        float32x2_t f1   = vget_high_f32(f01);  /** {L1, R1} */

        /** Swap each pair to get the cross-channel source: {R0, L0} and {R1, L1} */
        float32x2_t f0r  = vrev64_f32(f0);
        float32x2_t f1r  = vrev64_f32(f1);

        /**
         * Apply the M/S matrix per frame:
         *   out = directGain * {L, R} + crossGain * {R, L}
         */
        float32x2_t y0 = vadd_f32(vmul_f32(vget_low_f32(vDirect),  f0),
                                   vmul_f32(vget_low_f32(vCross),   f0r));
        float32x2_t y1 = vadd_f32(vmul_f32(vget_high_f32(vDirect), f1),
                                   vmul_f32(vget_high_f32(vCross),  f1r));

        vst1q_f32(buf + 2 * i, vcombine_f32(y0, y1));
    }

    /** Scalar tail. */
    for (; i < numFrames; ++i) {
        const float L    = buf[2 * i];
        const float R    = buf[2 * i + 1];
        buf[2 * i]     = directGain * L + crossGain * R;
        buf[2 * i + 1] = crossGain  * L + directGain * R;
    }
#else
    for (int i = 0; i < numFrames; ++i) {
        const float L = buf[2 * i];
        const float R = buf[2 * i + 1];
        buf[2 * i] = directGain * L + crossGain * R;
        buf[2 * i + 1] = crossGain * L + directGain * R;
    }
#endif
}

/**
 * Applies fixed left/right balance gains to a stereo interleaved buffer using NEON.
 *
 * Each interleaved sample is multiplied by [leftGain] (even indices) or [rightGain]
 * (odd indices). A [float32x4_t] gain vector {L, R, L, R} covers two stereo frames
 * (4 samples) per NEON multiply.
 *
 * @param buf       Pointer to interleaved stereo PCM buffer.
 * @param numFrames Total number of stereo frames.
 * @param leftGain  Left-channel linear gain.
 * @param rightGain Right-channel linear gain.
 */
static void applyBalance(float *__restrict buf, int numFrames,
                         float leftGain, float rightGain) {
#if DSP_NEON_ENABLED
    /** Gain pattern: {L_gain, R_gain, L_gain, R_gain} applied to {L0, R0, L1, R1}. */
    const float32x4_t vGains = {leftGain, rightGain, leftGain, rightGain};

    int i = 0;
    /** Process 2 stereo frames (4 samples) per iteration. */
    for (; i <= numFrames - 2; i += 2) {
        float32x4_t f = vld1q_f32(buf + 2 * i);
        vst1q_f32(buf + 2 * i, vmulq_f32(f, vGains));
    }

    /** Scalar tail. */
    for (; i < numFrames; ++i) {
        buf[2 * i]     *= leftGain;
        buf[2 * i + 1] *= rightGain;
    }
#else
    for (int i = 0; i < numFrames; ++i) {
        buf[2 * i] *= leftGain;
        buf[2 * i + 1] *= rightGain;
    }
#endif
}

/**
 * Applies tape-style soft saturation to an arbitrary sample array using NEON.
 *
 * Transfer function:
 *   y = (drive * x) / (1 + |drive * x|) * compensation
 *
 * where compensation = (1 + drive) / drive normalizes output level across drive settings.
 * This is an algebraic sigmoid —> it is equivalent in shape to [tanh] but avoids the
 * expensive [tanh] implementation, making it safe for use on the audio hot path.
 *
 * NEON reciprocal estimation (vrecpeq_f32 + one Newton-Raphson refinement step) is used
 * instead of a division instruction, maintaining ARMv7 compatibility while providing
 * approximately 23 bits of precision —> more than sufficient for 24-bit audio.
 *
 * [float32x4_t] processes 4 samples per NEON iteration.
 *
 * @param buf        Sample buffer to saturate in-place.
 * @param numSamples Total number of samples (frames * channels).
 * @param drive      Saturation drive in (0, 4].
 * @param comp       Pre-computed compensation factor (1 + drive) / drive.
 */
static void applySaturation(float *__restrict buf, int numSamples,
                            float drive, float comp) {
#if DSP_NEON_ENABLED
    const float32x4_t vDrive = vdupq_n_f32(drive);
    const float32x4_t vComp  = vdupq_n_f32(comp);
    const float32x4_t vOne   = vdupq_n_f32(1.0f);

    int i = 0;
    for (; i <= numSamples - 4; i += 4) {
        float32x4_t x    = vld1q_f32(buf + i);

        /** drive * x */
        float32x4_t dx   = vmulq_f32(vDrive, x);

        /** 1 + |drive * x| */
        float32x4_t denom = vaddq_f32(vOne, vabsq_f32(dx));

        /**
         * Reciprocal estimate + one Newton-Raphson step:
         *   est  = vrecpeq_f32(denom)           (~8-bit accuracy)
         *   refine = est * (2 - denom * est)     (~23-bit accuracy after one step)
         */
        float32x4_t recip = vrecpeq_f32(denom);
        recip = vmulq_f32(recip, vrecpsq_f32(denom, recip));

        /** y = (drive * x) / (1 + |drive * x|) * comp */
        float32x4_t y = vmulq_f32(vmulq_f32(dx, recip), vComp);
        vst1q_f32(buf + i, y);
    }

    /** Scalar tail for any remaining samples. */
    for (; i < numSamples; ++i) {
        float dx = drive * buf[i];
        buf[i]   = (dx / (1.f + fabsf(dx))) * comp;
    }
#else
    for (int i = 0; i < numSamples; ++i) {
        float dx = drive * buf[i];
        buf[i] = (dx / (1.f + fabsf(dx))) * comp;
    }
#endif
}

/** Base comb filter delay lengths (samples at 44100 Hz) — left channel. */
static const int kCombBaseLenL[kReverbCombCount] = {1116, 1188, 1277, 1356};

/** Base comb filter delay lengths — right channel (+23 for stereo decorrelation). */
static const int kCombBaseLenR[kReverbCombCount] = {1139, 1211, 1300, 1379};

/** Base all-pass delay lengths (samples at 44100 Hz) — left channel. */
static const int kAllpassBaseLenL[kReverbAllpassCount] = {556, 441};

/** Base all-pass delay lengths — right channel (+23 for stereo decorrelation). */
static const int kAllpassBaseLenR[kReverbAllpassCount] = {579, 464};

/**
 * Zeroes all reverb delay-line ring buffers and resets every write cursor and damping
 * filter state to zero.
 *
 * Call this only on initial construction or after a sample-rate change — never during
 * real-time parameter dragging. The audio thread reads these buffers continuously;
 * wiping them during live interaction causes the reverb tail to stutter.
 *
 * @param ctx DSP context whose reverb buffers are to be cleared.
 */
static void clearReverbBuffers(DspContext *ctx) {
    for (int i = 0; i < kReverbCombCount; ++i) {
        if (ctx->reverbL.comb[i].buf)
            memset(ctx->reverbL.comb[i].buf, 0, kReverbMaxDelayLen * sizeof(float));
        if (ctx->reverbR.comb[i].buf)
            memset(ctx->reverbR.comb[i].buf, 0, kReverbMaxDelayLen * sizeof(float));
        ctx->reverbL.comb[i].pos = 0;
        ctx->reverbR.comb[i].pos = 0;
        ctx->reverbL.comb[i].dampState = 0.f;
        ctx->reverbR.comb[i].dampState = 0.f;
    }
    for (int i = 0; i < kReverbAllpassCount; ++i) {
        if (ctx->reverbL.allpass[i].buf)
            memset(ctx->reverbL.allpass[i].buf, 0, kReverbMaxDelayLen * sizeof(float));
        if (ctx->reverbR.allpass[i].buf)
            memset(ctx->reverbR.allpass[i].buf, 0, kReverbMaxDelayLen * sizeof(float));
        ctx->reverbL.allpass[i].pos = 0;
        ctx->reverbR.allpass[i].pos = 0;
    }
}

/**
 * Recomputes all delay-line lengths from [reverbSizeParam] and the current [sampleRate].
 *
 * Does NOT clear the ring buffers. Old content will decay naturally through the feedback
 * path, avoiding any audible stutter when the user drags the Size knob in real-time.
 * If a write cursor now sits beyond the new length it is wrapped back into range.
 *
 * @param ctx DSP context whose delay lengths are to be updated.
 */
static void updateReverbSize(DspContext *ctx) {
    const float size = ctx->reverbSizeParam;
    const float srScale = (float) ctx->sampleRate / 44100.0f;
    const float sizeScale = 0.5f + 0.5f * size;  /** [0.5, 1.0] */

    for (int i = 0; i < kReverbCombCount; ++i) {
        int lenL = (int) ((float) kCombBaseLenL[i] * srScale * sizeScale);
        int lenR = (int) ((float) kCombBaseLenR[i] * srScale * sizeScale);
        lenL = (lenL < 1) ? 1 : (lenL >= kReverbMaxDelayLen ? kReverbMaxDelayLen - 1 : lenL);
        lenR = (lenR < 1) ? 1 : (lenR >= kReverbMaxDelayLen ? kReverbMaxDelayLen - 1 : lenR);
        ctx->reverbL.comb[i].len = lenL;
        ctx->reverbR.comb[i].len = lenR;
        /** Guard cursors: if they now exceed the new length, wrap them back into range. */
        if (ctx->reverbL.comb[i].pos >= lenL) ctx->reverbL.comb[i].pos = 0;
        if (ctx->reverbR.comb[i].pos >= lenR) ctx->reverbR.comb[i].pos = 0;
    }
    for (int i = 0; i < kReverbAllpassCount; ++i) {
        int lenL = (int) ((float) kAllpassBaseLenL[i] * srScale * sizeScale);
        int lenR = (int) ((float) kAllpassBaseLenR[i] * srScale * sizeScale);
        lenL = (lenL < 1) ? 1 : (lenL >= kReverbMaxDelayLen ? kReverbMaxDelayLen - 1 : lenL);
        lenR = (lenR < 1) ? 1 : (lenR >= kReverbMaxDelayLen ? kReverbMaxDelayLen - 1 : lenR);
        ctx->reverbL.allpass[i].len = lenL;
        ctx->reverbR.allpass[i].len = lenR;
        if (ctx->reverbL.allpass[i].pos >= lenL) ctx->reverbL.allpass[i].pos = 0;
        if (ctx->reverbR.allpass[i].pos >= lenR) ctx->reverbR.allpass[i].pos = 0;
    }
}

/**
 * Recomputes comb-filter feedback and high-frequency damping coefficients from the
 * independent user parameters [reverbDecayParam] and [reverbDampParam].
 *
 * Does NOT touch delay lengths or ring buffers. Safe to call at any time, including
 * during continuous knob dragging at UI frame rates with zero audible artifact.
 *
 * Mapping:
 *   feedback = 0.40 + 0.55 * decay  →  [0.40 (short) … 0.95 (long)]
 *   damp1    = 0.10 + 0.70 * damp   →  [0.10 (bright) … 0.80 (dark)]
 *
 * All-pass filters always use kReverbAllpassG = 0.5 and need no damping update.
 *
 * @param ctx DSP context whose comb coefficients are to be updated.
 */
static void updateReverbCoeffs(DspContext *ctx) {
    const float feedback = 0.40f + 0.55f * ctx->reverbDecayParam;
    const float damp1 = 0.10f + 0.70f * ctx->reverbDampParam;

    for (int i = 0; i < kReverbCombCount; ++i) {
        ctx->reverbL.comb[i].feedback = feedback;
        ctx->reverbL.comb[i].damp1 = damp1;
        ctx->reverbR.comb[i].feedback = feedback;
        ctx->reverbR.comb[i].damp1 = damp1;
    }
    for (int i = 0; i < kReverbAllpassCount; ++i) {
        ctx->reverbL.allpass[i].feedback = kReverbAllpassG;
        ctx->reverbR.allpass[i].feedback = kReverbAllpassG;
    }
}

/**
 * Full reverb initialization: recomputes delay lengths, coefficients, and then zeroes
 * all ring buffers.
 *
 * Use only on context creation or sample-rate change. For real-time parameter updates
 * during playback, prefer the granular [updateReverbSize] / [updateReverbCoeffs] helpers
 * to avoid the memset-induced stutter on the audio thread.
 *
 * @param ctx DSP context to fully initialize.
 */
static void initReverb(DspContext *ctx) {
    updateReverbSize(ctx);
    updateReverbCoeffs(ctx);
    clearReverbBuffers(ctx);
}

/**
 * Advances a single comb filter by one sample and returns the delayed output.
 *
 * A one-pole LP filter is applied inside the feedback path to absorb high-frequency
 * energy over time (simulating air absorption in a real room):
 *   filteredFb = out * (1 - damp1) + prevFiltered * damp1
 *   buf[pos] = in + filteredFb * feedback
 *
 * @param in   Input sample.
 * @param line Comb filter ring buffer and state; modified in-place.
 * @return Delayed and damped comb output.
 */
static inline float processComb(float in, ReverbLine &line) {
    const float out = line.buf[line.pos];
    line.dampState = out * (1.0f - line.damp1) + line.dampState * line.damp1;
    line.buf[line.pos] = in + line.dampState * line.feedback;
    line.pos = (line.pos + 1 >= line.len) ? 0 : (line.pos + 1);
    return out;
}

/**
 * Advances a single all-pass filter by one sample and returns its output.
 *
 * Classic Schroeder all-pass recurrence (constant power, unity gain in magnitude):
 *   stored  = in + g * buf[pos]
 *   out     = buf[pos] - in
 *   buf[pos] = stored
 *
 * @param in   Input sample.
 * @param line All-pass ring buffer and state; modified in-place.
 * @return Diffused all-pass output.
 */
static inline float processAllpass(float in, ReverbLine &line) {
    const float bufSample = line.buf[line.pos];
    const float out = bufSample - in;
    line.buf[line.pos] = in + bufSample * line.feedback;
    line.pos = (line.pos + 1 >= line.len) ? 0 : (line.pos + 1);
    return out;
}

/**
 * Applies the Freeverb reverb to a stereo interleaved buffer in-place.
 *
 * Left and right channels are processed independently through their respective
 * parallel comb filters and series all-pass diffusors, producing decorrelated
 * reverb tails that simulate the natural spatialization of a real room.
 *
 * Input is scaled by the Freeverb fixed-gain of 0.015 before the comb bank so that
 * the steady-state reverb output level is approximately equal to the dry signal
 * at all decay settings, making the wet/dry [mix] knob feel linear in loudness.
 *
 * @param buf       Pointer to interleaved stereo PCM buffer (L0, R0, L1, R1, ...).
 * @param numFrames Number of stereo frames in [buf].
 * @param ctx       DSP context that owns the reverb channel state.
 */
static void applyReverbStereo(float *__restrict buf, int numFrames, DspContext *ctx) {
    const float wet = ctx->reverbWet;
    const float dry = ctx->reverbDry;

    for (int i = 0; i < numFrames; ++i) {
        const float inL = buf[2 * i];
        const float inR = buf[2 * i + 1];
        const float scaledL = inL * 0.015f;
        const float scaledR = inR * 0.015f;

        float sumL = 0.f, sumR = 0.f;
        for (int c = 0; c < kReverbCombCount; ++c) {
            sumL += processComb(scaledL, ctx->reverbL.comb[c]);
            sumR += processComb(scaledR, ctx->reverbR.comb[c]);
        }

        for (int a = 0; a < kReverbAllpassCount; ++a) {
            sumL = processAllpass(sumL, ctx->reverbL.allpass[a]);
            sumR = processAllpass(sumR, ctx->reverbR.allpass[a]);
        }

        buf[2 * i] = dry * inL + wet * sumL;
        buf[2 * i + 1] = dry * inR + wet * sumR;
    }
}

/**
 * Applies the reverb to a mono buffer in-place using only the left-channel state.
 *
 * @param buf        Pointer to the mono PCM sample array.
 * @param numSamples Total number of samples.
 * @param ctx        DSP context that owns the reverb state.
 */
static void applyReverbMono(float *__restrict buf, int numSamples, DspContext *ctx) {
    const float wet = ctx->reverbWet;
    const float dry = ctx->reverbDry;

    for (int i = 0; i < numSamples; ++i) {
        const float in = buf[i];
        const float scaled = in * 0.015f;

        float sum = 0.f;
        for (int c = 0; c < kReverbCombCount; ++c) {
            sum += processComb(scaled, ctx->reverbL.comb[c]);
        }
        for (int a = 0; a < kReverbAllpassCount; ++a) {
            sum = processAllpass(sum, ctx->reverbL.allpass[a]);
        }
        buf[i] = dry * in + wet * sum;
    }
}

/**
 * Accumulates a mono downmix of the current block into [DspContext::vizMono] via an
 * output-latency pre-delay ring buffer, then triggers the FFT when the window is full.
 *
 * Each mono sample is first written into the circular [DspContext::vizDelayBuf] ring buffer.
 * The sample that is actually forwarded to the FFT accumulator is read from the position
 * [DspContext::outputLatencySamples] frames behind the current write cursor. When the
 * output latency is zero the pre-delay path is bypassed entirely and the sample is fed
 * directly, preserving the original zero-overhead behavior.
 *
 * Once [vizBufPos] reaches [FFTContext::size] the function applies the pre-computed Hann
 * window, runs the PFFFT forward transform, computes per-band RMS magnitudes into
 * [DspContext::bandMagnitudes], and sets [DspContext::fftFrameReady] to signal Kotlin.
 *
 * This runs entirely on the audio thread with zero heap allocations; all buffers are
 * pre-allocated in [nativeDspCreate].
 *
 * @param ctx       DSP context that owns the accumulation, delay, and FFT state.
 * @param buf       Current fully-processed PCM buffer (interleaved stereo or mono).
 * @param numFrames Number of audio frames in [buf].
 */
static void feedVisualizer(DspContext *ctx, const float *__restrict buf, int numFrames) {
    FFTContext *fft = ctx->fftCtx;
    if (!fft || !fft->setup || fft->bandCount <= 0 || !fft->bandEdges) return;

    const int fftSize = fft->size;
    const bool isStereo = (ctx->channelCount == 2);
    const int delaySamples = ctx->outputLatencySamples;
    const bool useDelay = (delaySamples > 0) && (ctx->vizDelayBuf != nullptr);

    for (int i = 0; i < numFrames; ++i) {
        /** Mono downmix: average L and R, or copy the single channel for mono streams. */
        const float mono = isStereo
                           ? (buf[2 * i] + buf[2 * i + 1]) * 0.5f
                           : buf[i];

        float sample;
        if (useDelay) {
            /**
             * Write the current mono sample into the pre-delay ring buffer, then read
             * back from the position that is [delaySamples] frames behind the write cursor.
             * The bitmask replaces the modulo to keep this loop branch-light.
             */
            ctx->vizDelayBuf[ctx->vizDelayWritePos] = mono;
            const int readPos = (ctx->vizDelayWritePos - delaySamples + kVizDelayBufSamples)
                                & kVizDelayBufMask;
            sample = ctx->vizDelayBuf[readPos];
            ctx->vizDelayWritePos = (ctx->vizDelayWritePos + 1) & kVizDelayBufMask;
        } else {
            sample = mono;
        }

        ctx->vizMono[ctx->vizBufPos] = sample;
        ctx->vizBufPos++;

        if (ctx->vizBufPos >= fftSize) {
            /**
             * Apply the pre-computed Hann window directly into the PFFFT-aligned
             * input buffer — no extra copy needed since FFTContext::input is reused.
             */
            for (int k = 0; k < fftSize; ++k) {
                fft->input[k] = ctx->vizMono[k] * fft->window[k];
            }

            /** Forward real FFT: packed half-complex ordered output in fft->output. */
            pffft_transform_ordered(fft->setup, fft->input, fft->output,
                                    fft->work, PFFFT_FORWARD);

            /** Compute per-band RMS magnitude from the half-spectrum bins. */
            const int halfSize = fftSize / 2;
            for (int band = 0; band < fft->bandCount; ++band) {
                const int startBin = fft->bandEdges[band];
                const int endBin = (fft->bandEdges[band + 1] > startBin)
                                   ? fft->bandEdges[band + 1] : startBin + 1;
                float sumSq = 0.f;
                int cnt = 0;
                for (int k = startBin; k < endBin && k < halfSize; ++k) {
                    const float re = (k == 0) ? fft->output[0] : fft->output[2 * k];
                    const float im = (k == 0) ? 0.f : fft->output[2 * k + 1];
                    sumSq += re * re + im * im;
                    ++cnt;
                }
                ctx->bandMagnitudes[band] = (cnt > 0) ? sqrtf(sumSq / (float) cnt) : 0.f;
            }

            ctx->fftFrameReady = true;
            ctx->vizBufPos = 0;
        }
    }
}


/** Default limiter release time in seconds (how fast gain recovers after a peak). */
static constexpr float kLimiterReleaseSec = 0.08f;

/** Returns true when [c] is (almost) the identity filter, so skipping it changes nothing audible. */
static inline bool isNearIdentity(const BiquadCoeffs &c) {
    return fabs(c.b0 - 1.0) < 1e-7 && fabs(c.b1) < 1e-7 && fabs(c.b2) < 1e-7
           && fabs(c.a1) < 1e-7 && fabs(c.a2) < 1e-7;
}

/** Recomputes the limiter release coefficient for the current sample rate. */
static void updateLimiterRelease(DspContext *ctx) {
    const float sr = ctx->sampleRate > 0 ? static_cast<float>(ctx->sampleRate) : 48000.f;
    const float sec = ctx->limiterReleaseSec > 0.f ? ctx->limiterReleaseSec : kLimiterReleaseSec;
    ctx->limiterReleaseCoeff = 1.f - expf(-1.f / (sec * sr));
}

/** Crossfeed low-pass corner and delay, close to the classic Bauer / Meier designs. */
static constexpr double kCrossfeedCutoffHz = 700.0;
static constexpr double kCrossfeedDelaySec = 0.0003;

/** Recomputes crossfeed filter and delay for the current sample rate and clears its state. */
static void updateCrossfeed(DspContext *ctx) {
    const double sr = ctx->sampleRate > 0 ? static_cast<double>(ctx->sampleRate) : 48000.0;
    ctx->crossfeedLpCoeff = 1.0 - exp(-2.0 * M_PI * kCrossfeedCutoffHz / sr);
    int delay = static_cast<int>(kCrossfeedDelaySec * sr + 0.5);
    if (delay < 1) delay = 1;
    if (delay >= kCrossfeedDelaySize) delay = kCrossfeedDelaySize - 1;
    ctx->crossfeedDelaySamples = delay;
    ctx->crossfeedLpL = 0.0;
    ctx->crossfeedLpR = 0.0;
    memset(ctx->crossfeedDelayL, 0, sizeof(ctx->crossfeedDelayL));
    memset(ctx->crossfeedDelayR, 0, sizeof(ctx->crossfeedDelayR));
    ctx->crossfeedDelayPos = 0;
}

/**
 * Headphone crossfeed. Each channel gets the other channel low-passed, delayed by about
 * 0.3 ms and mixed in at [DspContext::crossfeedGain]; the sum is scaled back so overall
 * loudness stays about the same.
 */
/** Per-sample step for a 20 ms on/off glide; mirrors Kotlin `core.dsp.StageRamp.step`. */
static inline float stageRampStep(const DspContext *ctx) {
    const int sr = ctx->sampleRate > 0 ? ctx->sampleRate : 48000;
    return 1.f / (static_cast<float>(sr) * 0.020f);
}

/** Moves [current] toward [target] by at most [step]; mirrors `StageRamp.advance`. */
static inline float stageRampAdvance(float current, float target, float step) {
    if (current < target) return fminf(current + step, target);
    if (current > target) return fmaxf(current - step, target);
    return current;
}

/**
 * Balance while its gains are changing: per frame, each gain moves toward its target by at
 * most [step] (a 20 ms glide over the whole 0..1 range), so turning the knob does not click.
 * [left]/[right] are updated to where the glide got to. Stereo interleaved only.
 */
static void applyBalanceGlide(float *__restrict buf, int numFrames, float &left, float &right,
                              float targetLeft, float targetRight, float step) {
    float l = left;
    float r = right;
    for (int i = 0; i < numFrames; ++i) {
        l = stageRampAdvance(l, targetLeft, step);
        r = stageRampAdvance(r, targetRight, step);
        buf[2 * i] *= l;
        buf[2 * i + 1] *= r;
    }
    left = l;
    right = r;
}

/** Crossfeed is heard only while it is on and mono output is off. */
static inline float crossfeedTarget(const DspContext *ctx) {
    return (ctx->crossfeedEnabled && !ctx->monoOutput) ? 1.f : 0.f;
}

static void applyCrossfeed(float *__restrict buf, int numFrames, DspContext *ctx) {
    const float target = crossfeedTarget(ctx);
    const float step = stageRampStep(ctx);
    float mix = ctx->crossfeedMix;
    const double k = ctx->crossfeedLpCoeff;
    const float gain = ctx->crossfeedGain;
    const float norm = ctx->crossfeedNorm;
    const int delay = ctx->crossfeedDelaySamples;
    const int mask = kCrossfeedDelaySize - 1;
    double lpL = ctx->crossfeedLpL;
    double lpR = ctx->crossfeedLpR;
    int pos = ctx->crossfeedDelayPos;
    for (int i = 0; i < numFrames; ++i) {
        const float l = buf[2 * i];
        const float r = buf[2 * i + 1];
        lpL += k * (static_cast<double>(l) - lpL);
        lpR += k * (static_cast<double>(r) - lpR);
        ctx->crossfeedDelayL[pos] = static_cast<float>(lpL);
        ctx->crossfeedDelayR[pos] = static_cast<float>(lpR);
        const int readPos = (pos - delay) & mask;
        const float wetL = (l + gain * ctx->crossfeedDelayR[readPos]) * norm;
        const float wetR = (r + gain * ctx->crossfeedDelayL[readPos]) * norm;
        mix = stageRampAdvance(mix, target, step);
        buf[2 * i] = l + (wetL - l) * mix;
        buf[2 * i + 1] = r + (wetR - r) * mix;
        pos = (pos + 1) & mask;
    }
    ctx->crossfeedMix = mix;
    ctx->crossfeedLpL = lpL;
    ctx->crossfeedLpR = lpR;
    ctx->crossfeedDelayPos = pos;
}

/** Returns the largest absolute sample value in [buf]. */
static float peakOf(const float *__restrict buf, int numSamples) {
    float peak = 0.f;
    for (int i = 0; i < numSamples; ++i) {
        const float a = fabsf(buf[i]);
        if (a > peak) peak = a;
    }
    return peak;
}

/** Counts samples whose magnitude is above full scale (1.0). */
static int countOverFullScale(const float *__restrict buf, int numSamples) {
    int n = 0;
    for (int i = 0; i < numSamples; ++i) {
        if (fabsf(buf[i]) > 1.0f) ++n;
    }
    return n;
}

/** Sums left and right into both channels: L = R = (L + R) / 2. */
static void applyMonoMix(float *__restrict buf, int numFrames, DspContext *ctx) {
    const float target = ctx->monoOutput ? 1.f : 0.f;
    const float step = stageRampStep(ctx);
    float mix = ctx->monoMix;
    for (int i = 0; i < numFrames; ++i) {
        const float l = buf[2 * i];
        const float r = buf[2 * i + 1];
        const float m = 0.5f * (l + r);
        mix = stageRampAdvance(mix, target, step);
        buf[2 * i] = l + (m - l) * mix;
        buf[2 * i + 1] = r + (m - r) * mix;
    }
    ctx->monoMix = mix;
}

/** Swaps left and right, gliding over 20 ms so switching never clicks. */
static void applyChannelSwap(float *__restrict buf, int numFrames, DspContext *ctx) {
    const float target = ctx->swapChannels ? 1.f : 0.f;
    const float step = stageRampStep(ctx);
    float mix = ctx->swapMix;
    for (int i = 0; i < numFrames; ++i) {
        const float l = buf[2 * i];
        const float r = buf[2 * i + 1];
        mix = stageRampAdvance(mix, target, step);
        buf[2 * i] = l + (r - l) * mix;
        buf[2 * i + 1] = r + (l - r) * mix;
    }
    ctx->swapMix = mix;
}

/**
 * Peak limiter with instant attack and smooth release. Both channels share one gain so the
 * stereo image does not shift. A final clamp guarantees no sample ever exceeds the ceiling.
 */
/** Look-ahead of the limiter. Short enough that no one hears the delay, long for a smooth attack. */
static constexpr double kLimiterLookSec = 0.0015;

/** Empties the limiter's delay line and window, for a new format or a fresh start. */
static void limiterReset(DspContext *ctx) {
    int look = static_cast<int>(kLimiterLookSec * static_cast<double>(ctx->sampleRate) + 0.5);
    if (look < 1) look = 1;
    if (look > kLimMaxLook - 1) look = kLimMaxLook - 1;
    ctx->limLook = look;
    memset(ctx->limDelay, 0, sizeof(ctx->limDelay));
    for (int i = 0; i < kLimMaxLook; ++i) ctx->limBox[i] = 1.f;
    ctx->limBoxSum = static_cast<double>(look);
    ctx->limMinHead = 0;
    ctx->limMinTail = 0;
    ctx->limPos = 0;
    ctx->limFrame = 0;
    ctx->limRelGain = 1.f;
    ctx->limiterGain = 1.f;
    ctx->limiterReleasing = false;
}

/**
 * Look-ahead peak limiter. Every frame goes through a (look - 1) frame delay, so the stage
 * always adds the same small latency whether the limiter is on or off and switching it makes
 * no jump. When on (or releasing after being turned off), each incoming frame asks for the gain
 * that keeps it under the ceiling; the sliding minimum of that over the window, released by a
 * one-pole, then averaged over the window, is applied to the delayed frame. Every value in the
 * average belongs to a window that contains the delayed frame, so the gain at a peak is never
 * above what that peak needs, and the gain glides down over the look-ahead instead of jumping.
 */
static void applyLimiter(float *__restrict buf, int numFrames, int ch, DspContext *ctx) {
    if (ch > kDspMaxChannels) {
        // Wider than the delay line holds: limit without look-ahead (instant attack).
        if (!ctx->limiterEnabled) { ctx->limiterReleasing = false; ctx->limiterGain = 1.f; return; }
        const float ceiling = ctx->limiterCeiling;
        const float rel = ctx->limiterReleaseCoeff;
        float g = ctx->limiterGain;
        for (int i = 0; i < numFrames; ++i) {
            float peak = 0.f;
            for (int c = 0; c < ch; ++c) peak = fmaxf(peak, fabsf(buf[i * ch + c]));
            const float target = (peak > ceiling) ? ceiling / peak : 1.f;
            g = (target < g) ? target : g + (target - g) * rel;
            for (int c = 0; c < ch; ++c) buf[i * ch + c] *= g;
        }
        ctx->limiterGain = g;
        return;
    }
    const int look = ctx->limLook > 0 ? ctx->limLook : 1;
    const bool active = ctx->limiterEnabled || ctx->limiterReleasing;
    const float ceiling = ctx->limiterEnabled ? ctx->limiterCeiling : 1e30f;
    const float rel = ctx->limiterReleaseCoeff;
    const int chans = ch < kDspMaxChannels ? ch : kDspMaxChannels;
    const int mask = kLimMaxLook - 1;
    if (!active && (ctx->limMinHead != ctx->limMinTail || ctx->limRelGain != 1.f ||
                    ctx->limBoxSum != static_cast<double>(look))) {
        // Off: make sure the window is clean (unity gains, empty minimum) for the next start.
        for (int k = 0; k < kLimMaxLook; ++k) ctx->limBox[k] = 1.f;
        ctx->limBoxSum = static_cast<double>(look);
        ctx->limMinHead = ctx->limMinTail = 0;
        ctx->limRelGain = 1.f;
        ctx->limiterGain = 1.f;
    }
    float relGain = ctx->limRelGain;
    float applied = ctx->limiterGain;

    for (int i = 0; i < numFrames; ++i) {
        float *frame = buf + i * ch;
        const int pos = ctx->limPos;
        const int readPos = (pos + 1 == look) ? 0 : pos + 1;
        float *slot = ctx->limDelay + pos * kDspMaxChannels;

        if (!active) {
            // Pass through the delay only.
            for (int c = 0; c < chans; ++c) {
                const float in = frame[c];
                slot[c] = in;
                frame[c] = ctx->limDelay[readPos * kDspMaxChannels + c];
            }
            ctx->limPos = readPos;
            continue;
        }

        float peak = 0.f;
        for (int c = 0; c < chans; ++c) {
            const float a = fabsf(frame[c]);
            if (a > peak) peak = a;
            slot[c] = frame[c];
        }
        const float need = (peak > ceiling) ? ceiling / peak : 1.f;

        // Sliding minimum of [need] over the last [look] frames (monotonic deque).
        const int64_t now = ctx->limFrame++;
        while (ctx->limMinTail != ctx->limMinHead &&
               ctx->limMinVal[(ctx->limMinTail - 1) & mask] >= need) {
            ctx->limMinTail = (ctx->limMinTail - 1) & mask;
        }
        ctx->limMinVal[ctx->limMinTail] = need;
        ctx->limMinIdx[ctx->limMinTail] = now;
        ctx->limMinTail = (ctx->limMinTail + 1) & mask;
        while (ctx->limMinIdx[ctx->limMinHead] <= now - look) {
            ctx->limMinHead = (ctx->limMinHead + 1) & mask;
        }
        const float windowMin = ctx->limMinVal[ctx->limMinHead];

        // Release: down at once, up by the release time.
        relGain = (windowMin < relGain) ? windowMin : relGain + (windowMin - relGain) * rel;

        // Average over the window (box filter over the last [look] released gains).
        ctx->limBoxSum += static_cast<double>(relGain) - static_cast<double>(ctx->limBox[pos]);
        ctx->limBox[pos] = relGain;
        float g = static_cast<float>(ctx->limBoxSum / static_cast<double>(look));
        if (g > 1.f) g = 1.f;
        applied = g;

        const float *delayed = ctx->limDelay + readPos * kDspMaxChannels;
        for (int c = 0; c < chans; ++c) {
            float v = delayed[c] * g;
            // Float rounding in the average can leave a hair over the ceiling.
            if (v > ceiling) v = ceiling;
            else if (v < -ceiling) v = -ceiling;
            frame[c] = v;
        }
        ctx->limPos = readPos;
    }

    // Re-sum the window now and then so rounding in the running sum can't build up.
    if ((ctx->limFrame & 0xFFFF) < numFrames) {
        double sum = 0.0;
        for (int k = 0; k < look; ++k) sum += ctx->limBox[k];
        ctx->limBoxSum = sum;
    }

    ctx->limRelGain = relGain;
    ctx->limiterGain = applied;
    if (!ctx->limiterEnabled && ctx->limiterReleasing && relGain >= 0.9999f && applied >= 0.9999f) {
        ctx->limiterReleasing = false;
        // Back to plain delay: the window restarts full of unity gains.
        for (int k = 0; k < kLimMaxLook; ++k) ctx->limBox[k] = 1.f;
        ctx->limBoxSum = static_cast<double>(look);
        ctx->limMinHead = ctx->limMinTail = 0;
        ctx->limRelGain = 1.f;
        ctx->limiterGain = 1.f;
    }
}

/* Dither: the shared engine in output/dither.h (also used by the AAudio, Oboe and USB outputs). */
using madmax_dither::kDitherRectangular;
using madmax_dither::kDitherTriangular;
using madmax_dither::kDitherMaxType;

/** Clears the noise-shaping and high-pass dither history (new type, word length or stream). */
static void resetDitherHistory(DspContext *ctx) {
    ctx->ditherer.reset();
}

/**
 * Quantizes the signal to [DspContext::ditherBits] (16 or 24) with dither of
 * [DspContext::ditherType], in place. The result stays float but lies exactly on the integer
 * grid, so the later conversion to 16/24-bit integers loses nothing more.
 */
static void applyDither(float *__restrict buf, int numFrames, int ch, DspContext *ctx) {
    madmax_dither::Ditherer &d = ctx->ditherer;
    d.configure(ctx->ditherType, ctx->ditherBits, ctx->sampleRate);
    const double lsb = 1.0 / d.scale;
    for (int f = 0; f < numFrames; ++f) {
        for (int c = 0; c < ch; ++c) {
            const int i = f * ch + c;
            buf[i] = static_cast<float>(static_cast<double>(d.code(buf[i], c)) * lsb);
        }
    }
}

/* ============================================================================================
 * Sound effects: Bass Enhance, Loudness, Clarity, Spatial Audio and Volume Leveler.
 *
 * All five are built from standard, openly documented DSP building blocks (RBJ biquads,
 * waveshapers, delay taps, one-pole filters and an RMS detector). Each stage is skipped
 * entirely when it is off and has finished fading out, so they cost nothing by default.
 * ========================================================================================== */

/** Bass Enhance: harmonic level at full strength, low-shelf boost at full strength, cutoff range. */
static constexpr float kBassEnhHarmGain = 0.25f;
static constexpr float kBassEnhShelfMaxDb = 6.0f;
static constexpr float kBassEnhMinHz = 60.f;
static constexpr float kBassEnhMaxHz = 150.f;
static constexpr double kBassEnhEnvReleaseSec = 0.1;

/**
 * Loudness: shelf corners and the dB of boost added per phon that the listening level sits
 * below the reference. Values follow the spread of the ISO 226 equal-loudness contours
 * between roughly 40 and 90 phon (bass needs much more help than treble at low levels).
 */
static constexpr float kLoudLowHz = 85.f;
static constexpr float kLoudHighHz = 10000.f;
static constexpr float kLoudLowDbPerPhon = 0.18f;
static constexpr float kLoudHighDbPerPhon = 0.07f;

/** Clarity: band split, exciter drive and mix, dynamic presence limits. */
static constexpr float kClarityHpHz = 4000.f;
static constexpr float kClarityHarmHpHz = 5000.f;
static constexpr float kClarityDrive = 8.f;
static constexpr float kClarityExciterGain = 0.35f;
static constexpr float kClarityPresenceMax = 0.45f;
static constexpr float kClarityBrightRatio = 0.35f;
static constexpr double kClarityEnvSec = 0.03;

/** Spatial Audio: interaural delays, head-shadow corners, mix gains and reflection taps. */
static constexpr double kSpatialFrontItdSec = 0.00026;
static constexpr double kSpatialRearItdSec = 0.00065;
static constexpr double kSpatialFrontLpHz = 2500.0;
static constexpr double kSpatialRearIpsiLpHz = 6000.0;
static constexpr double kSpatialRearContraLpHz = 1200.0;
static constexpr float kSpatialAmbHpHz = 200.f;
static constexpr float kSpatialFrontGain = 0.30f;
static constexpr float kSpatialRearGain = 0.55f;
static constexpr float kSpatialRearContraGain = 0.6f;
static constexpr float kSpatialNormFactor = 0.35f;
static const double kSpatialTapMsL[kSpatialTapCount] = {4.3, 9.7, 15.1, 22.9};
static const double kSpatialTapMsR[kSpatialTapCount] = {5.9, 11.8, 17.3, 25.4};
static const float kSpatialTapGain[kSpatialTapCount] = {0.42f, -0.33f, 0.25f, -0.18f};

/** Volume Leveler: control block size, time constants, gain range and silence gate. */
static constexpr int kLevelerBlock = 32;
static constexpr double kLevelerRmsSec = 0.4;
static constexpr double kLevelerAttackSec = 0.3;
static constexpr double kLevelerReleaseSec = 2.5;
static constexpr float kLevelerMaxDb = 12.f;
static constexpr float kLevelerGateDb = -50.f;

/** Strength below which a fading-out effect is treated as fully off. */
static constexpr float kEffectEpsilon = 0.0005f;

/** Moves active biquad coefficients [a] a fraction of the way toward [t] (click-free changes). */
static inline void smoothBiquad(BiquadCoeffs &a, const BiquadCoeffs &t) {
    a.b0 += kCoeffSmoothAlpha * (t.b0 - a.b0);
    a.b1 += kCoeffSmoothAlpha * (t.b1 - a.b1);
    a.b2 += kCoeffSmoothAlpha * (t.b2 - a.b2);
    a.a1 += kCoeffSmoothAlpha * (t.a1 - a.a1);
    a.a2 += kCoeffSmoothAlpha * (t.a2 - a.a2);
}

/** Current sample rate, or 48 kHz before the first configure. */
static inline int effectRate(const DspContext *ctx) {
    return ctx->sampleRate > 0 ? ctx->sampleRate : 48000;
}

/** One-pole low-pass coefficient for corner [hz] at sample rate [sr]. */
static inline double onePoleCoeff(double hz, double sr) {
    const double fc = (hz > sr * 0.45) ? sr * 0.45 : hz;
    return 1.0 - exp(-2.0 * M_PI * fc / sr);
}

/** Recomputes Bass Enhance filter targets from cutoff, strength and the sample rate. */
static void updateBassEnhance(DspContext *ctx) {
    const int sr = effectRate(ctx);
    const float fc = ctx->bassEnhCutoffHz;
    ctx->bassEnhLpTarget = computePeakingEqWithQ(fc, 0.f, 0.7071f, sr, kPeqTypeLowPass);
    ctx->bassEnhHpTarget = computePeakingEqWithQ(fc, 0.f, 0.7071f, sr, kPeqTypeHighPass);
    ctx->bassEnhBpLpTarget = computePeakingEqWithQ(4.f * fc, 0.f, 0.7071f, sr, kPeqTypeLowPass);
    const float shelfDb = ctx->bassEnhEnabled ? kBassEnhShelfMaxDb * ctx->bassEnhAmount : 0.f;
    ctx->bassEnhShelfTarget = computeLowShelf(fc, shelfDb, sr);
    ctx->bassEnhEnvRelease = exp(-1.0 / (kBassEnhEnvReleaseSec * static_cast<double>(sr)));
}

/** Recomputes the loudness shelf targets from the listening level. Off = identity. */
static void updateLoudness(DspContext *ctx) {
    const int sr = effectRate(ctx);
    /* Phon below the reference level: 0 at level 100, 50 at level 0. */
    const float deficit = ctx->loudnessEnabled ? 0.5f * (100.f - ctx->loudnessLevel) : 0.f;
    const float highHz = fminf(kLoudHighHz, 0.45f * static_cast<float>(sr));
    ctx->loudLowTarget = computeLowShelf(kLoudLowHz, deficit * kLoudLowDbPerPhon, sr);
    ctx->loudHighTarget = computeHighShelf(highHz, deficit * kLoudHighDbPerPhon, sr);
}

/** Recomputes Clarity filters and envelope speed for the sample rate. */
static void updateClarity(DspContext *ctx) {
    const int sr = effectRate(ctx);
    ctx->clarityHpCoeffs = computePeakingEqWithQ(kClarityHpHz, 0.f, 0.7071f, sr, kPeqTypeHighPass);
    ctx->clarityHarmHpCoeffs = computePeakingEqWithQ(kClarityHarmHpHz, 0.f, 0.7071f, sr,
                                                     kPeqTypeHighPass);
    ctx->clarityEnvCoeff = static_cast<float>(
            1.0 - exp(-1.0 / (kClarityEnvSec * static_cast<double>(sr))));
}

/** Recomputes Spatial Audio delays, reflection taps and filters for the room size and rate. */
static void updateSpatial(DspContext *ctx) {
    const double sr = static_cast<double>(effectRate(ctx));
    int front = static_cast<int>(kSpatialFrontItdSec * sr + 0.5);
    int rear = static_cast<int>(kSpatialRearItdSec * sr + 0.5);
    if (front < 1) front = 1;
    if (rear < 1) rear = 1;
    ctx->spatialFrontItd = front;
    ctx->spatialRearItd = rear;

    /* Room size scales every reflection time between 35 % and 100 % of the base values. */
    const double scale = 0.35 + 0.65 * static_cast<double>(ctx->spatialRoomParam);
    for (int t = 0; t < kSpatialTapCount; ++t) {
        int l = static_cast<int>(kSpatialTapMsL[t] * 0.001 * scale * sr + 0.5);
        int r = static_cast<int>(kSpatialTapMsR[t] * 0.001 * scale * sr + 0.5);
        l = (l < 1) ? 1 : (l >= kSpatialBufSize ? kSpatialBufSize - 1 : l);
        r = (r < 1) ? 1 : (r >= kSpatialBufSize ? kSpatialBufSize - 1 : r);
        ctx->spatialTapL[t] = l;
        ctx->spatialTapR[t] = r;
    }

    ctx->spatialFrontLpK = onePoleCoeff(kSpatialFrontLpHz, sr);
    ctx->spatialRearIpsiLpK = onePoleCoeff(kSpatialRearIpsiLpHz, sr);
    ctx->spatialRearContraLpK = onePoleCoeff(kSpatialRearContraLpHz, sr);
    ctx->spatialAmbHpCoeffs = computePeakingEqWithQ(kSpatialAmbHpHz, 0.f, 0.7071f,
                                                    effectRate(ctx), kPeqTypeHighPass);
}

/** Recomputes Volume Leveler detector and gain-smoothing speeds for the sample rate. */
static void updateLeveler(DspContext *ctx) {
    const double sr = static_cast<double>(effectRate(ctx));
    ctx->levelerMsCoeff = 1.0 - exp(-1.0 / (kLevelerRmsSec * sr));
    ctx->levelerAttackCoeff = static_cast<float>(
            1.0 - exp(-static_cast<double>(kLevelerBlock) / (kLevelerAttackSec * sr)));
    ctx->levelerReleaseCoeff = static_cast<float>(
            1.0 - exp(-static_cast<double>(kLevelerBlock) / (kLevelerReleaseSec * sr)));
}

/** Musical Balance crossover/focus constants. */
static constexpr float kMbBassShelfHz = 135.f;
static constexpr float kMbKickBpHz = 75.f;
static constexpr float kMbSnapHpHz = 2800.f;
static constexpr float kMbHarmonySideHz = 900.f;
static constexpr float kMbHarmonyMidHz = 320.f;
static constexpr float kMbMelodyMidHz = 1850.f;
static constexpr double kMbFastEnvSec = 0.002;
static constexpr double kMbSlowEnvSec = 0.045;

/** Recomputes 4-band Musical Balance filter targets and transient speeds. */
static void updateMusicalBalance(DspContext *ctx) {
    const int sr = effectRate(ctx);
    const double srD = static_cast<double>(sr);
    const float maxHz = 0.45f * static_cast<float>(sr);

    ctx->mbFastCoeff = 1.0 - exp(-1.0 / (kMbFastEnvSec * srD));
    ctx->mbSlowCoeff = 1.0 - exp(-1.0 / (kMbSlowEnvSec * srD));

    const float bassDb = ctx->mbEnabled ? ctx->mbBassDb : 0.f;
    const float harmonyDb = ctx->mbEnabled ? ctx->mbHarmonyDb : 0.f;
    const float melodyDb = ctx->mbEnabled ? ctx->mbMelodyDb : 0.f;
    const float beatDb = ctx->mbEnabled ? ctx->mbBeatDb : 0.f;

    ctx->mbBassTarget = computeLowShelf(fminf(kMbBassShelfHz, maxHz), bassDb, sr, 0.70710678f);
    ctx->mbKickBpCoeffs = computePeakingEqWithQ(fminf(kMbKickBpHz, maxHz), 0.f, 1.0f, sr, kPeqTypeBandPass);
    ctx->mbSnapHpCoeffs = computePeakingEqWithQ(fminf(kMbSnapHpHz, maxHz), 0.f, 0.70710678f, sr, kPeqTypeHighPass);
    ctx->mbHarmonySideTarget = computePeakingEqWithQ(fminf(kMbHarmonySideHz, maxHz), harmonyDb, 0.55f, sr, kPeqTypePeaking);
    ctx->mbHarmonyMidTarget = computePeakingEqWithQ(fminf(kMbHarmonyMidHz, maxHz), 0.35f * harmonyDb, 0.70f, sr, kPeqTypePeaking);
    ctx->mbMelodyMidTarget = computePeakingEqWithQ(fminf(kMbMelodyMidHz, maxHz), melodyDb, 0.65f, sr, kPeqTypePeaking);
    ctx->mbBeatAmount = (fabsf(beatDb) >= kDspFlatThresholdDb)
                        ? (powf(10.f, beatDb / 20.f) - 1.f)
                        : 0.f;
}

/** Recomputes every effect's sample-rate dependent values. */
static void updateAllEffects(DspContext *ctx) {
    updateBassEnhance(ctx);
    updateLoudness(ctx);
    updateClarity(ctx);
    updateSpatial(ctx);
    updateLeveler(ctx);
    updateMusicalBalance(ctx);
}

/**
 * Clears every effect's filter and delay state and snaps smoothed values to their targets.
 * Only for creation and format changes, never while the user is adjusting a control.
 */
static void resetEffectsState(DspContext *ctx) {
    ctx->bassEnhLpCoeffs = ctx->bassEnhLpTarget;
    ctx->bassEnhHpCoeffs = ctx->bassEnhHpTarget;
    ctx->bassEnhBpLpCoeffs = ctx->bassEnhBpLpTarget;
    ctx->bassEnhShelfCoeffs = ctx->bassEnhShelfTarget;
    ctx->bassEnhLpState = BiquadState{};
    ctx->bassEnhHpState = BiquadState{};
    ctx->bassEnhBpLpState = BiquadState{};
    ctx->bassEnhEnv = 0.0;
    ctx->bassEnhAmountCur = ctx->bassEnhEnabled ? ctx->bassEnhAmount : 0.f;

    ctx->loudLowCoeffs = ctx->loudLowTarget;
    ctx->loudHighCoeffs = ctx->loudHighTarget;

    for (int c = 0; c < kDspMaxChannels; ++c) {
        ctx->bassEnhShelfState[c] = BiquadState{};
        ctx->loudLowState[c] = BiquadState{};
        ctx->loudHighState[c] = BiquadState{};
        ctx->clarityHpState[c] = BiquadState{};
        ctx->clarityHarmHpState[c] = BiquadState{};
    }

    ctx->clarityEnvHi = 0.f;
    ctx->clarityEnvFull = 0.f;
    ctx->clarityAmountCur = ctx->clarityEnabled ? ctx->clarityAmount : 0.f;

    if (ctx->spatialBufL) memset(ctx->spatialBufL, 0, kSpatialBufSize * sizeof(float));
    if (ctx->spatialBufR) memset(ctx->spatialBufR, 0, kSpatialBufSize * sizeof(float));
    if (ctx->spatialSurL) memset(ctx->spatialSurL, 0, kSpatialBufSize * sizeof(float));
    if (ctx->spatialSurR) memset(ctx->spatialSurR, 0, kSpatialBufSize * sizeof(float));
    ctx->spatialPos = 0;
    ctx->spatialRunning = false;
    ctx->spatialFrontLpL = ctx->spatialFrontLpR = 0.0;
    ctx->spatialRearIpsiL = ctx->spatialRearIpsiR = 0.0;
    ctx->spatialRearContraL = ctx->spatialRearContraR = 0.0;
    ctx->spatialAmbHpState = BiquadState{};
    ctx->spatialAmountCur = ctx->spatialEnabled ? ctx->spatialAmount : 0.f;

    ctx->levelerMs = 0.0;
    ctx->levelerGainDb = 0.f;
    ctx->levelerGainLin = 1.f;

    ctx->mbBassCoeffs = ctx->mbBassTarget;
    ctx->mbHarmonySideCoeffs = ctx->mbHarmonySideTarget;
    ctx->mbHarmonyMidCoeffs = ctx->mbHarmonyMidTarget;
    ctx->mbMelodyMidCoeffs = ctx->mbMelodyMidTarget;
    for (int c = 0; c < kDspMaxChannels; ++c) {
        ctx->mbBassState[c] = BiquadState{};
    }
    ctx->mbKickBpState = BiquadState{};
    ctx->mbSnapHpState = BiquadState{};
    ctx->mbHarmonySideState = BiquadState{};
    ctx->mbHarmonyMidState = BiquadState{};
    ctx->mbMelodyMidState = BiquadState{};
    ctx->mbKickFastEnv = ctx->mbKickSlowEnv = 0.0;
    ctx->mbSnapFastEnv = ctx->mbSnapSlowEnv = 0.0;
    ctx->mbBeatAmountCur = ctx->mbBeatAmount;
}

/**
 * Bass Enhance (psychoacoustic bass). The bass below the cutoff is isolated with a 2nd-order
 * low-pass on the mid signal, normalized by its own envelope, and run through Chebyshev
 * waveshapers T2 and T3, which turn a sine into exactly its 2nd and 3rd harmonic. The result
 * is scaled back by the envelope, band-limited to cutoff..4x cutoff and mixed into both
 * channels. Small speakers and earbuds that cannot reproduce the fundamental still let the
 * ear "hear" it through these harmonics. A gentle low shelf at the cutoff adds real bass too.
 */
static void applyBassEnhance(float *__restrict buf, int numFrames, int ch, DspContext *ctx) {
    if (numFrames <= 0) return;
    const float target = ctx->bassEnhEnabled ? ctx->bassEnhAmount : 0.f;
    float amt = ctx->bassEnhAmountCur;
    const float step = (target - amt) / static_cast<float>(numFrames);

    if (target > kEffectEpsilon || amt > kEffectEpsilon) {
        const BiquadCoeffs &lpC = ctx->bassEnhLpCoeffs;
        const BiquadCoeffs &hpC = ctx->bassEnhHpCoeffs;
        const BiquadCoeffs &bpC = ctx->bassEnhBpLpCoeffs;
        BiquadState &lpS = ctx->bassEnhLpState;
        BiquadState &hpS = ctx->bassEnhHpState;
        BiquadState &bpS = ctx->bassEnhBpLpState;
        const double rel = ctx->bassEnhEnvRelease;
        double env = ctx->bassEnhEnv;

        for (int i = 0; i < numFrames; ++i) {
            amt += step;
            const float x = (ch == 2) ? 0.5f * (buf[2 * i] + buf[2 * i + 1]) : buf[i];
            const float lp = applyBiquadScalar(x, lpC, lpS);
            const double a = fabs(static_cast<double>(lp));
            env = (a > env) ? a : env * rel;

            float gen = 0.f;
            if (env > 1e-5) {
                double n = static_cast<double>(lp) / env;
                n = (n > 1.0) ? 1.0 : ((n < -1.0) ? -1.0 : n);
                const double n2 = n * n;
                const double t2 = 2.0 * n2 - 1.0;          // Chebyshev T2: 2nd harmonic
                const double t3 = (4.0 * n2 - 3.0) * n;    // Chebyshev T3: 3rd harmonic
                // Soft gate ramp across [1e-5, 1e-4] avoids a step/click when bass decays into silence.
                const double gate = fmin(1.0, (env - 1e-5) / 9e-5);
                gen = static_cast<float>(gate * env * (0.65 * t2 + 0.35 * t3));
            }

            float h = applyBiquadScalar(gen, hpC, hpS);
            h = applyBiquadScalar(h, bpC, bpS);
            const float add = amt * kBassEnhHarmGain * h;
            if (ch == 2) {
                buf[2 * i] += add;
                buf[2 * i + 1] += add;
            } else {
                buf[i] += add;
            }
        }
        ctx->bassEnhEnv = (env < 1e-20) ? 0.0 : env;
    }
    ctx->bassEnhAmountCur = target;

    if (!isNearIdentity(ctx->bassEnhShelfCoeffs)) {
        if (ch == 2) {
            applyBiquadStereo(buf, numFrames, ctx->bassEnhShelfCoeffs,
                              ctx->bassEnhShelfState[0], ctx->bassEnhShelfState[1]);
        } else {
            applyBiquadMono(buf, numFrames, ctx->bassEnhShelfCoeffs, ctx->bassEnhShelfState[0]);
        }
    }
}

/** Loudness compensation: equal-loudness bass and treble shelves. Each skipped when flat. */
static void applyLoudness(float *__restrict buf, int numFrames, int ch, DspContext *ctx) {
    if (numFrames <= 0) return;
    if (!isNearIdentity(ctx->loudLowCoeffs)) {
        if (ch == 2) {
            applyBiquadStereo(buf, numFrames, ctx->loudLowCoeffs,
                              ctx->loudLowState[0], ctx->loudLowState[1]);
        } else {
            applyBiquadMono(buf, numFrames, ctx->loudLowCoeffs, ctx->loudLowState[0]);
        }
    }
    if (!isNearIdentity(ctx->loudHighCoeffs)) {
        if (ch == 2) {
            applyBiquadStereo(buf, numFrames, ctx->loudHighCoeffs,
                              ctx->loudHighState[0], ctx->loudHighState[1]);
        } else {
            applyBiquadMono(buf, numFrames, ctx->loudHighCoeffs, ctx->loudHighState[0]);
        }
    }
}

/**
 * Generates bounded harmonics from a high-band sample: an even-order part (q^2 / (1 + q^2))
 * and an odd-order part (q|q| / (1 + |q|)), scaled back by the drive.
 */
static inline float clarityExcite(float h) {
    const float q = kClarityDrive * h;
    const float aq = fabsf(q);
    const float even = (q * q) / (1.f + q * q);
    const float odd = (q * aq) / (1.f + aq);
    return (0.5f * even + 0.5f * odd) * (1.f / kClarityDrive);
}

/**
 * Clarity: high-band harmonic exciter plus a dynamic presence boost. The band above ~4 kHz
 * is isolated, gently saturated to create new upper harmonics (cleaned by a 5 kHz high-pass),
 * and mixed back. The presence boost adds more of the high band when the music is dull
 * (little treble relative to the full signal) and backs off when it is already bright, so
 * cymbals and sibilants do not get harsh.
 */
static void applyClarity(float *__restrict buf, int numFrames, int ch, DspContext *ctx) {
    if (numFrames <= 0) return;
    const float target = ctx->clarityEnabled ? ctx->clarityAmount : 0.f;
    float amt = ctx->clarityAmountCur;
    const float step = (target - amt) / static_cast<float>(numFrames);
    const BiquadCoeffs &hpC = ctx->clarityHpCoeffs;
    const BiquadCoeffs &hhC = ctx->clarityHarmHpCoeffs;
    const float kEnv = ctx->clarityEnvCoeff;
    const float invBright = 1.f / kClarityBrightRatio;
    float envHi = ctx->clarityEnvHi;
    float envFull = ctx->clarityEnvFull;

    for (int i = 0; i < numFrames; ++i) {
        amt += step;
        if (ch == 2) {
            const float xL = buf[2 * i];
            const float xR = buf[2 * i + 1];
            const float hL = applyBiquadScalar(xL, hpC, ctx->clarityHpState[0]);
            const float hR = applyBiquadScalar(xR, hpC, ctx->clarityHpState[1]);
            envHi += kEnv * (fmaxf(fabsf(hL), fabsf(hR)) - envHi);
            envFull += kEnv * (fmaxf(fabsf(xL), fabsf(xR)) - envFull);
            float dull = 1.f - (envHi / (envFull + 1e-6f)) * invBright;
            dull = (dull < 0.f) ? 0.f : (dull > 1.f ? 1.f : dull);
            const float gDyn = amt * kClarityPresenceMax * dull;
            const float gExc = amt * kClarityExciterGain;
            const float eL = applyBiquadScalar(clarityExcite(hL), hhC, ctx->clarityHarmHpState[0]);
            const float eR = applyBiquadScalar(clarityExcite(hR), hhC, ctx->clarityHarmHpState[1]);
            buf[2 * i] = xL + gDyn * hL + gExc * eL;
            buf[2 * i + 1] = xR + gDyn * hR + gExc * eR;
        } else {
            const float x = buf[i];
            const float h = applyBiquadScalar(x, hpC, ctx->clarityHpState[0]);
            envHi += kEnv * (fabsf(h) - envHi);
            envFull += kEnv * (fabsf(x) - envFull);
            float dull = 1.f - (envHi / (envFull + 1e-6f)) * invBright;
            dull = (dull < 0.f) ? 0.f : (dull > 1.f ? 1.f : dull);
            const float e = applyBiquadScalar(clarityExcite(h), hhC, ctx->clarityHarmHpState[0]);
            buf[i] = x + amt * kClarityPresenceMax * dull * h + amt * kClarityExciterGain * e;
        }
    }
    /* Flush tiny envelope values so silence never leaves denormals behind. */
    ctx->clarityEnvHi = (envHi < 1e-20f) ? 0.f : envHi;
    ctx->clarityEnvFull = (envFull < 1e-20f) ? 0.f : envFull;
    ctx->clarityAmountCur = target;
}

/**
 * Spatial Audio: lightweight speaker virtualization for headphones (stereo only).
 *
 * Four virtual speakers are simulated. The front pair at +/-30 deg is the original L/R, and
 * each also reaches the far ear through a short interaural delay (~0.26 ms) and a head-shadow
 * low-pass (~2.5 kHz). The surround pair at +/-110 deg is fed by the ambience (the side signal
 * L-R, high-passed so bass stays centered) plus a few early-reflection taps whose spacing
 * follows the room size. The surround speakers reach the near ear through a gentle low-pass
 * (sound from behind is duller) and the far ear through a longer delay (~0.65 ms) and a darker
 * low-pass (~1.2 kHz). The result moves the image out of the head without any HRTF database.
 */
static void applySpatial(float *__restrict buf, int numFrames, DspContext *ctx) {
    if (numFrames <= 0) return;
    float *__restrict bL = ctx->spatialBufL;
    float *__restrict bR = ctx->spatialBufR;
    float *__restrict sLb = ctx->spatialSurL;
    float *__restrict sRb = ctx->spatialSurR;

    if (!ctx->spatialRunning) {
        /* Starting up: drop whatever was left in the history from the last time it ran. */
        memset(bL, 0, kSpatialBufSize * sizeof(float));
        memset(bR, 0, kSpatialBufSize * sizeof(float));
        memset(sLb, 0, kSpatialBufSize * sizeof(float));
        memset(sRb, 0, kSpatialBufSize * sizeof(float));
        ctx->spatialPos = 0;
        ctx->spatialFrontLpL = ctx->spatialFrontLpR = 0.0;
        ctx->spatialRearIpsiL = ctx->spatialRearIpsiR = 0.0;
        ctx->spatialRearContraL = ctx->spatialRearContraR = 0.0;
        ctx->spatialAmbHpState = BiquadState{};
        ctx->spatialRunning = true;
    }

    const float target = ctx->spatialEnabled ? ctx->spatialAmount : 0.f;
    float amt = ctx->spatialAmountCur;
    const float step = (target - amt) / static_cast<float>(numFrames);

    const int frontItd = ctx->spatialFrontItd;
    const int rearItd = ctx->spatialRearItd;
    int tapL[kSpatialTapCount];
    int tapR[kSpatialTapCount];
    for (int t = 0; t < kSpatialTapCount; ++t) {
        tapL[t] = ctx->spatialTapL[t];
        tapR[t] = ctx->spatialTapR[t];
    }
    const double kF = ctx->spatialFrontLpK;
    const double kRI = ctx->spatialRearIpsiLpK;
    const double kRC = ctx->spatialRearContraLpK;
    double fL = ctx->spatialFrontLpL, fR = ctx->spatialFrontLpR;
    double riL = ctx->spatialRearIpsiL, riR = ctx->spatialRearIpsiR;
    double rcL = ctx->spatialRearContraL, rcR = ctx->spatialRearContraR;
    const BiquadCoeffs &ambC = ctx->spatialAmbHpCoeffs;
    BiquadState &ambS = ctx->spatialAmbHpState;
    int pos = ctx->spatialPos;

    for (int i = 0; i < numFrames; ++i) {
        amt += step;
        const float xL = buf[2 * i];
        const float xR = buf[2 * i + 1];
        bL[pos] = xL;
        bR[pos] = xR;

        /* Ambience: the side signal, high-passed so the bass stays in the middle. */
        const float amb = applyBiquadScalar(0.5f * (xL - xR), ambC, ambS);

        /* Early reflections taken from each side's own history. */
        float refL = 0.f, refR = 0.f;
        for (int t = 0; t < kSpatialTapCount; ++t) {
            refL += kSpatialTapGain[t] * bL[(pos - tapL[t]) & kSpatialBufMask];
            refR += kSpatialTapGain[t] * bR[(pos - tapR[t]) & kSpatialBufMask];
        }

        /* Virtual surround feeds; opposite ambience polarity keeps them decorrelated. */
        const float sL = amb + refL;
        const float sR = -amb + refR;
        sLb[pos] = sL;
        sRb[pos] = sR;

        const int fp = (pos - frontItd) & kSpatialBufMask;
        const int rp = (pos - rearItd) & kSpatialBufMask;

        /* Front speakers reaching the far ear: delayed and head-shadowed. */
        fL += kF * (static_cast<double>(bR[fp]) - fL);
        fR += kF * (static_cast<double>(bL[fp]) - fR);
        /* Surround speakers: near ear slightly dull, far ear delayed and much darker. */
        riL += kRI * (static_cast<double>(sL) - riL);
        riR += kRI * (static_cast<double>(sR) - riR);
        rcL += kRC * (static_cast<double>(sRb[rp]) - rcL);
        rcR += kRC * (static_cast<double>(sLb[rp]) - rcR);

        const float wetL = kSpatialFrontGain * static_cast<float>(fL)
                           + kSpatialRearGain * static_cast<float>(riL + kSpatialRearContraGain * rcL);
        const float wetR = kSpatialFrontGain * static_cast<float>(fR)
                           + kSpatialRearGain * static_cast<float>(riR + kSpatialRearContraGain * rcR);
        const float norm = 1.f / (1.f + kSpatialNormFactor * amt);
        buf[2 * i] = (xL + amt * wetL) * norm;
        buf[2 * i + 1] = (xR + amt * wetR) * norm;

        pos = (pos + 1) & kSpatialBufMask;
    }

    ctx->spatialFrontLpL = fL;
    ctx->spatialFrontLpR = fR;
    ctx->spatialRearIpsiL = riL;
    ctx->spatialRearIpsiR = riR;
    ctx->spatialRearContraL = rcL;
    ctx->spatialRearContraR = rcR;
    ctx->spatialPos = pos;
    ctx->spatialAmountCur = target;
}

/**
 * Volume Leveler: a slow feed-forward RMS AGC. A ~400 ms mean-square detector measures the
 * level; every [kLevelerBlock] frames the gain needed to reach the target level is computed
 * (scaled by strength, limited to +/-12 dB) and the applied gain glides toward it, quickly-ish
 * when turning down (~300 ms) and slowly when turning up (~2.5 s). Below the silence gate the
 * gain is held so pauses and fade-outs are not pumped up. Gain is ramped per sample.
 */
static void applyLeveler(float *__restrict buf, int numFrames, int ch, DspContext *ctx) {
    if (numFrames <= 0) return;
    const bool en = ctx->levelerEnabled;
    const float amount = ctx->levelerAmount;
    const float targetDb = ctx->levelerTargetDb;
    const double msK = ctx->levelerMsCoeff;
    const float attack = ctx->levelerAttackCoeff;
    const float release = ctx->levelerReleaseCoeff;
    double ms = ctx->levelerMs;
    float gDb = ctx->levelerGainDb;
    float gLin = ctx->levelerGainLin;
    // Measure the music before the player's volume, fades and ducking: otherwise turning the
    // volume down (or a fade-out, or ducking) reads as quiet music and the leveler raises it
    // back by up to kLevelerMaxDb. When the input is muted, keep the last reading.
    const float inGain = ctx->levelerInputGain;
    const bool measure = inGain > 1e-4f;
    const double invG2 = measure ? 1.0 / (static_cast<double>(inGain) * inGain) : 0.0;

    int i = 0;
    while (i < numFrames) {
        const int n = (numFrames - i < kLevelerBlock) ? (numFrames - i) : kLevelerBlock;

        float desired = 0.f;
        if (en) {
            const float rmsDb = 10.f * log10f(static_cast<float>(ms) + 1e-12f);
            if (rmsDb > kLevelerGateDb) {
                desired = amount * (targetDb - rmsDb);
                desired = fmaxf(-kLevelerMaxDb, fminf(kLevelerMaxDb, desired));
            } else {
                desired = gDb;
            }
        }
        gDb += ((desired < gDb) ? attack : release) * (desired - gDb);
        const float gNext = powf(10.f, gDb / 20.f);
        const float gStep = (gNext - gLin) / static_cast<float>(n);

        if (ch == 2) {
            for (int j = i; j < i + n; ++j) {
                const float l = buf[2 * j];
                const float r = buf[2 * j + 1];
                if (measure) ms += msK * (0.5 * (static_cast<double>(l) * l + static_cast<double>(r) * r) * invG2 - ms);
                gLin += gStep;
                buf[2 * j] = l * gLin;
                buf[2 * j + 1] = r * gLin;
            }
        } else {
            for (int j = i; j < i + n; ++j) {
                const float x = buf[j];
                if (measure) ms += msK * (static_cast<double>(x) * x * invG2 - ms);
                gLin += gStep;
                buf[j] = x * gLin;
            }
        }
        gLin = gNext;
        i += n;
    }

    ctx->levelerMs = (ms < 1e-30) ? 0.0 : ms;
    ctx->levelerGainDb = gDb;
    ctx->levelerGainLin = gLin;
}

/**
 * 4-band Musical Balance stage:
 *  - Bass: mono-coherent RBJ low-shelf at 135 Hz.
 *  - Beat / percussion: dual-band transient shaper (kick 75 Hz + snare/hat > 2.8 kHz).
 *  - Harmonic filler: stereo side-channel body (900 Hz) + gentle mid warmth (320 Hz).
 *  - Melody / lead: mid-channel presence focus (1850 Hz).
 * Exact zero-cost bypass when all four bands are 0 dB.
 */
static void applyMusicalBalance(float *__restrict buf, int numFrames, int ch, DspContext *ctx) {
    if (numFrames <= 0) return;

    // 1. Bass low-shelf (135 Hz)
    if (!isNearIdentity(ctx->mbBassCoeffs)) {
        if (ch == 2) {
            applyBiquadStereo(buf, numFrames, ctx->mbBassCoeffs,
                              ctx->mbBassState[0], ctx->mbBassState[1]);
        } else {
            applyBiquadMono(buf, numFrames, ctx->mbBassCoeffs, ctx->mbBassState[0]);
        }
    }

    // 2. Beat / percussion transient shaper (kick + snare/hi-hat onset emphasis)
    const float beatTarget = ctx->mbBeatAmount;
    float beatAmt = ctx->mbBeatAmountCur;
    if (fabsf(beatTarget) > kEffectEpsilon || fabsf(beatAmt) > kEffectEpsilon) {
        const float step = (beatTarget - beatAmt) / static_cast<float>(numFrames);
        const double kFast = ctx->mbFastCoeff;
        const double kSlow = ctx->mbSlowCoeff;
        double kf = ctx->mbKickFastEnv, ks = ctx->mbKickSlowEnv;
        double sf = ctx->mbSnapFastEnv, ss = ctx->mbSnapSlowEnv;
        const BiquadCoeffs &kickC = ctx->mbKickBpCoeffs;
        const BiquadCoeffs &snapC = ctx->mbSnapHpCoeffs;

        for (int i = 0; i < numFrames; ++i) {
            beatAmt += step;
            const float x = (ch == 2) ? 0.5f * (buf[2 * i] + buf[2 * i + 1]) : buf[i];
            const float kick = fabsf(applyBiquadScalar(x, kickC, ctx->mbKickBpState));
            const float snap = fabsf(applyBiquadScalar(x, snapC, ctx->mbSnapHpState));

            kf += kFast * (static_cast<double>(kick) - kf);
            ks += kSlow * (static_cast<double>(kick) - ks);
            sf += kFast * (static_cast<double>(snap) - sf);
            ss += kSlow * (static_cast<double>(snap) - ss);

            const double tKick = (kf > ks && kf > 1e-4) ? ((kf - ks) / (kf + 1e-4)) : 0.0;
            const double tSnap = (sf > ss && sf > 1e-4) ? ((sf - ss) / (sf + 1e-4)) : 0.0;
            const double t = fmin(1.0, 2.2 * fmax(tKick, tSnap));
            float gain = 1.0f + beatAmt * static_cast<float>(t);
            gain = fmaxf(0.25f, fminf(2.2f, gain));

            if (ch == 2) {
                buf[2 * i] *= gain;
                buf[2 * i + 1] *= gain;
            } else {
                buf[i] *= gain;
            }
        }
        ctx->mbKickFastEnv = (kf < 1e-20) ? 0.0 : kf;
        ctx->mbKickSlowEnv = (ks < 1e-20) ? 0.0 : ks;
        ctx->mbSnapFastEnv = (sf < 1e-20) ? 0.0 : sf;
        ctx->mbSnapSlowEnv = (ss < 1e-20) ? 0.0 : ss;
    }
    ctx->mbBeatAmountCur = beatTarget;

    // 3. Harmonic filler (Side 900 Hz + gentle Mid warmth 320 Hz) & Melody / lead (Mid 1850 Hz)
    const bool hSide = !isNearIdentity(ctx->mbHarmonySideCoeffs);
    const bool hMid = !isNearIdentity(ctx->mbHarmonyMidCoeffs);
    const bool mMid = !isNearIdentity(ctx->mbMelodyMidCoeffs);
    if (hSide || hMid || mMid) {
        if (ch == 2) {
            for (int i = 0; i < numFrames; ++i) {
                const float l = buf[2 * i];
                const float r = buf[2 * i + 1];
                float m = 0.5f * (l + r);
                float s = 0.5f * (l - r);
                if (hMid) m = applyBiquadScalar(m, ctx->mbHarmonyMidCoeffs, ctx->mbHarmonyMidState);
                if (mMid) m = applyBiquadScalar(m, ctx->mbMelodyMidCoeffs, ctx->mbMelodyMidState);
                if (hSide) s = applyBiquadScalar(s, ctx->mbHarmonySideCoeffs, ctx->mbHarmonySideState);
                buf[2 * i] = m + s;
                buf[2 * i + 1] = m - s;
            }
        } else {
            for (int i = 0; i < numFrames; ++i) {
                float m = buf[i];
                if (hMid) m = applyBiquadScalar(m, ctx->mbHarmonyMidCoeffs, ctx->mbHarmonyMidState);
                if (mMid) m = applyBiquadScalar(m, ctx->mbMelodyMidCoeffs, ctx->mbMelodyMidState);
                buf[i] = m;
            }
        }
    }
}

/** Starts publishing EQ / tone settings: other writers wait, the audio thread skips the set. */
static void eqWriteBegin(DspContext *ctx) {
    pthread_mutex_lock(&ctx->eqWriteLock);
    ctx->eqSeq.store(ctx->eqSeq.load(std::memory_order_relaxed) + 1u, std::memory_order_relaxed);
    std::atomic_thread_fence(std::memory_order_release);
}

/** Finishes publishing: the audio thread takes the whole set at its next block. */
static void eqWriteEnd(DspContext *ctx) {
    ctx->eqSeq.store(ctx->eqSeq.load(std::memory_order_relaxed) + 1u, std::memory_order_release);
    pthread_mutex_unlock(&ctx->eqWriteLock);
}

/** A flat set: every band identity, both shelves flat. */
static void eqParamsFlat(DspEqParams &p) {
    for (int b = 0; b < kDspMaxEqBands; ++b) {
        p.target[b] = identityBiquad();
        p.channel[b] = kPeqChannelBoth;
    }
    p.activeBands = kDspEqBandCount;
    p.flat = true;
    p.bassTarget = identityBiquad();
    p.trebleTarget = identityBiquad();
    p.bassFlat = true;
    p.trebleFlat = true;
}

extern "C" {


/**
 * Allocates and initializes a [DspContext] bound to the given [FFTContext].
 *
 * All biquad coefficients are set to identity, all gains to their neutral values
 * (stereo width 1.0, center pan, saturation drive 0), and the EQ is enabled.
 * The [vizMono] and [bandMagnitudes] scratch buffers are heap-allocated using the
 * sizes reported by the supplied [fftHandle].
 *
 * @param env          JNI environment pointer.
 * @param thiz         Calling Java/Kotlin object (unused).
 * @param fftHandle    Opaque pointer returned by [VisualizerProcessor.nativeCreate].
 * @param sampleRate   Initial sample rate in Hz.
 * @param channelCount Number of interleaved audio channels (1 or 2).
 * @return Opaque pointer to [DspContext] cast to jlong, or 0 on allocation failure.
 */
JNIEXPORT jlong JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspCreate(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong fftHandle, jint sampleRate, jint channelCount) {

    auto *fft = reinterpret_cast<FFTContext *>(fftHandle);
    if (!fft || fft->size <= 0) {
        DSP_LOGE("nativeDspCreate: invalid fftHandle");
        return 0L;
    }

    auto *ctx = static_cast<DspContext *>(calloc(1, sizeof(DspContext)));
    if (!ctx) {
        DSP_LOGE("nativeDspCreate: DspContext allocation failed");
        return 0L;
    }

    ctx->sampleRate = static_cast<int>(sampleRate);
    ctx->channelCount = static_cast<int>(channelCount);
    ctx->bassShelfHz = kDspBassShelfHz;
    ctx->trebleShelfHz = kDspTrebleShelfHz;
    ctx->bassShelfQ = 0.70710678f;
    ctx->trebleShelfQ = 0.70710678f;
    /**
     * Not kept: the visualizer destroys and recreates this FFTContext when its resolution
     * changes or it resets, on its own schedule, and a kept pointer would then be written
     * into after it was freed (stage 10, every block). Nothing reads the DSP's own spectrum
     * (nativeDspReadBandMagnitudes has no caller; the visualizer runs its own FFT), so
     * stage 10 stays off. The sizes below are read once, while the context is alive.
     */
    ctx->fftCtx = nullptr;
    ctx->vizBufPos = 0;
    ctx->fftFrameReady = false;

    ctx->vizMono = static_cast<float *>(calloc(fft->size, sizeof(float)));
    ctx->bandMagnitudes = (fft->bandCount > 0)
                          ? static_cast<float *>(calloc(fft->bandCount, sizeof(float)))
                          : nullptr;

    /**
     * Pre-delay ring buffer for output-latency compensation.
     * calloc zeroes the buffer so the first [outputLatencySamples] samples emitted
     * to the FFT accumulator are silence, which correctly represents the fact that
     * no audio has been heard yet during the initial hardware latency window.
     */
    ctx->vizDelayBuf = static_cast<float *>(calloc(kVizDelayBufSamples, sizeof(float)));
    ctx->vizDelayWritePos = 0;
    ctx->outputLatencySamples = 0;
    ctx->outputLatencyMs = 0;

    if (!ctx->vizDelayBuf) {
        DSP_LOGE("nativeDspCreate: vizDelayBuf allocation failed — latency compensation disabled");
        /** Non-fatal: the feedVisualizer guard skips the delay path when vizDelayBuf is null. */
    }

    if (!ctx->vizMono) {
        DSP_LOGE("nativeDspCreate: vizMono allocation failed");
        free(ctx->bandMagnitudes);
        free(ctx->vizDelayBuf);
        free(ctx);
        return 0L;
    }

    /** Initialize all EQ bands to flat (identity coefficients). */
    for (int b = 0; b < kDspMaxEqBands; ++b) {
        ctx->eqCoeffs[b] = identityBiquad();
        ctx->eqTargetCoeffs[b] = identityBiquad();
    }
    ctx->eqEnabled = true;
    ctx->eqFlat = true;
    ctx->eqActiveBands = kDspEqBandCount;
    ctx->eqProcessBands = kDspEqBandCount;
    for (int b = 0; b < kDspMaxEqBands; ++b) ctx->eqChannel[b] = kPeqChannelBoth;
    new (&ctx->eqSeq) std::atomic<uint32_t>(0u);
    new (&ctx->effectsDirty) std::atomic<uint32_t>(0u);
    ctx->eqSeqApplied = 0u;
    pthread_mutex_init(&ctx->eqWriteLock, nullptr);
    eqParamsFlat(ctx->eqPending);
    ctx->eqRunning = ctx->bassRunning = ctx->trebleRunning = false;

    /** Crossfeed starts off at a moderate level. */
    ctx->crossfeedEnabled = false;
    ctx->crossfeedMix = 0.f;
    ctx->crossfeedGain = 0.3f;
    ctx->crossfeedNorm = 1.0f / 1.3f;
    updateCrossfeed(ctx);

    /** Meters start empty. */
    ctx->meterPeakIn = 0.f;
    ctx->meterPeakPreLimit = 0.f;
    ctx->meterPeakOut = 0.f;
    ctx->meterClipped = 0.f;
    ctx->meterLimiterMin = 1.f;

    /** Output stages: mono, limiter and dither all start off. */
    ctx->monoOutput = false;
    ctx->swapChannels = false;
    ctx->swapMix = 0.f;
    ctx->limiterReleaseSec = kLimiterReleaseSec;
    ctx->monoMix = 0.f;
    ctx->limiterEnabled = false;
    ctx->limiterReleasing = false;
    ctx->limiterCeiling = kDspLimiterDefaultCeiling;
    ctx->limiterGain = 1.0f;
    updateLimiterRelease(ctx);
    limiterReset(ctx);
    ctx->ditherBits = 0;
    new (&ctx->ditherer) madmax_dither::Ditherer();
    ctx->ditherType = kDitherTriangular;
    resetDitherHistory(ctx);

    ctx->bassCoeffs = identityBiquad();
    ctx->bassTargetCoeffs = identityBiquad();
    ctx->bassFlat = true;
    ctx->trebleCoeffs = identityBiquad();
    ctx->trebleTargetCoeffs = identityBiquad();
    ctx->trebleFlat = true;

    /** Neutral stereo width (width = 1.0 → direct = 1.0, cross = 0.0). */
    ctx->directGain = 1.0f;
    ctx->crossGain = 0.0f;

    /** Centre balance: both channels unchanged. */
    ctx->leftGain = 1.0f;
    ctx->rightGain = 1.0f;
    new (&ctx->balanceTargetLeft) std::atomic<float>(1.0f);
    new (&ctx->balanceTargetRight) std::atomic<float>(1.0f);

    /** Saturation off. */
    ctx->satDrive = 0.0f;
    ctx->satCompensation = 1.0f;

    /**
     * Reverb: allocate all delay-line buffers and configure default parameters.
     * Default: wet = 0 (bypassed), decay = 0.5, damp = 0.3 (moderately bright), size = 0.5.
     */
    for (int i = 0; i < kReverbCombCount; ++i) {
        ctx->reverbL.comb[i].buf = static_cast<float *>(calloc(kReverbMaxDelayLen, sizeof(float)));
        ctx->reverbR.comb[i].buf = static_cast<float *>(calloc(kReverbMaxDelayLen, sizeof(float)));
    }
    for (int i = 0; i < kReverbAllpassCount; ++i) {
        ctx->reverbL.allpass[i].buf = static_cast<float *>(calloc(kReverbMaxDelayLen,
                                                                  sizeof(float)));
        ctx->reverbR.allpass[i].buf = static_cast<float *>(calloc(kReverbMaxDelayLen,
                                                                  sizeof(float)));
    }
    ctx->reverbWet = 0.0f;
    ctx->reverbDry = 1.0f;
    ctx->reverbEnabled = false;
    ctx->reverbDecayParam = 0.5f;
    ctx->reverbDampParam = 0.3f;
    ctx->reverbSizeParam = 0.5f;
    initReverb(ctx);

    /**
     * Sound effects: all off. calloc leaves BiquadCoeffs at all-zero (b0 = 0, which would
     * mute), so every coefficient set is explicitly started at identity before the update
     * helpers compute the real targets.
     */
    ctx->bassEnhLpCoeffs = ctx->bassEnhLpTarget = identityBiquad();
    ctx->bassEnhHpCoeffs = ctx->bassEnhHpTarget = identityBiquad();
    ctx->bassEnhBpLpCoeffs = ctx->bassEnhBpLpTarget = identityBiquad();
    ctx->bassEnhShelfCoeffs = ctx->bassEnhShelfTarget = identityBiquad();
    ctx->loudLowCoeffs = ctx->loudLowTarget = identityBiquad();
    ctx->loudHighCoeffs = ctx->loudHighTarget = identityBiquad();
    ctx->clarityHpCoeffs = identityBiquad();
    ctx->clarityHarmHpCoeffs = identityBiquad();
    ctx->spatialAmbHpCoeffs = identityBiquad();

    ctx->bassEnhEnabled = false;
    ctx->bassEnhAmount = 0.5f;
    ctx->bassEnhCutoffHz = 85.f;
    ctx->loudnessEnabled = false;
    ctx->loudnessLevel = 60.f;
    ctx->clarityEnabled = false;
    ctx->clarityAmount = 0.4f;
    ctx->spatialEnabled = false;
    ctx->spatialAmount = 0.5f;
    ctx->spatialRoomParam = 0.4f;
    ctx->levelerEnabled = false;
    ctx->levelerAmount = 0.5f;
    ctx->levelerTargetDb = -18.f;
    ctx->levelerInputGain = 1.f;

    ctx->mbBassCoeffs = ctx->mbBassTarget = identityBiquad();
    ctx->mbKickBpCoeffs = identityBiquad();
    ctx->mbSnapHpCoeffs = identityBiquad();
    ctx->mbHarmonySideCoeffs = ctx->mbHarmonySideTarget = identityBiquad();
    ctx->mbHarmonyMidCoeffs = ctx->mbHarmonyMidTarget = identityBiquad();
    ctx->mbMelodyMidCoeffs = ctx->mbMelodyMidTarget = identityBiquad();
    ctx->mbEnabled = false;
    ctx->mbBeatDb = ctx->mbBassDb = ctx->mbHarmonyDb = ctx->mbMelodyDb = 0.f;
    ctx->mbBeatAmount = ctx->mbBeatAmountCur = 0.f;

    ctx->spatialBufL = static_cast<float *>(calloc(kSpatialBufSize, sizeof(float)));
    ctx->spatialBufR = static_cast<float *>(calloc(kSpatialBufSize, sizeof(float)));
    ctx->spatialSurL = static_cast<float *>(calloc(kSpatialBufSize, sizeof(float)));
    ctx->spatialSurR = static_cast<float *>(calloc(kSpatialBufSize, sizeof(float)));
    if (!ctx->spatialBufL || !ctx->spatialBufR || !ctx->spatialSurL || !ctx->spatialSurR) {
        DSP_LOGE("nativeDspCreate: spatial buffer allocation failed — Spatial Audio disabled");
        /** Non-fatal: the hot path skips the spatial stage when any buffer is null. */
    }

    updateAllEffects(ctx);
    resetEffectsState(ctx);

    clearAllBiquadState(ctx);

    DSP_LOGI("DspContext created — sampleRate=%d, channels=%d, fftSize=%d",
             ctx->sampleRate, ctx->channelCount, fft->size);
    return reinterpret_cast<jlong>(ctx);
}

/**
 * Recomputes all biquad coefficients and resets filter states when the audio
 * format changes. Must be called before the first [nativeDspProcessAudio] call
 * after a sample-rate or channel-count transition.
 *
 * @param env          JNI environment pointer.
 * @param thiz         Calling Java/Kotlin object (unused).
 * @param handle       Opaque pointer returned by [nativeDspCreate].
 * @param sampleRate   New sample rate in Hz.
 * @param channelCount New channel count (1 or 2).
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspConfigure(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jint sampleRate, jint channelCount) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    ctx->sampleRate = static_cast<int>(sampleRate);
    ctx->channelCount = static_cast<int>(channelCount);

    /** Reset every band to flat; the Kotlin layer pushes the real gains again right after. */
    for (int b = 0; b < kDspMaxEqBands; ++b) {
        ctx->eqCoeffs[b] = identityBiquad();
        ctx->eqTargetCoeffs[b] = identityBiquad();
    }
    // Settings built for the old rate must not be taken; the player pushes them again.
    eqWriteBegin(ctx);
    eqParamsFlat(ctx->eqPending);
    eqWriteEnd(ctx);
    limiterReset(ctx);
    ctx->eqRunning = ctx->bassRunning = ctx->trebleRunning = false;
    ctx->crossfeedMix = crossfeedTarget(ctx);
    ctx->monoMix = ctx->monoOutput ? 1.f : 0.f;
    ctx->swapMix = ctx->swapChannels ? 1.f : 0.f;
    updateLimiterRelease(ctx);
    updateCrossfeed(ctx);
    const BiquadCoeffs bass = computeLowShelf(bassShelfHzFor(ctx), 0.f, ctx->sampleRate);
    ctx->bassCoeffs = bass;
    ctx->bassTargetCoeffs = bass;
    const BiquadCoeffs treble = computeHighShelf(trebleShelfHzFor(ctx), 0.f, ctx->sampleRate);
    ctx->trebleCoeffs = treble;
    ctx->trebleTargetCoeffs = treble;
    ctx->eqFlat = ctx->bassFlat = ctx->trebleFlat = true;
    ctx->eqActiveBands = kDspEqBandCount;

    clearAllBiquadState(ctx);
    ctx->vizBufPos = 0;

    /**
     * Clear the pre-delay ring buffer and reset the write cursor so stale samples
     * from the old sample rate cannot bleed into the new visualizer timeline.
     * Then recompute [outputLatencySamples] in case the sample rate has changed —
     * the latency in milliseconds stays the same but the sample count differs.
     */
    if (ctx->vizDelayBuf) {
        memset(ctx->vizDelayBuf, 0, kVizDelayBufSamples * sizeof(float));
    }
    ctx->vizDelayWritePos = 0;
    if (ctx->outputLatencyMs > 0) {
        const int newDelaySamples = static_cast<int>(
                static_cast<float>(ctx->outputLatencyMs) * static_cast<float>(ctx->sampleRate) /
                1000.f);
        const int maxDelay = kVizDelayBufSamples - (ctx->fftCtx ? ctx->fftCtx->size : 0) - 1;
        ctx->outputLatencySamples = (newDelaySamples > maxDelay && maxDelay > 0)
                                    ? maxDelay : newDelaySamples;
    }

    /**
     * Recompute reverb delay-line lengths and coefficients for the new sample rate,
     * then clear all ring buffers to guarantee a silence start at the new rate.
     */
    initReverb(ctx);

    /** Rebuild every sound effect for the new rate and start them from silence. */
    updateAllEffects(ctx);
    resetEffectsState(ctx);

    DSP_LOGI("DspContext reconfigured — sampleRate=%d, channels=%d",
             ctx->sampleRate, ctx->channelCount);
}

/**
 * Updates all 10 peaking EQ band gains and the bass/treble shelf gains atomically,
 * then recomputes all affected biquad coefficients.
 *
 * Passing 0 dB for a band causes that band to take the fast identity-coefficient path
 * in [applyBiquadStereo], skipping all arithmetic for that stage.
 *
 * @param env        JNI environment pointer.
 * @param thiz       Calling Java/Kotlin object (unused).
 * @param handle     Opaque pointer returned by [nativeDspCreate].
 * @param bandGains  Float array of exactly 10 dB gain values (index 0 = 31 Hz band).
 * @param bassDb     Bass low-shelf gain in dB.
 * @param trebleDb   Treble high-shelf gain in dB.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetEqBands(
        JNIEnv *env, jobject /*thiz*/,
        jlong handle, jfloatArray bandGains, jfloat bassDb, jfloat trebleDb) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    if (env->GetArrayLength(bandGains) < kDspEqBandCount) return;
    float gains[kDspEqBandCount];
    env->GetFloatArrayRegion(bandGains, 0, kDspEqBandCount, gains);

    eqWriteBegin(ctx);
    DspEqParams &p = ctx->eqPending;
    bool anyActive = false;
    for (int b = 0; b < kDspEqBandCount; ++b) {
        const float db = gains[b];
        p.target[b] = computePeakingEq(kDspEqCenterHz[b], db, ctx->sampleRate);
        if (fabsf(db) >= kDspFlatThresholdDb && !isNearIdentity(p.target[b])) anyActive = true;
    }
    /* Flatten any extra parametric bands left over from a previous setPeqBands call. */
    for (int b = kDspEqBandCount; b < kDspMaxEqBands; ++b) {
        p.target[b] = identityBiquad();
    }
    /* Graphic bands always filter both channels. */
    for (int b = 0; b < kDspMaxEqBands; ++b) {
        p.channel[b] = kPeqChannelBoth;
    }
    p.activeBands = kDspEqBandCount;
    p.flat = !anyActive;

    p.bassTarget = computeLowShelf(bassShelfHzFor(ctx), static_cast<float>(bassDb),
                                   ctx->sampleRate, ctx->bassShelfQ);
    p.bassFlat = fabsf(static_cast<float>(bassDb)) < kDspFlatThresholdDb;
    p.trebleTarget = computeHighShelf(trebleShelfHzFor(ctx), static_cast<float>(trebleDb),
                                      ctx->sampleRate, ctx->trebleShelfQ);
    p.trebleFlat = fabsf(static_cast<float>(trebleDb)) < kDspFlatThresholdDb;
    eqWriteEnd(ctx);
}

/**
 * Enables or disables the 10-band peaking EQ stage only.
 *
 * The bass low-shelf and treble high-shelf filters are NOT affected by this toggle —
 * they continue to process audio independently whenever their gain deviates from flat.
 * Disabling the EQ skips only the 10 peaking bands, saving CPU time on the hot path.
 *
 * @param env     JNI environment pointer.
 * @param thiz    Calling Java/Kotlin object (unused).
 * @param handle  Opaque pointer returned by [nativeDspCreate].
 * @param enabled True to activate the 10-band EQ stage; false to bypass only the EQ bands.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetEqEnabled(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jboolean enabled) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->eqEnabled = (enabled == JNI_TRUE);
}

/**
 * Updates the bass and treble shelf gains independently from the 10-band EQ.
 *
 * This function recomputes the low-shelf and high-shelf biquad coefficients without
 * touching the 10-band peaking EQ coefficients. Call this whenever the bass or treble
 * knob changes so that these shelves remain active regardless of the EQ enable toggle.
 *
 * @param env      JNI environment pointer.
 * @param thiz     Calling Java/Kotlin object (unused).
 * @param handle   Opaque pointer returned by [nativeDspCreate].
 * @param bassDb   Bass low-shelf gain in dB; range [-12, +12].
 * @param trebleDb Treble high-shelf gain in dB; range [-12, +12].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetBassAndTreble(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jfloat bassDb, jfloat trebleDb) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    eqWriteBegin(ctx);
    DspEqParams &p = ctx->eqPending;
    p.bassTarget = computeLowShelf(bassShelfHzFor(ctx), static_cast<float>(bassDb),
                                   ctx->sampleRate, ctx->bassShelfQ);
    p.bassFlat = fabsf(static_cast<float>(bassDb)) < kDspFlatThresholdDb;
    p.trebleTarget = computeHighShelf(trebleShelfHzFor(ctx), static_cast<float>(trebleDb),
                                      ctx->sampleRate, ctx->trebleShelfQ);
    p.trebleFlat = fabsf(static_cast<float>(trebleDb)) < kDspFlatThresholdDb;
    eqWriteEnd(ctx);
}

/**
 * Sets the Q of the bass and treble shelves (0.707 = classic RBJ S = 1). Only stores them: the
 * caller pushes the gains again with [nativeDspSetBassAndTreble] to recompute the shelves.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetToneQ(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jfloat bassQ, jfloat trebleQ) {
    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->bassShelfQ = fminf(fmaxf(static_cast<float>(bassQ), 0.3f), 4.f);
    ctx->trebleShelfQ = fminf(fmaxf(static_cast<float>(trebleQ), 0.3f), 4.f);
}

/**
 * Sets the bass and treble shelf corner frequencies (Poweramp's Tone frequency settings).
 * Only stores them: the caller pushes the gains again with [nativeDspSetBassAndTreble] so the
 * coefficients are recomputed at the new frequencies.
 *
 * @param bassHz   Bass shelf frequency in Hz, clamped to [20, 1000].
 * @param trebleHz Treble shelf frequency in Hz, clamped to [1000, 16000].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetToneFrequencies(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jfloat bassHz, jfloat trebleHz) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->bassShelfHz = fminf(fmaxf(static_cast<float>(bassHz), 20.f), 1000.f);
    ctx->trebleShelfHz = fminf(fmaxf(static_cast<float>(trebleHz), 1000.f), 16000.f);
}

/**
 * Applies a fully parametric EQ configuration where each band has its own user-defined
 * center frequency and Q factor, replacing the fixed-frequency ISO-band setup from
 * [nativeDspSetEqBands]. This is what makes the parametric EQ different from the graphic
 * one — the user gets surgical control over each filter rather than just its gain.
 *
 * The same [DspContext::eqCoeffs] array is reused, so switching between graphic and
 * parametric mode is simply a matter of calling one function or the other. The band
 * count is limited to [kDspMaxEqBands] (64); any extra entries in the arrays are ignored.
 *
 * @param env      JNI environment pointer.
 * @param thiz     Calling Java/Kotlin object (unused).
 * @param handle   Opaque pointer returned by [nativeDspCreate].
 * @param gains    Float array of per-band gain values in dB.
 * @param freqs    Float array of per-band center frequencies in Hz.
 * @param qValues  Float array of per-band Q (resonance) factors.
 * @param count    Number of active bands (length of all three arrays).
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetPeqBands(
        JNIEnv *env, jobject /*thiz*/,
        jlong handle, jfloatArray gains, jfloatArray freqs, jfloatArray qValues, jintArray types,
        jint count) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    int bandCount = (count < kDspMaxEqBands) ? count : kDspMaxEqBands;
    if (bandCount < 0) bandCount = 0;
    if (env->GetArrayLength(gains) < bandCount || env->GetArrayLength(freqs) < bandCount ||
        env->GetArrayLength(qValues) < bandCount || env->GetArrayLength(types) < bandCount) {
        return;
    }
    float gBuf[kDspMaxEqBands], fBuf[kDspMaxEqBands], qBuf[kDspMaxEqBands];
    jint tBuf[kDspMaxEqBands];
    env->GetFloatArrayRegion(gains, 0, bandCount, gBuf);
    env->GetFloatArrayRegion(freqs, 0, bandCount, fBuf);
    env->GetFloatArrayRegion(qValues, 0, bandCount, qBuf);
    env->GetIntArrayRegion(types, 0, bandCount, tBuf);

    eqWriteBegin(ctx);
    DspEqParams &p = ctx->eqPending;
    bool anyActive = false;
    for (int b = 0; b < bandCount; ++b) {
        const int packed = tBuf[b];
        const int type = packed & kPeqTypeMask;
        const int channel = (packed >> kPeqChannelShift) & 0x3;
        p.target[b] = computePeakingEqWithQ(fBuf[b], gBuf[b], qBuf[b], ctx->sampleRate, type);
        p.channel[b] = (channel <= kPeqChannelRight) ? channel : kPeqChannelBoth;
        // A band the Nyquist guard left flat does nothing, so it doesn't count as active.
        if (!isNearIdentity(p.target[b])) anyActive = true;
    }
    /* Silence any bands beyond the supplied count so stale graphic-EQ coefficients
       from a previous setEqBands call don't bleed through. */
    for (int b = bandCount; b < kDspMaxEqBands; ++b) {
        p.target[b] = identityBiquad();
        p.channel[b] = kPeqChannelBoth;
    }
    p.activeBands = bandCount;
    p.flat = !anyActive;
    eqWriteEnd(ctx);
}

/**
 * Updates the stereo widening M/S matrix coefficients from a width value.
 *
 * Width mapping:
 *   0.0 → full mono   (directGain = 0.5, crossGain =  0.5)
 *   1.0 → natural     (directGain = 1.0, crossGain =  0.0)
 *   2.0 → max wide    (directGain = 1.5, crossGain = -0.5)
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling Java/Kotlin object (unused).
 * @param handle Opaque pointer returned by [nativeDspCreate].
 * @param width  Stereo width in [0.0, 2.0].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetStereoWidth(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jfloat width) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    const float w = fmaxf(0.f, fminf(2.f, static_cast<float>(width)));
    const float mid = 0.5f;
    const float side = 0.5f * w;
    ctx->directGain = mid + side;
    ctx->crossGain = mid - side;
}

/**
 * Sets the left/right balance (law shared with core BalanceLaw.kt):
 *   pan 0      → left 1.0, right 1.0 (unchanged)
 *   pan p > 0  → left 1 − p, right 1.0
 *   pan p < 0  → left 1.0, right 1 + p
 * Only the far channel is lowered; the near one is never raised. The audio thread glides to
 * the new gains over 20 ms.
 *
 * This replaced a constant-power law (cos/sin of (pan + 1)·π/4), which gave 0.707 (−3 dB) on
 * both channels at centre, so all stereo playback was 3 dB quieter with the balance untouched.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling Java/Kotlin object (unused).
 * @param handle Opaque pointer returned by [nativeDspCreate].
 * @param pan    Pan value in [-1.0, 1.0]. 0.0 = centre (unity gain on both channels).
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetBalance(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jfloat pan) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    const float p = fmaxf(-1.f, fminf(1.f, static_cast<float>(pan)));
    ctx->balanceTargetLeft.store(p > 0.f ? 1.f - p : 1.f, std::memory_order_relaxed);
    ctx->balanceTargetRight.store(p < 0.f ? 1.f + p : 1.f, std::memory_order_relaxed);
}

/**
 * Updates the tape saturation drive and pre-computes the compensation factor.
 *
 * Setting [drive] to 0 effectively bypasses the saturation stage (the hot path
 * checks for [kSatDriveEpsilon] and skips the entire stage if inactive).
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling Java/Kotlin object (unused).
 * @param handle Opaque pointer returned by [nativeDspCreate].
 * @param drive  Saturation drive in [0.0, 4.0].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetSaturation(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jfloat drive) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    const float d = fmaxf(0.f, fminf(4.f, static_cast<float>(drive)));
    ctx->satDrive = d;
    ctx->satCompensation = (d > kSatDriveEpsilon) ? (1.f + d) / d : 1.f;
}

/** One 64-bit biquad step (transposed direct form II), on a double sample. */
static inline double biquadF64(double x, const BiquadCoeffs &c, BiquadState &st) {
    const double y = c.b0 * x + st.w1;
    st.w1 = c.b1 * x - c.a1 * y + st.w2;
    st.w2 = c.b2 * x - c.a2 * y;
    return y;
}

/** A biquad over interleaved stereo doubles; NEON two-lane on arm64. */
static void applyBiquadStereoF64(double *__restrict buf, int frames, const BiquadCoeffs &c,
                                 BiquadState &stL, BiquadState &stR) {
#if defined(__aarch64__)
    float64x2_t vW1 = {stL.w1, stR.w1};
    float64x2_t vW2 = {stL.w2, stR.w2};
    const float64x2_t vB0 = vdupq_n_f64(c.b0);
    const float64x2_t vB1 = vdupq_n_f64(c.b1);
    const float64x2_t vB2 = vdupq_n_f64(c.b2);
    const float64x2_t vA1 = vdupq_n_f64(c.a1);
    const float64x2_t vA2 = vdupq_n_f64(c.a2);
    for (int i = 0; i < frames; ++i) {
        const float64x2_t x = vld1q_f64(buf + 2 * i);
        const float64x2_t y = vfmaq_f64(vW1, vB0, x);
        vW1 = vfmsq_f64(vfmaq_f64(vW2, vB1, x), vA1, y);
        vW2 = vfmsq_f64(vmulq_f64(vB2, x), vA2, y);
        vst1q_f64(buf + 2 * i, y);
    }
    stL.w1 = vgetq_lane_f64(vW1, 0);
    stR.w1 = vgetq_lane_f64(vW1, 1);
    stL.w2 = vgetq_lane_f64(vW2, 0);
    stR.w2 = vgetq_lane_f64(vW2, 1);
#else
    for (int i = 0; i < frames; ++i) {
        buf[2 * i] = biquadF64(buf[2 * i], c, stL);
        buf[2 * i + 1] = biquadF64(buf[2 * i + 1], c, stR);
    }
#endif
}

/**
 * Float64 mode for the EQ and tone stages. The float path already computes each biquad in
 * double, but stores the result back as float after every band, so a long cascade (up to 64
 * parametric bands plus two shelves) rounds to 24-bit precision up to 66 times. Here the block
 * is widened to double once, runs through every band and both shelves in double, and is
 * narrowed once at the end. Works in chunks of kF64ChunkFrames through a buffer in the context
 * (no allocation). The filter state is the same as the float path's, so switching is seamless.
 */
static void runEqToneFloat64(DspContext *ctx, float *buf, int numFrames, int ch, int eqBands,
                             bool bass, bool treble) {
    double *d = ctx->f64Buf;
    for (int start = 0; start < numFrames; start += kF64ChunkFrames) {
        const int frames = (numFrames - start < kF64ChunkFrames) ? numFrames - start : kF64ChunkFrames;
        float *fb = buf + start * ch;
        const int n = frames * ch;
        for (int i = 0; i < n; ++i) d[i] = static_cast<double>(fb[i]);

        if (ch == 2) {
            for (int b = 0; b < eqBands; ++b) {
                const int bandChannel = ctx->eqChannel[b];
                if (bandChannel == kPeqChannelBoth) {
                    applyBiquadStereoF64(d, frames, ctx->eqCoeffs[b], ctx->eqState[0][b], ctx->eqState[1][b]);
                } else {
                    const int offset = (bandChannel == kPeqChannelLeft) ? 0 : 1;
                    BiquadState &st = ctx->eqState[offset][b];
                    const BiquadCoeffs &c = ctx->eqCoeffs[b];
                    for (int i = 0; i < frames; ++i) d[2 * i + offset] = biquadF64(d[2 * i + offset], c, st);
                }
            }
            if (bass) applyBiquadStereoF64(d, frames, ctx->bassCoeffs, ctx->bassState[0], ctx->bassState[1]);
            if (treble) applyBiquadStereoF64(d, frames, ctx->trebleCoeffs, ctx->trebleState[0], ctx->trebleState[1]);
        } else {
            // Mono (and the float path's treatment of anything wider): one state, all samples.
            for (int b = 0; b < eqBands; ++b) {
                for (int i = 0; i < n; ++i) d[i] = biquadF64(d[i], ctx->eqCoeffs[b], ctx->eqState[0][b]);
            }
            if (bass) for (int i = 0; i < n; ++i) d[i] = biquadF64(d[i], ctx->bassCoeffs, ctx->bassState[0]);
            if (treble) for (int i = 0; i < n; ++i) d[i] = biquadF64(d[i], ctx->trebleCoeffs, ctx->trebleState[0]);
        }

        for (int i = 0; i < n; ++i) fb[i] = static_cast<float>(d[i]);
    }
}

/**
 * Copies the EQ and tone settings the settings threads published into the live targets, if
 * a complete new set is there. Never waits: a set being written right now is taken next block.
 */
static void takeEqParams(DspContext *ctx) {
    const uint32_t seq = ctx->eqSeq.load(std::memory_order_acquire);
    if (seq == ctx->eqSeqApplied || (seq & 1u) != 0u) return;
    memcpy(&ctx->eqScratch, &ctx->eqPending, sizeof(DspEqParams));
    std::atomic_thread_fence(std::memory_order_acquire);
    if (ctx->eqSeq.load(std::memory_order_relaxed) != seq) return;
    const DspEqParams &p = ctx->eqScratch;
    for (int b = 0; b < kDspMaxEqBands; ++b) {
        ctx->eqTargetCoeffs[b] = p.target[b];
        ctx->eqChannel[b] = p.channel[b];
    }
    ctx->eqActiveBands = p.activeBands;
    ctx->eqFlat = p.flat;
    ctx->bassTargetCoeffs = p.bassTarget;
    ctx->trebleTargetCoeffs = p.trebleTarget;
    ctx->bassFlat = p.bassFlat;
    ctx->trebleFlat = p.trebleFlat;
    ctx->eqSeqApplied = seq;
}

/** Rebuilds effect filters whose settings changed, on the audio thread (see effectsDirty). */
static void takeEffectChanges(DspContext *ctx) {
    const uint32_t dirty = ctx->effectsDirty.exchange(0u, std::memory_order_acq_rel);
    if (dirty == 0u) return;
    if (dirty & kEffectDirtyBass) updateBassEnhance(ctx);
    if (dirty & kEffectDirtyLoudness) updateLoudness(ctx);
    if (dirty & kEffectDirtySpatial) updateSpatial(ctx);
    if (dirty & kEffectDirtyMusicalBalance) updateMusicalBalance(ctx);
}

/** Everything before the limiter: EQ, tone, stereo stages, effects, reverb, crossfeed, mono. */
static void processMain(DspContext *ctx, float *buf, int totalSamples) {
    takeEffectChanges(ctx);
    const int ch = ctx->channelCount;
    const int numFrames = totalSamples / ch;

    /**
     * Snapshot volatile parameters once at the top of the callback to ensure a
     * consistent view across all processing stages without repeated barrier reads.
     */
    takeEqParams(ctx);
    const bool eqEn = ctx->eqEnabled;
    const bool eqFlat = ctx->eqFlat;
    const bool bassFlat = ctx->bassFlat;
    const bool trebleFlat = ctx->trebleFlat;
    const float direct = ctx->directGain;
    const float cross = ctx->crossGain;
    const float satDrive = ctx->satDrive;
    const float satComp = ctx->satCompensation;
    const bool reverbActive = ctx->reverbEnabled;

    /* Meters: input level (after the Kotlin-side preamp) before any processing. */
    {
        const float in = peakOf(buf, totalSamples);
        if (in > ctx->meterPeakIn) ctx->meterPeakIn = in;
    }

    /**
     * Coefficient smoothing — runs once per buffer callback before any audio is processed.
     *
     * Instead of snapping to new EQ/bass/treble values instantly (which can cause a faint
     * crackling sound when the user drags a node quickly), we nudge the active coefficients
     * a fixed fraction of the way toward the target values. After a few callbacks the active
     * and target values are indistinguishable, but the transition is completely click-free.
     *
     * The smoothing constant [kCoeffSmoothAlpha] controls how fast the convergence happens.
     * 0.3 means each callback closes 30 % of the remaining gap, which settles in about
     * 10 callbacks (~100 ms at typical buffer sizes) — imperceptible to the human ear.
     */
    for (int b = 0; b < kDspMaxEqBands; ++b) {
        BiquadCoeffs &a = ctx->eqCoeffs[b];
        const BiquadCoeffs &t = ctx->eqTargetCoeffs[b];
        a.b0 += kCoeffSmoothAlpha * (t.b0 - a.b0);
        a.b1 += kCoeffSmoothAlpha * (t.b1 - a.b1);
        a.b2 += kCoeffSmoothAlpha * (t.b2 - a.b2);
        a.a1 += kCoeffSmoothAlpha * (t.a1 - a.a1);
        a.a2 += kCoeffSmoothAlpha * (t.a2 - a.a2);
    }
    {
        BiquadCoeffs &a = ctx->bassCoeffs;
        const BiquadCoeffs &t = ctx->bassTargetCoeffs;
        a.b0 += kCoeffSmoothAlpha * (t.b0 - a.b0);
        a.b1 += kCoeffSmoothAlpha * (t.b1 - a.b1);
        a.b2 += kCoeffSmoothAlpha * (t.b2 - a.b2);
        a.a1 += kCoeffSmoothAlpha * (t.a1 - a.a1);
        a.a2 += kCoeffSmoothAlpha * (t.a2 - a.a2);
    }
    {
        BiquadCoeffs &a = ctx->trebleCoeffs;
        const BiquadCoeffs &t = ctx->trebleTargetCoeffs;
        a.b0 += kCoeffSmoothAlpha * (t.b0 - a.b0);
        a.b1 += kCoeffSmoothAlpha * (t.b1 - a.b1);
        a.b2 += kCoeffSmoothAlpha * (t.b2 - a.b2);
        a.a1 += kCoeffSmoothAlpha * (t.a1 - a.a1);
        a.a2 += kCoeffSmoothAlpha * (t.a2 - a.a2);
    }
    /* Sound-effect filters whose settings can change live (cutoff, strength, level). */
    smoothBiquad(ctx->bassEnhLpCoeffs, ctx->bassEnhLpTarget);
    smoothBiquad(ctx->bassEnhHpCoeffs, ctx->bassEnhHpTarget);
    smoothBiquad(ctx->bassEnhBpLpCoeffs, ctx->bassEnhBpLpTarget);
    smoothBiquad(ctx->bassEnhShelfCoeffs, ctx->bassEnhShelfTarget);
    smoothBiquad(ctx->loudLowCoeffs, ctx->loudLowTarget);
    smoothBiquad(ctx->loudHighCoeffs, ctx->loudHighTarget);
    smoothBiquad(ctx->mbBassCoeffs, ctx->mbBassTarget);
    smoothBiquad(ctx->mbHarmonySideCoeffs, ctx->mbHarmonySideTarget);
    smoothBiquad(ctx->mbHarmonyMidCoeffs, ctx->mbHarmonyMidTarget);
    smoothBiquad(ctx->mbMelodyMidCoeffs, ctx->mbMelodyMidTarget);

    /**
     * Stage 1: 10-Band peaking EQ.
     * Skipped entirely when the EQ is disabled or all bands are flat.
     * Bass and treble shelves are processed independently in Stage 2 below,
     * and are NOT affected by the [eqEnabled] toggle.
     */
    /*
     * Shrink the processed band count once bands that were removed have faded to identity.
     * Until then they keep running so removing a band never clicks.
     */
    /* Only the audio thread writes eqProcessBands; setters only change eqActiveBands. */
    const int activeBands = ctx->eqActiveBands;
    int eqBands = ctx->eqProcessBands;
    if (eqBands < activeBands) eqBands = activeBands;
    while (eqBands > activeBands && isNearIdentity(ctx->eqCoeffs[eqBands - 1])) {
        eqBands--;
    }
    ctx->eqProcessBands = eqBands;

    const bool eqRun = eqEn && !eqFlat;
    if (eqRun && !ctx->eqRunning) {
        // Starting again after being skipped: old filter memory would play as a burst.
        for (int c = 0; c < kDspMaxChannels; ++c)
            for (int b = 0; b < kDspMaxEqBands; ++b) ctx->eqState[c][b] = BiquadState{};
    }
    ctx->eqRunning = eqRun;
    if (!bassFlat && !ctx->bassRunning) {
        for (int c = 0; c < kDspMaxChannels; ++c) ctx->bassState[c] = BiquadState{};
    }
    ctx->bassRunning = !bassFlat;
    if (!trebleFlat && !ctx->trebleRunning) {
        for (int c = 0; c < kDspMaxChannels; ++c) ctx->trebleState[c] = BiquadState{};
    }
    ctx->trebleRunning = !trebleFlat;

    /*
     * Stage 2: bass low-shelf and treble high-shelf, after the EQ bands. They are independent
     * from the [eqEnabled] toggle; each is skipped when its gain is within kDspFlatThresholdDb
     * of 0 dB. Float64 mode runs bands and shelves as one 64-bit cascade (mono or stereo).
     */
    if (ctx->float64Eq && ch <= kDspMaxChannels && (eqRun || !bassFlat || !trebleFlat)) {
        /* Float64: the whole EQ and tone cascade in 64-bit, rounded to 32-bit once at the end. */
        runEqToneFloat64(ctx, buf, numFrames, ch, eqRun ? eqBands : 0, !bassFlat, !trebleFlat);
    } else {
        if (eqRun) {
            if (ch == 2) {
                for (int b = 0; b < eqBands; ++b) {
                    const int bandChannel = ctx->eqChannel[b];
                    if (bandChannel == kPeqChannelBoth) {
                        applyBiquadStereo(buf, numFrames,
                                          ctx->eqCoeffs[b],
                                          ctx->eqState[0][b],
                                          ctx->eqState[1][b]);
                    } else {
                        /* Left-only or right-only band: filter just that channel's samples. */
                        const int offset = (bandChannel == kPeqChannelLeft) ? 0 : 1;
                        BiquadState &st = ctx->eqState[offset][b];
                        const BiquadCoeffs &c = ctx->eqCoeffs[b];
                        for (int i = 0; i < numFrames; ++i) {
                            buf[2 * i + offset] = applyBiquadScalar(buf[2 * i + offset], c, st);
                        }
                    }
                }
            } else {
                for (int b = 0; b < eqBands; ++b) {
                    applyBiquadMono(buf, totalSamples,
                                    ctx->eqCoeffs[b],
                                    ctx->eqState[0][b]);
                }
            }
        }

        if (!bassFlat) {
            if (ch == 2) {
                applyBiquadStereo(buf, numFrames,
                                  ctx->bassCoeffs,
                                  ctx->bassState[0], ctx->bassState[1]);
            } else {
                applyBiquadMono(buf, totalSamples, ctx->bassCoeffs, ctx->bassState[0]);
            }
        }

        if (!trebleFlat) {
            if (ch == 2) {
                applyBiquadStereo(buf, numFrames,
                                  ctx->trebleCoeffs,
                                  ctx->trebleState[0], ctx->trebleState[1]);
            } else {
                applyBiquadMono(buf, totalSamples, ctx->trebleCoeffs, ctx->trebleState[0]);
            }
        }

    }

    /**
     * Stage 3: Stereo widening via M/S matrix.
     * Skipped when width is neutral (direct = 1, cross = 0) or stream is mono.
     */
    if (ch == 2 && (fabsf(direct - 1.0f) > kWidenEpsilon || fabsf(cross) > kWidenEpsilon)) {
        applyStereoWidening(buf, numFrames, direct, cross);
    }

    /**
     * Stage 4: Balance. Glides when the knob has moved; skipped at centre (both gains 1).
     */
    if (ch == 2) {
        const float targetL = ctx->balanceTargetLeft.load(std::memory_order_relaxed);
        const float targetR = ctx->balanceTargetRight.load(std::memory_order_relaxed);
        if (ctx->leftGain != targetL || ctx->rightGain != targetR) {
            applyBalanceGlide(buf, numFrames, ctx->leftGain, ctx->rightGain,
                              targetL, targetR, stageRampStep(ctx));
        } else if (fabsf(targetL - 1.0f) > kPanEpsilon || fabsf(targetR - 1.0f) > kPanEpsilon) {
            applyBalance(buf, numFrames, targetL, targetR);
        }
    }

    /**
     * Stage 5: Tape saturation.
     * Skipped when drive is below the epsilon threshold, saving the NEON loop overhead
     * for the very common "clean" playback scenario.
     */
    if (satDrive > kSatDriveEpsilon) {
        applySaturation(buf, totalSamples, satDrive, satComp);
    }

    /**
     * Stage 5a-5e: Sound effects, in order Bass Enhance -> Loudness -> Clarity ->
     * Spatial Audio -> Volume Leveler. Tone shaping comes first, then the spatial image,
     * and the leveler last so it evens out the final loudness. Every stage is skipped once
     * it is off and has finished fading out.
     */
    if (numFrames > 0) {
        if (ctx->bassEnhEnabled || ctx->bassEnhAmountCur > kEffectEpsilon
            || !isNearIdentity(ctx->bassEnhShelfCoeffs)) {
            applyBassEnhance(buf, numFrames, ch, ctx);
        }

        applyLoudness(buf, numFrames, ch, ctx);

        if (ctx->clarityEnabled || ctx->clarityAmountCur > kEffectEpsilon) {
            applyClarity(buf, numFrames, ch, ctx);
        }

        const bool spatialBuffersOk = ctx->spatialBufL && ctx->spatialBufR
                                      && ctx->spatialSurL && ctx->spatialSurR;
        const float spatialTarget = ctx->spatialEnabled ? ctx->spatialAmount : 0.f;
        if (ch == 2 && spatialBuffersOk
            && (spatialTarget > kEffectEpsilon || ctx->spatialAmountCur > kEffectEpsilon)) {
            applySpatial(buf, numFrames, ctx);
        } else {
            ctx->spatialRunning = false;
            ctx->spatialAmountCur = 0.f;
        }

        if (ctx->mbEnabled || fabsf(ctx->mbBeatAmountCur) > kEffectEpsilon
            || !isNearIdentity(ctx->mbBassCoeffs)
            || !isNearIdentity(ctx->mbHarmonySideCoeffs)
            || !isNearIdentity(ctx->mbHarmonyMidCoeffs)
            || !isNearIdentity(ctx->mbMelodyMidCoeffs)) {
            applyMusicalBalance(buf, numFrames, ch, ctx);
        }

        if (ctx->levelerEnabled || fabsf(ctx->levelerGainDb) > 0.01f) {
            applyLeveler(buf, numFrames, ch, ctx);
        } else {
            ctx->levelerGainDb = 0.f;
            ctx->levelerGainLin = 1.f;
            ctx->levelerMs = 0.0;
        }
    }

    /**
     * Stage 6: Freeverb-style stereo reverb.
     *
     * Applied AFTER all tone-shaping stages (EQ, bass/treble, saturation) so the reverb
     * adds pure spatial depth without altering the tonal character of the dry signal.
     * The reverb is also applied after stereo widening and balance so the spatial image is
     * correct before the room simulation layer is added.
     *
     * Skipped entirely when reverbWet is below kReverbWetEpsilon to save CPU on the
     * common "dry" playback scenario.
     */
    if (reverbActive) {
        if (ch == 2) {
            applyReverbStereo(buf, numFrames, ctx);
        } else {
            applyReverbMono(buf, totalSamples, ctx);
        }
    }

    /** Stage 6b: Headphone crossfeed (stereo only, skipped when mono output is on). */
    if (ch == 2 && (crossfeedTarget(ctx) > 0.f || ctx->crossfeedMix > 0.f)) {
        applyCrossfeed(buf, numFrames, ctx);
    }

    /** Stage 6c: Channel swap (stereo only), before mono so mono stays a plain sum. */
    if (ch == 2 && (ctx->swapChannels || ctx->swapMix > 0.f)) {
        applyChannelSwap(buf, numFrames, ctx);
    }

    /** Stage 7: Mono mix (stereo only). */
    if (ch == 2 && (ctx->monoOutput || ctx->monoMix > 0.f)) {
        applyMonoMix(buf, numFrames, ctx);
    }

    /* Meters: level after all effects, and how many samples would clip without the limiter. */
    {
        const float pre = peakOf(buf, totalSamples);
        if (pre > ctx->meterPeakPreLimit) ctx->meterPeakPreLimit = pre;
        if (pre > 1.0f) ctx->meterClipped += static_cast<float>(countOverFullScale(buf, totalSamples));
    }

}

/** The limiter onwards: limiter, dither, output meter and the visualizer feed. */
static void processFinish(DspContext *ctx, float *buf, int totalSamples) {
    const int ch = ctx->channelCount;
    const int numFrames = totalSamples / ch;
    /* Stage 8: look-ahead peak limiter. It always runs, so its short delay never comes and goes. */
    applyLimiter(buf, numFrames, ch, ctx);
    if ((ctx->limiterEnabled || ctx->limiterReleasing) && ctx->limiterGain < ctx->meterLimiterMin) {
        ctx->meterLimiterMin = ctx->limiterGain;
    }

    /** Stage 9: dither and quantize, only when the output will be 16- or 24-bit integers. */
    if (ctx->ditherBits == 16 || ctx->ditherBits == 24) {
        applyDither(buf, numFrames, ch, ctx);
    }

    {
        const float out = peakOf(buf, totalSamples);
        if (out > ctx->meterPeakOut) ctx->meterPeakOut = out;
    }

    /**
     * Stage 10: Visualizer handoff.
     * Accumulate mono downmix and trigger the FFT when the buffer is full.
     * This is the only stage that is not conditional — the visualizer always receives
     * the fully processed audio so the spectrum display reflects all active effects.
     */
    if (ctx->fftCtx && ctx->vizMono) {
        feedVisualizer(ctx, buf, numFrames);
    }

}

/**
 * Processes the first [length] samples of [pcmBuffer] in place. [stages] picks the part of the
 * chain: kDspStageMain (up to the limiter), kDspStageFinish (limiter onwards) or both, so the
 * player can run its own Night Mode compressor between them, before the limiter.
 *
 * The array is pinned with GetPrimitiveArrayCritical (no copy on ART); nothing inside the
 * critical region calls back into the JVM or waits on a lock.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspProcessAudio(
        JNIEnv *env, jobject /*thiz*/,
        jlong handle, jfloatArray pcmBuffer, jint length, jint stages) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx || ctx->channelCount <= 0) return;

    const int arrayLen = env->GetArrayLength(pcmBuffer);
    int totalSamples = (length < arrayLen) ? static_cast<int>(length) : arrayLen;
    totalSamples -= totalSamples % ctx->channelCount;
    if (totalSamples <= 0) return;

    auto *buf = static_cast<jfloat *>(env->GetPrimitiveArrayCritical(pcmBuffer, nullptr));
    if (!buf) return;
    if (stages & kDspStageMain) processMain(ctx, buf, totalSamples);
    if (stages & kDspStageFinish) processFinish(ctx, buf, totalSamples);
    env->ReleasePrimitiveArrayCritical(pcmBuffer, buf, 0);
}

/** Float64 mode for the EQ and tone cascade (see runEqToneFloat64). */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetFloat64(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle, jboolean enabled) {
    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->float64Eq = (enabled == JNI_TRUE);
}

/**
 * Clears every filter, effect and limiter memory, for when processing starts again after the
 * global DSP bypass. Must be called on the audio thread, between blocks.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspResetState(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    takeEqParams(ctx);
    for (int b = 0; b < kDspMaxEqBands; ++b) ctx->eqCoeffs[b] = ctx->eqTargetCoeffs[b];
    ctx->bassCoeffs = ctx->bassTargetCoeffs;
    ctx->trebleCoeffs = ctx->trebleTargetCoeffs;
    clearAllBiquadState(ctx);
    takeEffectChanges(ctx);
    resetEffectsState(ctx);
    initReverb(ctx);
    limiterReset(ctx);
    resetDitherHistory(ctx);
    ctx->eqRunning = ctx->bassRunning = ctx->trebleRunning = false;
    // A fresh start takes the balance as set, without gliding to it.
    ctx->leftGain = ctx->balanceTargetLeft.load(std::memory_order_relaxed);
    ctx->rightGain = ctx->balanceTargetRight.load(std::memory_order_relaxed);
}

/**
 * Copies the latest per-band RMS magnitudes into a caller-supplied [outBuffer].
 * Returns [JNI_TRUE] when a fresh FFT frame was available and the data was copied;
 * [JNI_FALSE] when no new frame has been produced since the last call.
 *
 * Calling this function clears the [DspContext::fftFrameReady] flag so that
 * subsequent calls return [JNI_FALSE] until the DSP engine produces a new frame.
 *
 * @param env       JNI environment pointer.
 * @param thiz      Calling Java/Kotlin object (unused).
 * @param handle    Opaque pointer returned by [nativeDspCreate].
 * @param outBuffer Pre-allocated FloatArray of at least [FFTContext::bandCount] elements.
 * @return [JNI_TRUE] if fresh data was copied, [JNI_FALSE] otherwise.
 */
JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspReadBandMagnitudes(
        JNIEnv *env, jobject /*thiz*/,
        jlong handle, jfloatArray outBuffer) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx || !ctx->fftFrameReady || !ctx->bandMagnitudes) return JNI_FALSE;

    const int bandCount = ctx->fftCtx ? ctx->fftCtx->bandCount : 0;
    if (bandCount <= 0) return JNI_FALSE;

    jfloat *out = env->GetFloatArrayElements(outBuffer, nullptr);
    memcpy(out, ctx->bandMagnitudes, bandCount * sizeof(float));
    env->ReleaseFloatArrayElements(outBuffer, out, 0);

    ctx->fftFrameReady = false;
    return JNI_TRUE;
}

/**
 * Frees all native resources owned by the given [DspContext].
 * The [FFTContext] pointed to by [DspContext::fftCtx] is NOT freed here — it is
 * owned by [VisualizerProcessor] and must be destroyed via [nativeDestroy] on
 * that class.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling Java/Kotlin object (unused).
 * @param handle Opaque pointer returned by [nativeDspCreate].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspDestroy(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    free(ctx->vizMono);
    free(ctx->bandMagnitudes);
    free(ctx->vizDelayBuf);

    /** Free all reverb delay-line ring buffers. */
    for (int i = 0; i < kReverbCombCount; ++i) {
        free(ctx->reverbL.comb[i].buf);
        free(ctx->reverbR.comb[i].buf);
    }
    for (int i = 0; i < kReverbAllpassCount; ++i) {
        free(ctx->reverbL.allpass[i].buf);
        free(ctx->reverbR.allpass[i].buf);
    }

    /** Free the Spatial Audio history buffers. */
    free(ctx->spatialBufL);
    free(ctx->spatialBufR);
    free(ctx->spatialSurL);
    free(ctx->spatialSurR);

    pthread_mutex_destroy(&ctx->eqWriteLock);
    free(ctx);

    DSP_LOGI("DspContext destroyed");
}

/**
 * Updates the output-latency pre-delay applied to the FFT visualizer input.
 *
 * The Kotlin layer should obtain the current hardware output latency from
 * [AudioTrack.getTimestamp] or [AudioManager.getOutputLatency] and forward it here.
 * The native engine converts the millisecond value to a sample count at the current
 * sample rate and stores it as [DspContext::outputLatencySamples]. Subsequent calls to
 * [feedVisualizer] will read from a position that many frames behind the write cursor in
 * the pre-delay ring buffer, aligning the spectrum display with audible output.
 *
 * A value of 0 disables the pre-delay entirely, bypassing the ring buffer and restoring
 * the original zero-latency visualizer behavior.
 *
 * The delay is clamped so the read cursor never overtakes the write cursor:
 *   maxDelay = kVizDelayBufSamples - FFT_size - 1
 *
 * @param env       JNI environment pointer.
 * @param thiz      Calling Java/Kotlin object (unused).
 * @param handle    Opaque pointer returned by [nativeDspCreate].
 * @param latencyMs Hardware audio output latency in milliseconds (>= 0).
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetOutputLatency(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jint latencyMs) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    const int ms = (latencyMs < 0) ? 0 : static_cast<int>(latencyMs);
    ctx->outputLatencyMs = ms;

    if (ms == 0) {
        ctx->outputLatencySamples = 0;
        DSP_LOGI("Output latency compensation disabled");
        return;
    }

    const int delaySamples = static_cast<int>(
            static_cast<float>(ms) * static_cast<float>(ctx->sampleRate) / 1000.f);
    const int fftSize = ctx->fftCtx ? ctx->fftCtx->size : 0;
    const int maxDelay = kVizDelayBufSamples - fftSize - 1;
    ctx->outputLatencySamples = (delaySamples > maxDelay && maxDelay > 0)
                                ? maxDelay : delaySamples;

    DSP_LOGI("Output latency set — %d ms = %d samples at %d Hz",
             ms, ctx->outputLatencySamples, ctx->sampleRate);
}

/**
 * Updates the reverb wet/dry mix, decay time, high-frequency damping, and room size.
 *
 * Each parameter is handled independently and without any memset:
 *
 *   mix change   — immediate: only reverbWet/Dry are updated. Zero-artifact.
 *   decay change — updateReverbCoeffs() only: adjusts feedback on live comb filters.
 *                  Old reverb tail transitions smoothly through the feedback path.
 *   damp change  — updateReverbCoeffs() only: adjusts the LP damping coefficient.
 *                  The filter-state dampState is preserved so the transition is smooth.
 *   size change  — updateReverbSize() + updateReverbCoeffs(): resizes delay lines and
 *                  guards write cursors. Old content in the buffers fades out naturally
 *                  via the feedback < 1 path. No memset, no stutter.
 *
 * This design is safe to call at UI refresh rates (e.g., 60 Hz from onProgressChanged)
 * without any audible stuttering or clicking during continuous knob dragging.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling Java/Kotlin object (unused).
 * @param handle Opaque pointer returned by [nativeDspCreate].
 * @param mix    Wet/dry mix in [0.0, 1.0]. 0 = dry only (bypass); 1 = fully wet.
 * @param decay  Decay time in [0.0, 1.0]. 0 = very short; 1 = very long hall.
 * @param damp   High-frequency damping in [0.0, 1.0]. 0 = bright tail; 1 = dark tail.
 * @param size   Room size in [0.0, 1.0]. 0 = small room; 1 = large hall.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetReverb(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jfloat mix, jfloat decay, jfloat damp, jfloat size) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;

    ctx->reverbWet = fmaxf(0.f, fminf(1.f, static_cast<float>(mix)));
    ctx->reverbDry = 1.0f - ctx->reverbWet;
    ctx->reverbEnabled = (ctx->reverbWet > kReverbWetEpsilon);

    const float newDecay = fmaxf(0.f, fminf(1.f, static_cast<float>(decay)));
    const float newDamp = fmaxf(0.f, fminf(1.f, static_cast<float>(damp)));
    const float newSize = fmaxf(0.f, fminf(1.f, static_cast<float>(size)));

    const bool sizeChanged = fabsf(newSize - ctx->reverbSizeParam) > 0.001f;
    const bool coeffsChanged = fabsf(newDecay - ctx->reverbDecayParam) > 0.001f
                               || fabsf(newDamp - ctx->reverbDampParam) > 0.001f;

    ctx->reverbDecayParam = newDecay;
    ctx->reverbDampParam = newDamp;
    ctx->reverbSizeParam = newSize;

    /**
     * Apply only the minimal update needed — no memset is ever called here.
     * Old reverb content transitions smoothly through the natural feedback decay path.
     */
    if (sizeChanged) {
        updateReverbSize(ctx);
    }
    if (coeffsChanged || sizeChanged) {
        updateReverbCoeffs(ctx);
    }
}

/**
 * Turns mono output on or off. When on, stereo audio is summed so both speakers play the
 * same signal (useful with one earbud or a mono speaker).
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetMonoOutput(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jboolean enabled) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->monoOutput = (enabled == JNI_TRUE);
}

/** Swaps the left and right channels when [enabled] (glides over 20 ms). */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetChannelSwap(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle, jboolean enabled) {
    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->swapChannels = (enabled == JNI_TRUE);
}

/**
 * Puts crossfeed, mono and channel swap straight at their current targets, skipping the 20 ms
 * glide. Called once the settings are pushed into a freshly created or reconfigured engine
 * (a new sample rate or format), where a glide would let the first 20 ms play without them.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSnapOutputStages(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {
    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->crossfeedMix = crossfeedTarget(ctx);
    ctx->monoMix = ctx->monoOutput ? 1.f : 0.f;
    ctx->swapMix = ctx->swapChannels ? 1.f : 0.f;
}

/** Sets how fast the limiter's gain recovers after a peak, in milliseconds (5 – 2000). */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetLimiterRelease(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle, jfloat releaseMs) {
    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    const float ms = fmaxf(5.f, fminf(2000.f, static_cast<float>(releaseMs)));
    ctx->limiterReleaseSec = ms / 1000.f;
    updateLimiterRelease(ctx);
}

/**
 * Configures the output peak limiter.
 *
 * @param enabled    True to run the limiter.
 * @param ceilingDb  Maximum output peak in dBFS, clamped to [-12, 0].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetLimiter(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jboolean enabled, jfloat ceilingDb) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    const float db = fmaxf(-12.f, fminf(0.f, static_cast<float>(ceilingDb)));
    ctx->limiterCeiling = powf(10.f, db / 20.f);
    const bool on = (enabled == JNI_TRUE);
    if (on) {
        if (!ctx->limiterEnabled && !ctx->limiterReleasing) ctx->limiterGain = 1.0f;
        ctx->limiterReleasing = false;
    } else if (ctx->limiterEnabled) {
        ctx->limiterReleasing = ctx->limiterGain < 1.0f;
    }
    ctx->limiterEnabled = on;
}

/**
 * Copies the signal meters into [out] (at least 5 floats: peak in, peak before limiter,
 * peak out, clipped sample count, lowest limiter gain) and resets them.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspReadMeters(
        JNIEnv *env, jobject /*thiz*/,
        jlong handle, jfloatArray out) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx || env->GetArrayLength(out) < 5) return;
    const float values[5] = {
            ctx->meterPeakIn, ctx->meterPeakPreLimit, ctx->meterPeakOut,
            ctx->meterClipped, ctx->meterLimiterMin
    };
    env->SetFloatArrayRegion(out, 0, 5, values);
    ctx->meterPeakIn = 0.f;
    ctx->meterPeakPreLimit = 0.f;
    ctx->meterPeakOut = 0.f;
    ctx->meterClipped = 0.f;
    ctx->meterLimiterMin = 1.f;
}

/**
 * Configures headphone crossfeed.
 *
 * @param enabled True to run crossfeed.
 * @param level   Strength in [0, 1]; 1 mixes the other channel in at about -6 dB.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetCrossfeed(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jboolean enabled, jfloat level) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    const float lv = fmaxf(0.f, fminf(1.f, static_cast<float>(level)));
    ctx->crossfeedGain = 0.5f * lv;
    ctx->crossfeedNorm = 1.0f / (1.0f + ctx->crossfeedGain);
    ctx->crossfeedEnabled = (enabled == JNI_TRUE);
}

/**
 * Sets the dither target bit depth: 0 turns dither off, 16 or 24 adds TPDF noise at
 * that word length. Any other value turns dither off.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetDither(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jint bits) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    const int newBits = (bits == 16 || bits == 24) ? static_cast<int>(bits) : 0;
    if (newBits != ctx->ditherBits) resetDitherHistory(ctx);
    ctx->ditherBits = newBits;
}

/**
 * Sets the dither type (see [DspContext::ditherType]); unknown values mean triangular.
 * Clears the noise-shaping history so the new filter starts clean.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetDitherType(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jint type) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    const int newType = (type >= kDitherRectangular && type <= kDitherMaxType)
                        ? static_cast<int>(type) : kDitherTriangular;
    if (newType != ctx->ditherType) resetDitherHistory(ctx);
    ctx->ditherType = newType;
}

/**
 * Configures Bass Enhance (psychoacoustic bass harmonics plus a gentle low shelf).
 *
 * @param enabled  True to run the stage.
 * @param amount   Strength in [0, 1].
 * @param cutoffHz Bass isolation cutoff, clamped to [60, 150] Hz.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetBassEnhance(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jboolean enabled, jfloat amount, jfloat cutoffHz) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->bassEnhAmount = fmaxf(0.f, fminf(1.f, static_cast<float>(amount)));
    ctx->bassEnhCutoffHz = fmaxf(kBassEnhMinHz, fminf(kBassEnhMaxHz, static_cast<float>(cutoffHz)));
    ctx->bassEnhEnabled = (enabled == JNI_TRUE);
    ctx->effectsDirty.fetch_or(kEffectDirtyBass, std::memory_order_release);
}

/**
 * Configures loudness compensation.
 *
 * @param enabled True to run the stage.
 * @param level   Listening level in [0, 100]; lower means more bass and treble compensation,
 *                100 means none.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetLoudness(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jboolean enabled, jfloat level) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->loudnessLevel = fmaxf(0.f, fminf(100.f, static_cast<float>(level)));
    ctx->loudnessEnabled = (enabled == JNI_TRUE);
    ctx->effectsDirty.fetch_or(kEffectDirtyLoudness, std::memory_order_release);
}

/**
 * Configures Clarity (high-band exciter with dynamic presence).
 *
 * @param enabled True to run the stage.
 * @param amount  Strength in [0, 1].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetClarity(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jboolean enabled, jfloat amount) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->clarityAmount = fmaxf(0.f, fminf(1.f, static_cast<float>(amount)));
    ctx->clarityEnabled = (enabled == JNI_TRUE);
}

/**
 * Configures Spatial Audio (headphone speaker virtualization; stereo streams only).
 *
 * @param enabled  True to run the stage.
 * @param amount   Strength in [0, 1].
 * @param roomSize Room size in [0, 1]; spreads the early reflections further apart.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetSpatial(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jboolean enabled, jfloat amount, jfloat roomSize) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->spatialAmount = fmaxf(0.f, fminf(1.f, static_cast<float>(amount)));
    const float room = fmaxf(0.f, fminf(1.f, static_cast<float>(roomSize)));
    ctx->spatialEnabled = (enabled == JNI_TRUE);
    if (fabsf(room - ctx->spatialRoomParam) > 0.001f) {
        ctx->spatialRoomParam = room;
        ctx->effectsDirty.fetch_or(kEffectDirtySpatial, std::memory_order_release);
    }
}

/**
 * Configures the Volume Leveler (slow RMS automatic gain control).
 *
 * @param enabled  True to run the stage.
 * @param amount   Strength in [0, 1]; 1 pulls the level all the way to the target.
 * @param targetDb Target RMS level in dBFS, clamped to [-30, -10].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetLeveler(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jboolean enabled, jfloat amount, jfloat targetDb) {

    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    ctx->levelerAmount = fmaxf(0.f, fminf(1.f, static_cast<float>(amount)));
    ctx->levelerTargetDb = fmaxf(-30.f, fminf(-10.f, static_cast<float>(targetDb)));
    ctx->levelerEnabled = (enabled == JNI_TRUE);
}

/** Audio thread, before each block: the gain applied ahead of the DSP (see levelerInputGain). */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetLevelerInputGain(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle, jfloat gain) {
    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    const float g = static_cast<float>(gain);
    ctx->levelerInputGain = (g >= 0.f && g <= 16.f) ? g : 1.f;
}

/**
 * Configures the 4-band Musical Balance stage (Beat/percussion, Bass, Harmonic filler, Melody/lead).
 * Each parameter is in dB, clamped to [-12, +12]. All zero = exact bypass.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_DspProcessor_nativeDspSetMusicalBalance(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jlong handle, jfloat beatDb, jfloat bassDb, jfloat harmonyDb, jfloat melodyDb) {
    auto *ctx = reinterpret_cast<DspContext *>(handle);
    if (!ctx) return;
    const float bt = fmaxf(-12.f, fminf(12.f, static_cast<float>(beatDb)));
    const float bs = fmaxf(-12.f, fminf(12.f, static_cast<float>(bassDb)));
    const float hm = fmaxf(-12.f, fminf(12.f, static_cast<float>(harmonyDb)));
    const float ml = fmaxf(-12.f, fminf(12.f, static_cast<float>(melodyDb)));
    ctx->mbBeatDb = bt;
    ctx->mbBassDb = bs;
    ctx->mbHarmonyDb = hm;
    ctx->mbMelodyDb = ml;
    ctx->mbEnabled = fabsf(bt) >= kDspFlatThresholdDb
                     || fabsf(bs) >= kDspFlatThresholdDb
                     || fabsf(hm) >= kDspFlatThresholdDb
                     || fabsf(ml) >= kDspFlatThresholdDb;
    ctx->effectsDirty.fetch_or(kEffectDirtyMusicalBalance, std::memory_order_release);
}

} // extern "C"


#pragma clang diagnostic pop