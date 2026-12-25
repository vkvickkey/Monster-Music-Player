#pragma once

#include <vector>
#include <cstdint>
#include <cmath>
#include <memory>

/**
 * Streaming windowed-sinc (Kaiser) resampler for interleaved float audio.
 *
 * The design follows the same idea as SoX's high-quality resampler: the user picks a passband
 * edge ("cutoff", e.g. 0.97 = 97% of the lower Nyquist frequency) and a quality level that sets
 * the stopband attenuation (80 / 100 / 120 / 150 dB). The filter length and Kaiser beta are then
 * derived from those, and taps are accumulated in 64-bit double so the very-high setting is not
 * limited by float rounding.
 *
 * The filter needs [filterLen / 2] frames of lookahead, so output lags the input by that many
 * input frames; the unconsumed tail of each block is carried over in an internal history buffer.
 */
#include "resampler.h"

/** The "Built-in" resampler type: MadMax's own Kaiser-windowed sinc. */
class NativeResampler : public Resampler {
public:
    /**
     * @param quality One of 16 (fast, 80 dB), 32 (standard, 100 dB), 64 (high, 120 dB) or
     *                128 (very high, 150 dB). Other values fall back to standard.
     * @param cutoff  Passband edge as a fraction of the lower Nyquist frequency, 0.80..0.995.
     */
    NativeResampler(int srcRate, int dstRate, int channels, int quality, float cutoff);

    ~NativeResampler() override = default;

    int process(const float *input, int inFrames, float *output, int maxOutFrames, float gain) override;

    void reset() override;

    /** Upper bound on the frames a single process() call can produce for [inFrames] of input. */
    int maxOutputFrames(int inFrames) const override;

    int channelCount() const override { return channels; }

    int engine() const override { return RESAMPLER_TYPE_BUILT_IN; }

    int drain(float *output, int maxOutFrames, float gain) override;

    int maxDrainFrames() const override;

    /** Builds the coefficient table for these settings into the shared cache (any thread). */
    static void prewarm(int srcRate, int dstRate, int quality, float cutoff);

private:
    int srcRate;
    int dstRate;
    int channels;
    int quality;
    double cutoff;
    double attenuationDb;

    int filterLen;
    int oversample;
    /** Shared, read-only table from the cache; several resamplers may hold the same one. */
    std::shared_ptr<const std::vector<float>> filterTable;
    const float *filterCoeffs = nullptr;
    /** Silence fed by drain() to push the delay line out; sized once here. */
    std::vector<float> drainZeros;

    std::vector<float> history;
    std::vector<double> sumA;
    std::vector<double> sumB;

    double timePos;
    double timeStep;

    /** Filter length and table oversampling for these settings (no table built). */
    static void design(int srcRate, int dstRate, int quality, float cutoff,
                       double &attenuationDb, double &cutoff01, int &filterLen, int &oversample);

    static std::vector<float> buildTable(int srcRate, int dstRate, double attenuationDb, double cutoff,
                                         int filterLen, int oversample);

    /** The table from the cache, or built now (and cached) when it isn't there. */
    static std::shared_ptr<const std::vector<float>> tableFor(int srcRate, int dstRate, int quality, float cutoff);
};
