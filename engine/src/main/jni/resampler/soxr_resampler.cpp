/**
 * The "SoX" resampler type: libsoxr (SoX Resampler Library, Rob Sykes, LGPL v2.1).
 * Quality follows the quality setting, one SoX recipe per step: fast → 16-bit, standard → 20-bit
 * (SOXR_HQ), high → 28-bit (SOXR_VHQ), very high → 32-bit (double precision). Phase: linear,
 * intermediate or minimum. The cutoff setting is the passband end, as a fraction of the lower
 * Nyquist rate.
 */
#include "buffered_resampler.h"
#include <android/log.h>
#include <soxr.h>

namespace {

class SoxrResampler : public BufferedResampler {
public:
    SoxrResampler(int srcRate, int dstRate, int channels, int quality, float cutoff, int phase)
            : BufferedResampler(srcRate, dstRate, channels) {
        soxr_io_spec_t io = soxr_io_spec(SOXR_FLOAT32_I, SOXR_FLOAT32_I);
        soxr_quality_spec_t q = soxr_quality_spec(recipeFor(quality), phaseFlag(phase));
        q.passband_end = std::clamp(static_cast<double>(cutoff), 0.80, 0.995);
        soxr_runtime_spec_t rt = soxr_runtime_spec(1);
        soxr_error_t err = nullptr;
        soxr = soxr_create(srcRate, dstRate, static_cast<unsigned>(channels), &err, &io, &q, &rt);
        if (err) {
            __android_log_print(ANDROID_LOG_ERROR, "MadMaxSoxr", "soxr_create: %s", err);
            soxr = nullptr;
        }
        // convert() sizes tmp to ceil(in × ratio) + 4096 frames; reserve that now so the
        // resize there never reallocates during playback (only grows past kReserveInFrames).
        tmp.reserve(reserveFramesFor(kReserveInFrames) * static_cast<size_t>(channels));
    }

    ~SoxrResampler() override {
        if (soxr) soxr_delete(soxr);
    }

    bool ok() const { return soxr != nullptr; }

    int engine() const override { return RESAMPLER_TYPE_SOX; }

    static unsigned long recipeFor(int quality) {
        if (quality >= 128) return SOXR_32_BITQ;
        if (quality >= 64) return SOXR_28_BITQ;
        if (quality >= 32) return SOXR_20_BITQ;
        return SOXR_16_BITQ;
    }

    static unsigned long phaseFlag(int phase) {
        switch (phase) {
            case RESAMPLER_PHASE_INTERMEDIATE: return SOXR_INTERMEDIATE_PHASE;
            case RESAMPLER_PHASE_MINIMUM: return SOXR_MINIMUM_PHASE;
            default: return SOXR_LINEAR_PHASE;
        }
    }

protected:
    void convert(const float *in, int inFrames, std::vector<float> &out) override {
        size_t consumed = 0;
        // Room for this block plus soxr's internal burst; loop until all input is taken.
        const size_t room = static_cast<size_t>(std::ceil(inFrames * ratio)) + 4096;
        tmp.resize(room * channels);
        while (consumed < static_cast<size_t>(inFrames)) {
            size_t idone = 0, odone = 0;
            soxr_error_t err = soxr_process(soxr, in + consumed * channels, inFrames - consumed, &idone,
                                            tmp.data(), room, &odone);
            if (err) {
                __android_log_print(ANDROID_LOG_ERROR, "MadMaxSoxr", "soxr_process: %s", err);
                return;
            }
            out.insert(out.end(), tmp.begin(), tmp.begin() + static_cast<long>(odone * channels));
            consumed += idone;
            if (idone == 0 && odone == 0) break; // nothing moved: don't spin
        }
    }

    void clear() override {
        if (soxr) soxr_clear(soxr);
    }

    void finish(std::vector<float> &out) override {
        if (!soxr) return;
        const size_t room = 4096;
        tmp.resize(room * channels);
        // A null input tells soxr the input has ended; it then flushes its delay line.
        for (int i = 0; i < 64; ++i) {
            size_t odone = 0;
            soxr_error_t err = soxr_process(soxr, nullptr, 0, nullptr, tmp.data(), room, &odone);
            if (err || odone == 0) break;
            out.insert(out.end(), tmp.begin(), tmp.begin() + static_cast<long>(odone * channels));
        }
    }

    int libraryDelayFrames() const override {
        return soxr ? static_cast<int>(std::ceil(soxr_delay(soxr))) : 0;
    }

private:
    soxr_t soxr = nullptr;
    std::vector<float> tmp;
};

} // namespace

Resampler *createSoxrResampler(int srcRate, int dstRate, int channels, int quality, float cutoff, int phase) {
    auto *r = new SoxrResampler(srcRate, dstRate, channels, quality, cutoff, phase);
    if (r->ok()) return r;
    delete r;
    return nullptr;
}
