#include "native_resampler.h"
#include <algorithm>
#include <cmath>
#include <cstring>
#include <mutex>

#ifndef M_PI
#define M_PI 3.14159265358979323846
#endif

// Modified Bessel function of the first kind of order 0
static double besselI0(double x) {
    double sum = 1.0;
    double d = 1.0;
    for (int i = 1; i <= 200; ++i) {
        d *= x / (2.0 * i);
        sum += d * d;
        if (d * d < 1e-17 * sum) break;
    }
    return sum;
}

/** Longest filter allowed, in input frames, to bound CPU and memory on extreme downsampling. */
static constexpr int kMaxFilterLen = 4096;

/** Cap on the coefficient table size (floats); oversampling is lowered to stay under it. */
static constexpr int kMaxCoeffs = 4 * 1024 * 1024;

namespace {

/** Cache key: the settings that decide the table's contents. */
struct TableKey {
    int srcRate;
    int dstRate;
    int quality;
    int cutoffMilli;

    bool operator==(const TableKey &o) const {
        return srcRate == o.srcRate && dstRate == o.dstRate && quality == o.quality && cutoffMilli == o.cutoffMilli;
    }
};

/** A few tables (each up to 16 MB, usually 1-3 MB); the most recently used are kept. */
constexpr size_t kCacheSize = 3;
std::mutex gCacheLock;
std::vector<std::pair<TableKey, std::shared_ptr<const std::vector<float>>>> gCache;

TableKey keyOf(int srcRate, int dstRate, int quality, float cutoff) {
    return TableKey{srcRate, dstRate, quality, (int) std::lround(std::min(0.995, std::max(0.80, (double) cutoff)) * 1000.0)};
}

std::shared_ptr<const std::vector<float>> cacheFind(const TableKey &key) {
    std::lock_guard<std::mutex> lock(gCacheLock);
    for (size_t i = 0; i < gCache.size(); ++i) {
        if (gCache[i].first == key) {
            auto hit = gCache[i];
            gCache.erase(gCache.begin() + (long) i);
            gCache.push_back(hit);
            return hit.second;
        }
    }
    return nullptr;
}

void cachePut(const TableKey &key, const std::shared_ptr<const std::vector<float>> &table) {
    std::lock_guard<std::mutex> lock(gCacheLock);
    for (auto &e : gCache) {
        if (e.first == key) return;
    }
    if (gCache.size() >= kCacheSize) gCache.erase(gCache.begin());
    gCache.emplace_back(key, table);
}

} // namespace

void NativeResampler::design(int srcRate, int dstRate, int quality, float cutoff,
                             double &attenuationDb, double &cutoff01, int &filterLen, int &oversample) {
    switch (quality) {
        case 16: attenuationDb = 80.0; break;
        case 64: attenuationDb = 120.0; break;
        case 128: attenuationDb = 150.0; break;
        default: attenuationDb = 100.0; break;
    }
    cutoff01 = std::min(0.995, std::max(0.80, (double) cutoff));

    // Taps are counted in input frames. The transition band runs from the passband edge
    // (cutoff) to the lower Nyquist frequency; scale < 1 when downsampling narrows it in
    // input-sample terms, which lengthens the filter automatically.
    const double scale = std::min(1.0, (double) dstRate / srcRate);
    const double transition = M_PI * (1.0 - cutoff01) * scale; // rad/sample
    // Kaiser's length estimate: N = (A - 8) / (2.285 * dw).
    int len = (int) std::ceil((attenuationDb - 8.0) / (2.285 * transition));
    len = std::max(8, std::min(kMaxFilterLen, len));
    filterLen = len + (len & 1);

    // Coefficients are linearly interpolated between table points, so finer tables are
    // needed for deeper stopbands. Lower the oversampling if the table would get too big.
    oversample = attenuationDb >= 140.0 ? 1024 : (attenuationDb >= 110.0 ? 512 : 256);
    while (oversample > 64 && (long) filterLen * oversample > kMaxCoeffs) {
        oversample /= 2;
    }
}

std::shared_ptr<const std::vector<float>> NativeResampler::tableFor(int srcRate, int dstRate, int quality, float cutoff) {
    const TableKey key = keyOf(srcRate, dstRate, quality, cutoff);
    auto hit = cacheFind(key);
    if (hit) return hit;
    double att, cut;
    int len, over;
    design(srcRate, dstRate, quality, cutoff, att, cut, len, over);
    auto table = std::make_shared<const std::vector<float>>(buildTable(srcRate, dstRate, att, cut, len, over));
    cachePut(key, table);
    return table;
}

void NativeResampler::prewarm(int srcRate, int dstRate, int quality, float cutoff) {
    tableFor(srcRate, dstRate, quality, cutoff);
}

NativeResampler::NativeResampler(int srcRate, int dstRate, int channels, int quality, float cutoff)
        : srcRate(srcRate), dstRate(dstRate), channels(std::max(1, channels)), quality(quality),
          timePos(0.0) {
    timeStep = (double) srcRate / dstRate;
    design(srcRate, dstRate, quality, cutoff, attenuationDb, this->cutoff, filterLen, oversample);
    // Normally prewarmed on the player thread when the track's format arrived; built here only
    // when it wasn't (first use of these settings).
    filterTable = tableFor(srcRate, dstRate, quality, cutoff);
    filterCoeffs = filterTable->data();

    history.assign((filterLen - 1) * this->channels, 0.0f);
    sumA.assign(this->channels, 0.0);
    sumB.assign(this->channels, 0.0);
    drainZeros.assign((size_t) (filterLen / 2) * this->channels, 0.0f);
}

