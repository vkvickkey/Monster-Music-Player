#pragma once

/**
 * Common shape of every MadMax resampler (built-in sinc, SoX, FFmpeg SWR), so the JNI bridge
 * and the mixer don't care which one the user picked. Interleaved float PCM in and out.
 */
class Resampler {
public:
    virtual ~Resampler() = default;

    /** Resamples [inFrames]; writes at most [maxOutFrames] frames times [gain]; returns frames written. */
    virtual int process(const float *input, int inFrames, float *output, int maxOutFrames, float gain) = 0;

    virtual void reset() = 0;

    /** Upper bound on the frames one process() call can write for [inFrames] of input. */
    virtual int maxOutputFrames(int inFrames) const = 0;

    virtual int channelCount() const = 0;
};

/** Resampler types, matching AudioPreferences.RESAMPLER_TYPE_*. */
enum ResamplerType {
    RESAMPLER_TYPE_BUILT_IN = 0,
    RESAMPLER_TYPE_SOX = 1,
    RESAMPLER_TYPE_SWR = 2
};

/** Whether [type] was compiled into this build. */
bool resamplerTypeAvailable(int type);

/**
 * Makes the resampler of [type]; falls back to the built-in one when [type] is missing from
 * this build or can't be set up for these rates, so playback never stops over a setting.
 */
Resampler *createResampler(int type, int srcRate, int dstRate, int channels, int quality, float cutoff);
