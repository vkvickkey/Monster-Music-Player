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

    /** The engine this object really is (a ResamplerType); may differ from the one asked for. */
    virtual int engine() const = 0;

    /**
     * End of input: writes the filter's remaining output (the last few milliseconds of audio,
     * still inside its delay line) times [gain], at most [maxOutFrames] frames, then resets.
     * Without this the tail of a track is lost on a rate change or a settings change.
     */
    virtual int drain(float *output, int maxOutFrames, float gain) = 0;

    /** Upper bound on the frames [drain] can write. */
    virtual int maxDrainFrames() const = 0;
};

/** Phase response, matching AudioPreferences.RESAMPLER_PHASE_*. Only SoX offers all three. */
enum ResamplerPhase {
    RESAMPLER_PHASE_LINEAR = 0,
    RESAMPLER_PHASE_INTERMEDIATE = 1,
    RESAMPLER_PHASE_MINIMUM = 2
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
Resampler *createResampler(int type, int srcRate, int dstRate, int channels, int quality, float cutoff,
                           int phase);

/**
 * Builds the built-in resampler's coefficient table for these settings into a small shared cache,
 * so a later createResampler on the audio thread finds it ready. Safe on any thread.
 */
void prewarmResampler(int type, int srcRate, int dstRate, int quality, float cutoff);
