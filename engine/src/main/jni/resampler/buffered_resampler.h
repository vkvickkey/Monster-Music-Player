#pragma once

#include <algorithm>
#include <cmath>
#include <vector>
#include "resampler.h"

/**
 * Base for library resamplers (SoX, SWR) that may hand back output in bursts: whatever doesn't
 * fit in the caller's buffer waits here for the next call, so no sound is ever dropped.
 */
class BufferedResampler : public Resampler {
public:
    /**
     * Largest input block the vectors are reserved for: twice the mixer's 1024-frame reads
     * (SharedAudioMixer.READ_FRAMES). Bigger blocks still work; the vectors then grow once.
     */
    static constexpr int kReserveInFrames = 2048;

    /** Extra output room for a library's burst beyond the block's own share (soxr hands back up to its 4096). */
    static constexpr int kBurstFrames = 4096;

    BufferedResampler(int srcRate, int dstRate, int channels)
            : channels(channels), ratio(static_cast<double>(dstRate) / srcRate) {
        // Reserve here, when the resampler is made (a format change), so std::vector never
        // reallocates while audio plays: clear() and erase() keep the capacity.
        const size_t block = reserveFramesFor(kReserveInFrames) * static_cast<size_t>(channels);
        scratch.reserve(block);
        pending.reserve(2 * block); // a burst left over plus the next block
    }

    /** Output frames one [inFrames] block can produce, burst included. */
    size_t reserveFramesFor(int inFrames) const {
        return static_cast<size_t>(std::ceil(inFrames * ratio)) + kBurstFrames + 64;
    }

    int process(const float *input, int inFrames, float *output, int maxOutFrames, float gain) override {
        if (inFrames > 0) convert(input, inFrames, scratch);
        if (!scratch.empty()) {
            pending.insert(pending.end(), scratch.begin(), scratch.end());
            scratch.clear();
        }
        const int available = pendingFrames();
        const int n = std::min(available, std::max(0, maxOutFrames));
        const float *src = pending.data() + readPos;
        const int samples = n * channels;
        for (int i = 0; i < samples; ++i) output[i] = src[i] * gain;
        readPos += samples;
        if (readPos == pending.size()) {
            pending.clear();
            readPos = 0;
        } else if (readPos > 65536) {
            pending.erase(pending.begin(), pending.begin() + static_cast<long>(readPos));
            readPos = 0;
        }
        return n;
    }

    void reset() override {
        pending.clear();
        scratch.clear();
        readPos = 0;
        clear();
    }

    int maxOutputFrames(int inFrames) const override {
        return static_cast<int>(std::ceil(inFrames * ratio)) + 64 + pendingFrames();
    }

    int channelCount() const override { return channels; }

    int drain(float *output, int maxOutFrames, float gain) override {
        finish(scratch);
        int n = process(nullptr, 0, output, maxOutFrames, gain);
        reset();
        return n;
    }

    int maxDrainFrames() const override { return pendingFrames() + libraryDelayFrames() + 64; }

protected:
    const int channels;
    const double ratio;

    /** Resamples [inFrames] and appends every frame produced to [out]. */
    virtual void convert(const float *in, int inFrames, std::vector<float> &out) = 0;

    /** Drops the library's own history (after a seek). */
    virtual void clear() = 0;

    /** End of input: appends everything the library still holds to [out]. */
    virtual void finish(std::vector<float> &out) = 0;

    /** Output frames the library holds back (its filter delay). */
    virtual int libraryDelayFrames() const = 0;

private:
    std::vector<float> pending;
    std::vector<float> scratch;
    size_t readPos = 0;

    int pendingFrames() const { return static_cast<int>((pending.size() - readPos) / channels); }
};