std::vector<float> NativeResampler::buildTable(int srcRate, int dstRate, double attenuationDb, double cutoff,
                                               int filterLen, int oversample) {
    std::vector<float> filterCoeffs;
    double scale = std::min(1.0, (double) dstRate / srcRate);
    int numCoeffs = filterLen * oversample;
    // Two extra entries so the linear interpolation of the last tap stays in range.
    filterCoeffs.assign(numCoeffs + 2, 0.0f);

    // Kaiser beta for the requested stopband attenuation (Kaiser's formula, A > 50 dB).
    const double beta = 0.1102 * (attenuationDb - 8.7);
    const double i0Beta = besselI0(beta);
    // The -6 dB point of a windowed sinc sits in the middle of the transition band.
    const double fc = scale * (1.0 + cutoff) * 0.5;
    int halfLen = numCoeffs / 2;

    for (int i = 0; i <= numCoeffs; ++i) {
        double x = (double) (i - halfLen) / oversample;
        double arg = M_PI * x * fc;

        double sinc = (arg == 0.0) ? 1.0 : std::sin(arg) / arg;

        double windowArg = (double) (i - halfLen) / halfLen;
        double kaiser =
                besselI0(beta * std::sqrt(std::max(0.0, 1.0 - windowArg * windowArg))) / i0Beta;

        filterCoeffs[i] = (float) (sinc * kaiser * fc);
    }
    return filterCoeffs;
}

int NativeResampler::maxDrainFrames() const {
    return (int) std::ceil((filterLen / 2 + 2) / timeStep) + 4;
}

int NativeResampler::drain(float *output, int maxOutFrames, float gain) {
    // Half a filter of silence moves every real input frame past the filter's centre, so all the
    // output positions that were waiting for lookahead get written.
    const int frames = filterLen / 2;
    int n = 0;
    if (frames > 0 && maxOutFrames > 0) n = process(drainZeros.data(), frames, output, maxOutFrames, gain);
    reset();
    return n;
}

void NativeResampler::reset() {
    std::fill(history.begin(), history.end(), 0.0f);
    timePos = 0.0;
}

int NativeResampler::maxOutputFrames(int inFrames) const {
    return (int) std::ceil((inFrames + filterLen) / timeStep) + 2;
}

int NativeResampler::process(const float *input, int inFrames, float *output, int maxOutFrames,
                             float gain) {
    if (inFrames <= 0 || maxOutFrames <= 0) return 0;

    const int halfFilter = filterLen / 2;
    const int historySize = filterLen - 1;
    int outFrames = 0;

    while (outFrames < maxOutFrames) {
        // timePos is relative to the start of this block and may be negative (carry-over).
        double base = std::floor(timePos);
        int inIndex = (int) base;

        // The last tap reads input[inIndex + halfFilter]; wait for the next block if it's missing.
        if (inIndex + halfFilter >= inFrames) {
            break;
        }

        // Tap k reads sample (inIndex - halfFilter + 1 + k), at distance (k + 1 - halfFilter - frac)
        // from the output position, which maps to coefficient index k * oversample + q.
        double q = (1.0 - (timePos - base)) * oversample;
        int qi = (int) q;
        float a = (float) (q - qi);
        const float *coeffs = filterCoeffs + qi;

        std::fill(sumA.begin(), sumA.end(), 0.0);
        std::fill(sumB.begin(), sumB.end(), 0.0);

        for (int k = 0; k < filterLen; ++k) {
            int sampleIdx = inIndex - halfFilter + 1 + k;
            const float *frame;

            if (sampleIdx < 0) {
                int histIdx = historySize + sampleIdx;
                if (histIdx < 0) continue;
                frame = history.data() + (size_t) histIdx * channels;
            } else {
                frame = input + (size_t) sampleIdx * channels;
            }

            const double c0 = coeffs[k * oversample];
            const double c1 = coeffs[k * oversample + 1];
            for (int c = 0; c < channels; ++c) {
                sumA[c] += (double) frame[c] * c0;
                sumB[c] += (double) frame[c] * c1;
            }
        }

        float *out = output + (size_t) outFrames * channels;
        for (int c = 0; c < channels; ++c) {
            out[c] = (float) ((sumA[c] + a * (sumB[c] - sumA[c])) * gain);
        }

        timePos += timeStep;
        outFrames++;
    }

    // Rebase time to the start of the next block.
    timePos -= inFrames;

    // Keep the last historySize input frames.
    if (inFrames >= historySize) {
        std::memcpy(history.data(), input + (size_t)(inFrames - historySize) * channels,
                    (size_t) historySize * channels * sizeof(float));
    } else {
        size_t keep = (size_t)(historySize - inFrames) * channels;
        std::memmove(history.data(), history.data() + (size_t) inFrames * channels,
                     keep * sizeof(float));
        std::memcpy(history.data() + keep, input,
                    (size_t) inFrames * channels * sizeof(float));
    }

    return outFrames;
}
