/**
 * The "SoX" resampler type: libsoxr (SoX Resampler Library, Rob Sykes, LGPL v2.1), linear phase.
 * Quality follows the tap-count setting: 16/32 taps → SOXR_HQ (20-bit), 64/128 → SOXR_VHQ
 * (28-bit). The cutoff setting is the passband end, as a fraction of the lower Nyquist rate.
 */
#include "buffered_resampler.h"
#include <android/log.h>
#include <soxr.h>

namespace {

class SoxrResampler : public BufferedResampler {
public:
    SoxrResampler(int srcRate, int dstRate, int channels, int quality, float cutoff)
            : BufferedResampler(srcRate, dstRate, channels) {
        soxr_io_spec_t io = soxr_io_spec(SOXR_FLOAT32_I, SOXR_FLOAT32_I);
        soxr_quality_spec_t q = soxr_quality_spec(quality >= 64 ? SOXR_VHQ : SOXR_HQ, SOXR_LINEAR_PHASE);
        q.passband_end = std::clamp(static_cast<double>(cutoff), 0.80, 0.995);
        soxr_runtime_spec_t rt = soxr_runtime_spec(1);
        soxr_error_t err = nullptr;
        soxr = soxr_create(srcRate, dstRate, static_cast<unsigned>(channels), &err, &io, &q, &rt);
        if (err) {
            __android_log_print(ANDROID_LOG_ERROR, "MadMaxSoxr", "soxr_create: %s", err);
            soxr = nullptr;
        }
    }

    ~SoxrResampler() override {
        if (soxr) soxr_delete(soxr);
    }

    bool ok() const { return soxr != nullptr; }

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

private:
    soxr_t soxr = nullptr;
    std::vector<float> tmp;
};

} // namespace

Resampler *createSoxrResampler(int srcRate, int dstRate, int channels, int quality, float cutoff) {
    auto *r = new SoxrResampler(srcRate, dstRate, channels, quality, cutoff);
    if (r->ok()) return r;
    delete r;
    return nullptr;
}
