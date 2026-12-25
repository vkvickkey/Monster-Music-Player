/**
 * The "SWR" resampler type: FFmpeg's libswresample (LGPL), float in and out. Quality follows the
 * tap-count setting (filter_size); the cutoff setting is the filter cutoff. Built only when the
 * prebuilt FFmpeg includes libswresample (MADMAX_HAVE_SWR).
 */
#include "buffered_resampler.h"
#include <android/log.h>

extern "C" {
#include <libavutil/channel_layout.h>
#include <libavutil/opt.h>
#include <libswresample/swresample.h>
}

namespace {

class SwrResampler : public BufferedResampler {
public:
    SwrResampler(int srcRate, int dstRate, int channels, int quality, float cutoff)
            : BufferedResampler(srcRate, dstRate, channels), dstRateHz(dstRate) {
        AVChannelLayout layout;
        av_channel_layout_default(&layout, channels);
        int rc = swr_alloc_set_opts2(&swr, &layout, AV_SAMPLE_FMT_FLT, dstRate,
                                     &layout, AV_SAMPLE_FMT_FLT, srcRate, 0, nullptr);
        av_channel_layout_uninit(&layout);
        if (rc < 0 || !swr) {
            swr = nullptr;
            return;
        }
        av_opt_set_int(swr, "filter_size", std::clamp(quality, 16, 128), 0);
        av_opt_set_int(swr, "phase_shift", quality >= 64 ? 12 : 10, 0);
        av_opt_set_double(swr, "cutoff", std::clamp(static_cast<double>(cutoff), 0.80, 0.995), 0);
        if (swr_init(swr) < 0) {
            __android_log_print(ANDROID_LOG_ERROR, "MadMaxSwr", "swr_init failed");
            swr_free(&swr);
            swr = nullptr;
        }
        // convert() sizes tmp to swr_get_out_samples() (the block's share plus what swr holds),
        // and finish() to 4096 frames; reserve both now so playback never reallocates it.
        tmp.reserve(reserveFramesFor(kReserveInFrames) * static_cast<size_t>(channels));
    }

    ~SwrResampler() override {
        if (swr) swr_free(&swr);
    }

    bool ok() const { return swr != nullptr; }

    int engine() const override { return RESAMPLER_TYPE_SWR; }

protected:
    void convert(const float *in, int inFrames, std::vector<float> &out) override {
        const int room = swr_get_out_samples(swr, inFrames);
        if (room <= 0) return;
        tmp.resize(static_cast<size_t>(room) * channels);
        auto *outPtr = reinterpret_cast<uint8_t *>(tmp.data());
        const auto *inPtr = reinterpret_cast<const uint8_t *>(in);
        const int got = swr_convert(swr, &outPtr, room, &inPtr, inFrames);
        if (got > 0) out.insert(out.end(), tmp.begin(), tmp.begin() + static_cast<long>(got) * channels);
    }

    void finish(std::vector<float> &out) override {
        if (!swr) return;
        const int room = 4096;
        tmp.resize(static_cast<size_t>(room) * channels);
        // Null input flushes what swresample still holds.
        for (int i = 0; i < 64; ++i) {
            auto *outPtr = reinterpret_cast<uint8_t *>(tmp.data());
            const int got = swr_convert(swr, &outPtr, room, nullptr, 0);
            if (got <= 0) break;
            out.insert(out.end(), tmp.begin(), tmp.begin() + static_cast<long>(got) * channels);
        }
    }

    int libraryDelayFrames() const override {
        return swr ? static_cast<int>(swr_get_delay(swr, dstRateHz)) + 1 : 0;
    }

    void clear() override {
        if (!swr) return;
        // Re-init drops the filter history and any buffered input.
        swr_close(swr);
        swr_init(swr);
    }

private:
    const int dstRateHz;
    SwrContext *swr = nullptr;
    std::vector<float> tmp;
};

} // namespace

Resampler *createSwrResampler(int srcRate, int dstRate, int channels, int quality, float cutoff) {
    auto *r = new SwrResampler(srcRate, dstRate, channels, quality, cutoff);
    if (r->ok()) return r;
    delete r;
    return nullptr;
}
