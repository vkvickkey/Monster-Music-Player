#include "resampler.h"
#include "native_resampler.h"
#include <android/log.h>

Resampler *createSoxrResampler(int srcRate, int dstRate, int channels, int quality, float cutoff, int phase);
#if defined(MADMAX_HAVE_SWR)
Resampler *createSwrResampler(int srcRate, int dstRate, int channels, int quality, float cutoff);
#endif

bool resamplerTypeAvailable(int type) {
    switch (type) {
        case RESAMPLER_TYPE_BUILT_IN:
        case RESAMPLER_TYPE_SOX:
            return true;
        case RESAMPLER_TYPE_SWR:
#if defined(MADMAX_HAVE_SWR)
            return true;
#else
            return false;
#endif
        default:
            return false;
    }
}

Resampler *createResampler(int type, int srcRate, int dstRate, int channels, int quality, float cutoff,
                           int phase) {
    Resampler *r = nullptr;
    if (type == RESAMPLER_TYPE_SOX) {
        r = createSoxrResampler(srcRate, dstRate, channels, quality, cutoff, phase);
    }
#if defined(MADMAX_HAVE_SWR)
    if (type == RESAMPLER_TYPE_SWR) {
        r = createSwrResampler(srcRate, dstRate, channels, quality, cutoff);
    }
#endif
    if (r == nullptr && type != RESAMPLER_TYPE_BUILT_IN) {
        __android_log_print(ANDROID_LOG_WARN, "MadMaxResampler",
                            "Resampler type %d unavailable for %d -> %d Hz; using built-in", type, srcRate, dstRate);
    }
    // The caller reads engine() to report the fallback truthfully.
    return r != nullptr ? r : new NativeResampler(srcRate, dstRate, channels, quality, cutoff);
}

void prewarmResampler(int type, int srcRate, int dstRate, int quality, float cutoff) {
    // Only the built-in engine has a table worth building ahead; SoX and SWR set up their own
    // filters when created. The built-in one is also the fallback for the other two.
    if (srcRate <= 0 || dstRate <= 0 || srcRate == dstRate) return;
    (void) type;
    NativeResampler::prewarm(srcRate, dstRate, quality, cutoff);
}
