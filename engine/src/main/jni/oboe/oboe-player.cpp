/**
 * @file oboe-player.cpp
 * @brief Oboe output stream implementation for the MadMax DSP engine.
 *
 * This file provides the full JNI layer that backs [OboeOutputProcessor.kt].
 * Every function here maps 1-to-1 to a Kotlin [external fun] declaration in
 * that class.
 *
 * Oboe is Google's open-source C++ audio library. Under the hood it routes
 * through AAudio on Android 8.0 (API 26) and higher, and automatically falls
 * back to OpenSL ES on older devices — giving the best available audio path
 * with zero version-branching in this code.
 *
 * JNI surface exported by this file:
 *   [nativeOboeCreate]        — open stream; chooses perf mode based on [useSafeBuffers].
 *   [nativeOboeStart]         — transition stream to the STARTED state.
 *   [nativeOboeWrite]         — write float PCM; converts to the stream's integer format (16/24/32-bit) when it has one.
 *   [nativeOboeGetLatencyMs]  — latency estimate using Oboe's calculateLatencyMillis.
 *   [nativeOboeGetApiName]    — returns "AAudio" or "OpenSL ES" to show in the UI.
 *   [nativeOboeStop]          — pause stream without closing it.
 *   [nativeOboeDestroy]       — stop, close, and free all resources.
 *
 * @author Hamza417
 */

#include <jni.h>
#include <android/log.h>
#include "oboe/Oboe.h"
#include <cstdlib>
#include <cstring>
#include <chrono>
#include <mutex>
#include <string>
#include <thread>

#include "oboe-player.h"
#include "../output/pcm_convert.h"

#if defined(__ARM_NEON) || defined(__ARM_NEON__)
#include <arm_neon.h>
#define OBOE_NEON_ENABLED 1
#else
#define OBOE_NEON_ENABLED 0
#endif

#define OBOE_TAG  "MadMaxOboe"
#define OBOE_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, OBOE_TAG, __VA_ARGS__)
#define OBOE_LOGI(...) __android_log_print(ANDROID_LOG_INFO,  OBOE_TAG, __VA_ARGS__)
#define OBOE_LOGW(...) __android_log_print(ANDROID_LOG_WARN,  OBOE_TAG, __VA_ARGS__)

namespace {
/**
 * How long any JNI entry point will wait to acquire [OboeContext::streamMutex]
 * before giving up and returning a "not ready" result. Kept short so a stuck
 * recovery thread (or any other bug) can never block the audio thread or a
 * Kotlin caller — this is the key property that prevents the whole-app freeze
 * that used to happen when a phone call disconnected the stream.
 */
    constexpr auto kLockTimeout = std::chrono::milliseconds(50);

/** Longer timeout used only by the recovery thread itself and by destroy(). */
    constexpr auto kRecoveryLockTimeout = std::chrono::milliseconds(1000);

    /** Frees [ctx] once both the Kotlin handle and any recovery thread have released it. */
    void releaseOboeContext(OboeContext *ctx) {
        if (ctx->refCount.fetch_sub(1, std::memory_order_acq_rel) == 1) {
            free(ctx->conversionBuffer);
            ctx->conversionBuffer = nullptr;
            free(ctx->inputBuffer);
            ctx->inputBuffer = nullptr;
            delete ctx;
            OBOE_LOGI("OboeContext destroyed");
        }
    }
}  // namespace

/** The Oboe format for a requested bit depth (0 = float). */
static oboe::AudioFormat oboeFormatFor(int32_t bits) {
    switch (bits) {
        case 16: return oboe::AudioFormat::I16;
        case 24: return oboe::AudioFormat::I24;
        case 32: return oboe::AudioFormat::I32;
        default: return oboe::AudioFormat::Float;
    }
}

/** Bits of an Oboe format: 0 float, 16/24/32 integer, -1 unknown. */
static int32_t oboeBitsOf(oboe::AudioFormat format) {
    switch (format) {
        case oboe::AudioFormat::Float: return 0;
        case oboe::AudioFormat::I16: return 16;
        case oboe::AudioFormat::I24: return 24;
        case oboe::AudioFormat::I32: return 32;
        default: return -1;
    }
}

/**
 * Returns a human-readable name for the Oboe audio API constant.
 * Used to populate [OboeContext::actualApiName] right after the stream is opened.
 */
static const char *apiName(oboe::AudioApi api) {
    switch (api) {
        case oboe::AudioApi::AAudio:
            return "AAudio";
        case oboe::AudioApi::OpenSLES:
            return "OpenSL ES";
        default:
            return "Unknown";
    }
}

namespace {

/**
 * Notified by Oboe when the underlying stream is disconnected — most commonly
 * because a phone call (or other higher-priority client) forced the audio HAL
 * to tear down our exclusive low-latency stream. This is what used to leave the
 * app frozen: every later call into the dead handle either failed silently or
 * blocked, and nothing ever told the Kotlin side to recreate it.
 *
 * Oboe already stops and closes the stream itself before calling
 * [onErrorAfterClose], so all this does is hand off to a detached background
 * thread that opens a fresh replacement and swaps it into [OboeContext::stream]
 * under [OboeContext::streamMutex].
 */
    class MadMaxOboeErrorCallback : public oboe::AudioStreamErrorCallback {
    public:
        explicit MadMaxOboeErrorCallback(OboeContext *ctx) : mCtx(ctx) {}

        void onErrorAfterClose(oboe::AudioStream * /*oldStream*/, oboe::Result error) override {
            if (mCtx->destroyed.load(std::memory_order_acquire)) return;
            OBOE_LOGW("onErrorAfterClose: stream closed due to error (%s) — scheduling recovery",
                      oboe::convertToText(error));
            mCtx->running.store(false);
            mCtx->refCount.fetch_add(1, std::memory_order_acq_rel);
            OboeContext *ctx = mCtx;
            try {
                std::thread([ctx]() {
                    recover(ctx);
                    releaseOboeContext(ctx);
                }).detach();
            } catch (...) {
                OBOE_LOGE("onErrorAfterClose: failed to spawn recovery thread");
                releaseOboeContext(ctx);
            }
        }

        /**
         * Builds and opens a brand-new stream using the parameters already stored on
         * [ctx] (sampleRate / channelCount / safeBufferMode) and re-registers this
         * same error callback on it so a second disconnect is caught too.
         *
         * Does not touch `ctx->stream` — callers swap it in themselves under the lock.
         */
        static oboe::Result openStream(OboeContext *ctx,
                                       std::shared_ptr<oboe::AudioStream> *outStream) {
            oboe::AudioStreamBuilder builder;
            builder.setDirection(oboe::Direction::Output)
                    ->setUsage(oboe::Usage::Media)
                    ->setContentType(oboe::ContentType::Music)
                    ->setSampleRate(ctx->sampleRate)
                    ->setChannelCount(ctx->channelCount)
                    ->setFormat(oboeFormatFor(ctx->requestedBits))
                    ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::High)
                    ->setErrorCallback(ctx->errorCallback.get());

            if (ctx->forceOpenSl) {
                builder.setAudioApi(oboe::AudioApi::OpenSLES);
            }

            // Ask for room for twice the target queue; the platform may still give less.
            builder.setBufferCapacityInFrames(static_cast<int32_t>(
                    (static_cast<int64_t>(ctx->sampleRate) * ctx->targetMs * 2) / 1000));

            if (ctx->safeBufferMode || ctx->forceOpenSl) {
                // OpenSL ES has no true exclusive mode; avoid forcing LowLatency fast-mixer
                // on non-BT routes so sample rates and buffering remain stable.
                builder.setPerformanceMode(oboe::PerformanceMode::None)
                        ->setSharingMode(oboe::SharingMode::Shared);
            } else {
                builder.setPerformanceMode(oboe::PerformanceMode::LowLatency)
                        ->setSharingMode(oboe::SharingMode::Exclusive);
            }

            oboe::Result result = builder.openStream(*outStream);
            if ((result != oboe::Result::OK || !*outStream) && ctx->requestedBits != 0) {
                // Integer formats other than 16-bit need Android 12 (and OpenSL ES has
                // none), so a refused format falls back to float.
                OBOE_LOGW("openStream: %d-bit integer refused (%s), opening float instead",
                          ctx->requestedBits, oboe::convertToText(result));
                outStream->reset();
                builder.setFormat(oboe::AudioFormat::Float);
                result = builder.openStream(*outStream);
            }
            if (result != oboe::Result::OK || !*outStream) {
                OBOE_LOGE("MadMaxOboeErrorCallback::openStream: openStream failed (%s)",
                          oboe::convertToText(result));
                return result;
            }

            ctx->actualFormat = (*outStream)->getFormat();
            ctx->actualApiName = apiName((*outStream)->getAudioApi());

            const int32_t actualSr = (*outStream)->getSampleRate();
            const int32_t burstFrames = (*outStream)->getFramesPerBurst();
            // Same rule as core OutputBuffer.frames: whole bursts, at least two, capped.
            const int32_t targetFrames = static_cast<int32_t>(
                    (static_cast<int64_t>(actualSr) * ctx->targetMs) / 1000);
            int32_t finalFrames;
            if (burstFrames > 0) {
                int32_t bursts = (targetFrames + burstFrames - 1) / burstFrames;
                if (bursts < 2) bursts = 2;
                finalFrames = bursts * burstFrames;
            } else {
                finalFrames = targetFrames > 0 ? targetFrames : 1;
            }
            const int32_t maxCap = (*outStream)->getBufferCapacityInFrames();
            if (maxCap > 0 && finalFrames > maxCap) finalFrames = maxCap;
            (*outStream)->setBufferSizeInFrames(finalFrames);

            OBOE_LOGI("Oboe stream (re)opened — sampleRate=%d, channels=%d, format=%d, "
                      "api=%s, safeMode=%d, burstFrames=%d, bufferFrames=%d",
                      ctx->sampleRate, ctx->channelCount, static_cast<int>(ctx->actualFormat),
                      ctx->actualApiName.c_str(), ctx->safeBufferMode ? 1 : 0,
                      burstFrames, finalFrames);
            return oboe::Result::OK;
        }

    private:
        /**
         * Runs on a detached background thread. Guarded by [OboeContext::recovering] so
         * a burst of extra error callbacks only triggers one reopen at a time, and by
         * [OboeContext::destroyed] so a reopen racing against [nativeOboeDestroy] backs
         * off instead of resurrecting a stream nobody owns anymore.
         */
        static void recover(OboeContext *ctx) {
            if (ctx->destroyed.load()) return;

            bool expected = false;
            if (!ctx->recovering.compare_exchange_strong(expected, true)) {
                return; // Another recovery is already in flight.
            }

            {
                std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kRecoveryLockTimeout);
                if (!lock.owns_lock() || ctx->destroyed.load()) {
                    OBOE_LOGE("recover: could not safely detach old stream — aborting");
                    ctx->recovering.store(false);
                    return;
                }
                // Oboe has already stopped/closed the old stream for us before calling
                // onErrorAfterClose — just drop our reference to it.
                ctx->stream.reset();
            }

            std::shared_ptr<oboe::AudioStream> newStream;
            oboe::Result result = oboe::Result::ErrorInvalidState;
            if (!ctx->destroyed.load()) {
                result = openStream(ctx, &newStream);
            }

            std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kRecoveryLockTimeout);
            if (!lock.owns_lock() || ctx->destroyed.load()) {
                if (newStream) newStream->close();
                ctx->recovering.store(false);
                return;
            }

            if (result == oboe::Result::OK && newStream) {
                ctx->stream = newStream;
                OBOE_LOGI("recover: stream successfully reopened after disconnect");
            } else {
                OBOE_LOGE("recover: reopen failed (%s) — route stays silent until the next "
                          "configure() call recreates it from the Kotlin side",
                          oboe::convertToText(result));
            }
            ctx->recovering.store(false);
        }

        OboeContext *mCtx;
    };

}  // namespace

extern "C" {

/**
 * Opens an Oboe output stream and allocates an [OboeContext].
 *
 * When [useSafeBuffers] is false (normal / wired output):
 *   - [oboe::PerformanceMode::LowLatency] with [oboe::SharingMode::Exclusive]
 *     (Oboe will auto-fall back to Shared on failure), buffer = ~40 ms headroom.
 *
 * When [useSafeBuffers] is true (Bluetooth output detected by caller):
 *   - [oboe::PerformanceMode::None] with [oboe::SharingMode::Shared],
 *     buffer = ~80 ms headroom to prevent the Bluetooth stack from starving.
 *
 * Also registers a [MadMaxOboeErrorCallback] so a later forced disconnect
 * (e.g. a phone call taking over the HAL) triggers automatic stream recovery
 * instead of leaving every subsequent call stuck against a dead handle.
 *
 * @param env           JNI environment pointer.
 * @param thiz          Calling object (unused).
 * @param sampleRate    Target sample rate in Hz.
 * @param channelCount  Number of interleaved output channels (1 or 2).
 * @param useSafeBuffers When [JNI_TRUE], use Bluetooth-safe performance mode and buffer sizing.
 * @return Opaque pointer to [OboeContext] cast to jlong, or 0 on failure.
 */
/**
 * Turns dither on for this stream's integer conversion with [type] (core Dither.TYPE_*), or off
 * with -1. Takes effect at the next write; a 32-bit or float stream is never dithered.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeSetDither(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle, jint type) {
    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return;
    ctx->ditherType.store(type >= 0 ? static_cast<int32_t>(type) : -1, std::memory_order_relaxed);
}

JNIEXPORT jlong JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeCreate(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jint sampleRate, jint channelCount, jboolean useSafeBuffers, jint targetMs,
        jboolean forceOpenSl, jint pcmBits) {

    auto *ctx = new(std::nothrow) OboeContext();
    if (!ctx) {
        OBOE_LOGE("nativeOboeCreate: OboeContext allocation failed");
        return 0L;
    }

    ctx->sampleRate = static_cast<int32_t>(sampleRate);
    ctx->channelCount = static_cast<int32_t>(channelCount);
    ctx->safeBufferMode = (useSafeBuffers == JNI_TRUE);
    ctx->targetMs = targetMs > 0 ? static_cast<int32_t>(targetMs) : 200;
    ctx->forceOpenSl = (forceOpenSl == JNI_TRUE);
    ctx->actualFormat = oboe::AudioFormat::Float; // overwritten after open
    ctx->conversionBuffer = nullptr;
    ctx->conversionBufferBytes = 0;
    ctx->inputBuffer = nullptr;
    ctx->inputBufferBytes = 0;
    ctx->requestedBits = (pcmBits == 16 || pcmBits == 24 || pcmBits == 32) ? pcmBits : 0;
    ctx->latencyMs = -1;
    ctx->running.store(false);
    ctx->errorCallback = std::make_unique<MadMaxOboeErrorCallback>(ctx);

    std::shared_ptr<oboe::AudioStream> stream;
    const oboe::Result result = MadMaxOboeErrorCallback::openStream(ctx, &stream);
    if (result != oboe::Result::OK || !stream) {
        ctx->destroyed.store(true, std::memory_order_release);
        releaseOboeContext(ctx);
        return 0L;
    }
    ctx->stream = stream;

    // Allocate the write buffers now, not on the first blocks of playback: room for 8192 frames
    // (the mixer writes 1024). A bigger block still grows them once. Failure is not fatal here:
    // the write then tries again.
    const size_t preallocSamples = static_cast<size_t>(8192) * static_cast<size_t>(ctx->channelCount);
    madmax_pcm::ensure(ctx->inputBuffer, ctx->inputBufferBytes, preallocSamples * sizeof(jfloat));
    if (ctx->actualFormat != oboe::AudioFormat::Float) {
        madmax_pcm::ensure(ctx->conversionBuffer, ctx->conversionBufferBytes, preallocSamples * 4);
    }

    return reinterpret_cast<jlong>(ctx);
}

/**
 * Requests the Oboe stream to start.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeOboeCreate].
 * @return [JNI_TRUE] when started successfully; [JNI_FALSE] otherwise.
 */
JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeStart(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return JNI_FALSE;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return JNI_FALSE;

    const oboe::Result result = ctx->stream->requestStart();
    if (result != oboe::Result::OK) {
        OBOE_LOGE("nativeOboeStart: requestStart failed (%s)",
                  oboe::convertToText(result));
        return JNI_FALSE;
    }

    ctx->running.store(true);
    OBOE_LOGI("Oboe stream started (safeBufferMode=%d, api=%s)",
              ctx->safeBufferMode ? 1 : 0,
              ctx->actualApiName.c_str());
    return JNI_TRUE;
}

/**
 * Writes interleaved float32 PCM frames to the Oboe stream.
 *
 * **Format dispatch:** if [OboeContext::actualFormat] is [oboe::AudioFormat::I16],
 * the float input is converted with madmax_pcm::convert (output/pcm_convert.h) before the
 * [stream->write] call. The conversion scratch buffer is grown via [realloc] only
 * when the incoming block size exceeds the previous maximum — in steady state no
 * allocation occurs.
 *
 * **Blocking on purpose:** the write waits (up to [kTimeoutNanos]) for the
 * hardware to have room. If the stream has been disconnected (e.g. mid phone-call)
 * and a recovery is in flight, [OboeContext::streamMutex] simply fails to lock
 * within [kLockTimeout] and this returns 0 immediately rather than touching the
 * dead/being-replaced handle — ExoPlayer will retry the same buffer on the next
 * cycle, and once recovery finishes [OboeOutputProcessor.isRunning] reflects the
 * new stream so [MadMaxAudioSink] auto-restarts it.
 *
 * @param env       JNI environment pointer.
 * @param thiz      Calling object (unused).
 * @param handle    Opaque pointer from [nativeOboeCreate].
 * @param pcmBuffer Interleaved float PCM; length = numFrames × channelCount.
 * @return Number of samples actually accepted by the hardware buffer (may be
 *         less than the input length, or 0 if the buffer is currently full or
 *         the stream is mid-recovery), or -1 if the stream reported an error.
 */
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeWrite(
        JNIEnv *env, jobject /*thiz*/,
        jlong handle, jfloatArray pcmBuffer, jint length) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return 0;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream || !ctx->running.load()) return 0;

    // Only the first [length] samples are audio (the caller's array may be larger), so no
    // trimmed copy is needed on the Kotlin side.
    const int arrayLen = env->GetArrayLength(pcmBuffer);
    const int totalSamples = (length < arrayLen) ? static_cast<int>(length) : arrayLen;
    if (totalSamples <= 0) return 0;

    const int32_t numFrames = totalSamples / ctx->channelCount;
    if (numFrames <= 0) return 0;

    // Copy just the audio into the reused input buffer: no per-call allocation (see inputBuffer).
    if (!madmax_pcm::ensure(ctx->inputBuffer, ctx->inputBufferBytes,
                            static_cast<size_t>(totalSamples) * sizeof(jfloat))) {
        OBOE_LOGE("write: out of memory for %d samples", totalSamples);
        return -1;
    }
    auto *buf = static_cast<jfloat *>(ctx->inputBuffer);
    env->GetFloatArrayRegion(pcmBuffer, 0, totalSamples, buf);

    static constexpr int64_t kTimeoutNanos = 100'000'000LL; // 100 ms
    jint framesWritten = 0;

    if (ctx->actualFormat == oboe::AudioFormat::Float) {
        /** Fast path: HAL accepted float — write directly with no conversion. */
        auto result = ctx->stream->write(buf, numFrames, kTimeoutNanos);
        if (!result) {
            OBOE_LOGE("nativeOboeWrite: float write error (%s)",
                      oboe::convertToText(result.error()));
            if (result.error() == oboe::Result::ErrorDisconnected) {
                ctx->running.store(false);
            }
            framesWritten = -1;
        } else {
            framesWritten = result.value();
        }
    } else {
        /**
         * Conversion path: the stream is 16, 24 or 32-bit integer.
         * Grow the scratch buffer only when the block size exceeds its current
         * capacity (steady-state: zero allocation).
         */
        const int32_t bits = oboeBitsOf(ctx->actualFormat);
        const int32_t width = madmax_pcm::bytesPerSample(bits);
        if (width == 0 || !madmax_pcm::ensure(ctx->conversionBuffer, ctx->conversionBufferBytes,
                                              static_cast<size_t>(totalSamples) * width)) {
            OBOE_LOGE("nativeOboeWrite: can't convert to format %d (%d samples)",
                      static_cast<int>(ctx->actualFormat), totalSamples);
            return -1;
        }

        // Dither follows the stream that really opened (16 or 24 bits), with the user's type.
        const int32_t ditherType = ctx->ditherType.load(std::memory_order_relaxed);
        madmax_pcm::convert(buf, ctx->conversionBuffer, totalSamples, bits, ctx->channelCount,
                            ditherType >= 0 ? &ctx->ditherer : nullptr, ditherType,
                            ctx->sampleRate);

        auto result = ctx->stream->write(
                ctx->conversionBuffer, numFrames, kTimeoutNanos);
        if (!result) {
            OBOE_LOGE("nativeOboeWrite: integer write error (%s)",
                      oboe::convertToText(result.error()));
            if (result.error() == oboe::Result::ErrorDisconnected) {
                ctx->running.store(false);
            }
            framesWritten = -1;
        } else {
            framesWritten = result.value();
        }
    }


    if (framesWritten < 0) return -1;
    return framesWritten * ctx->channelCount;
}

/**
 * Returns the estimated output latency in milliseconds using Oboe's own
 * [calculateLatencyMillis], which uses an audio timestamp under the hood.
 * Falls back to a buffer-size estimate when the timestamp is unavailable.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeOboeCreate].
 * @return Estimated latency in ms, or -1 if unavailable.
 */
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeGetLatencyMs(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return -1;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream || !ctx->running.load()) return -1;

    /** Oboe's helper does the AAudioStream_getTimestamp math for us. */
    auto latencyResult = ctx->stream->calculateLatencyMillis();
    if (latencyResult) {
        ctx->latencyMs = static_cast<int32_t>(latencyResult.value());
        return ctx->latencyMs;
    }

    /** Timestamp unavailable — fall back to a simple buffer-size estimate. */
    const int32_t bufFrames = ctx->stream->getBufferSizeInFrames();
    const int32_t sr = ctx->stream->getSampleRate();
    ctx->latencyMs = (sr > 0 && bufFrames > 0)
                     ? static_cast<int32_t>(bufFrames * 1000LL / sr)
                     : -1;
    return ctx->latencyMs;
}

/**
 * Buffer layout for Audio Info: {bufferSizeFrames, framesPerBurst, capacityFrames, sampleRate},
 * written into the caller's [out] (at least 6 ints, reused every call: no allocation on the
 * mixer thread). Returns false, leaving [out] alone, when the stream is not open.
 */
JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeReadBufferInfo(
        JNIEnv *env, jobject /*thiz*/, jlong handle, jintArray out) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx || !out || env->GetArrayLength(out) < 6) return JNI_FALSE;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return JNI_FALSE;

    // Then the underrun (xrun) count since the stream opened (-1 if not supported), then the
    // stream's format (0 float, 16/24/32 integer, -1 unknown).
    auto xruns = ctx->stream->getXRunCount();
    const jint values[6] = {
            ctx->stream->getBufferSizeInFrames(),
            ctx->stream->getFramesPerBurst(),
            ctx->stream->getBufferCapacityInFrames(),
            ctx->stream->getSampleRate(),
            xruns ? xruns.value() : -1,
            oboeBitsOf(ctx->stream->getFormat())
    };
    env->SetIntArrayRegion(out, 0, 6, values);
    return JNI_TRUE;
}

/**
 * Returns the name of the audio API Oboe chose at runtime ("AAudio" or "OpenSL ES").
 * The returned string is valid for the lifetime of the JNI call.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeOboeCreate].
 * @return JNI string, or "Unknown" if the handle is invalid.
 */
JNIEXPORT jstring JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeGetApiName(
        JNIEnv *env, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return env->NewStringUTF("Unknown");

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) {
        return env->NewStringUTF("Unknown");
    }
    return env->NewStringUTF(ctx->actualApiName.c_str());
}

/**
 * Returns whether the stream is currently started and running, straight from the
 * native [OboeContext::running] flag.
 *
 * This is the single source of truth [OboeOutputProcessor.isRunning] delegates to
 * on the Kotlin side. Tying it to live native state (instead of a Kotlin-side
 * cached boolean) is what lets [MadMaxAudioSink]'s existing
 * `if (!isPaused && !stream.isRunning) stream.start()` auto-restart check in
 * `handleBuffer` notice — on its own, with no extra plumbing — that a disconnect
 * happened and automatically resume playback once recovery has reopened the
 * stream, instead of staying silently stuck forever.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeOboeCreate].
 */
JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeIsRunning(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return JNI_FALSE;
    return ctx->running.load() ? JNI_TRUE : JNI_FALSE;
}

/**
 * Returns the estimated playback position in microseconds using Oboe's
 * [getTimestamp] API to find the most recently presented frame and its
 * wall-clock time, then extrapolating to the current moment.
 *
 * Falls back to a simple buffer-depth estimate when the timestamp is
 * unavailable (typically during the first few frames after stream start).
 *
 * @param env         JNI environment pointer.
 * @param thiz        Calling object (unused).
 * @param handle      Opaque pointer from [nativeOboeCreate].
 * @param sourceEnded JNI_TRUE when the source has no more data to deliver.
 * @return Playback position in microseconds, or -1 if the stream is not ready.
 */
JNIEXPORT jlong JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeGetPlaybackPositionUs(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle, jboolean /*sourceEnded*/) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return -1L;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return -1L;

    const int64_t framesWritten = ctx->stream->getFramesWritten();
    if (framesWritten <= 0) return -1L;

    auto tsResult = ctx->stream->getTimestamp(CLOCK_MONOTONIC);
    if (!tsResult || tsResult.value().position <= 0) {
        /** Timestamp not yet available — estimate from frames written minus buffer depth. */
        const int32_t bufFrames = ctx->stream->getBufferSizeInFrames();
        const int64_t estimated = framesWritten - bufFrames;
        return (estimated > 0 && ctx->sampleRate > 0)
               ? (estimated * 1000000LL / ctx->sampleRate)
               : -1L;
    }

    const int64_t presentedFrames = tsResult.value().position;
    const int64_t presentationTimeNanos = tsResult.value().timestamp;

    /**
     * Extrapolate forward from the last known presented-frame timestamp to now,
     * so the reported position advances smoothly even between callbacks.
     */
    struct timespec ts{};
    clock_gettime(CLOCK_MONOTONIC, &ts);
    const int64_t nowNanos = static_cast<int64_t>(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
    const int64_t elapsedNanos = nowNanos - presentationTimeNanos;
    const int64_t extraFrames = (elapsedNanos > 0 && ctx->sampleRate > 0)
                                ? (elapsedNanos * ctx->sampleRate / 1000000000LL)
                                : 0;

    int64_t currentFrames = presentedFrames + extraFrames;
    if (currentFrames > framesWritten) currentFrames = framesWritten;
    if (currentFrames < 0) currentFrames = 0;

    return (ctx->sampleRate > 0) ? (currentFrames * 1000000LL / ctx->sampleRate) : -1L;
}

/**
 * Gracefully pauses the stream without tearing it down. Safe to restart via [nativeOboeStart].
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeOboeCreate].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboePause(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return;

    ctx->running.store(false);

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return;

    // Use requestPause instead of requestStop
    const oboe::Result result = ctx->stream->requestPause();
    if (result != oboe::Result::OK) {
        OBOE_LOGW("nativeOboePause: requestPause returned (%s)",
                  oboe::convertToText(result));
    }
    OBOE_LOGI("Oboe stream paused");
}

/**
 * Gracefully stops the stream without closing it. Safe to restart via [nativeOboeStart].
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeOboeCreate].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeStop(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return;

    ctx->running.store(false);

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return;

    // Pause and flush first so up to 200 ms of queued audio from the old position is
    // dropped instead of played out (stop is only used by the seek/skip flush).
    if (ctx->stream->pause(100'000'000LL) == oboe::Result::OK) {
        ctx->stream->flush(100'000'000LL);
    }
    const oboe::Result result = ctx->stream->requestStop();
    if (result != oboe::Result::OK) {
        OBOE_LOGW("nativeOboeStop: requestStop returned (%s)",
                  oboe::convertToText(result));
    }
    OBOE_LOGI("Oboe stream stopped");
}

/**
 * Stops, closes, and frees all resources owned by the [OboeContext], including
 * the float→integer [OboeContext::conversionBuffer].
 *
 * Sets [OboeContext::destroyed] before taking the lock so any disconnect-recovery
 * thread that is mid-flight notices and backs off instead of resurrecting or
 * touching a stream that is being torn down.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeOboeCreate].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeDestroy(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return;

    ctx->destroyed.store(true, std::memory_order_release);
    ctx->running.store(false);

    std::shared_ptr<oboe::AudioStream> stream;
    {
        std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kRecoveryLockTimeout);
        if (lock.owns_lock()) {
            stream = ctx->stream;
            ctx->stream.reset();
        } else {
            OBOE_LOGE("nativeOboeDestroy: could not acquire stream lock in time — "
                      "releasing context without closing the stream");
        }
    }

    if (stream) {
        stream->requestStop();
        stream->close();
    }

    releaseOboeContext(ctx);
}

/**
 * The output device the open stream really plays on (oboe::AudioStream::getDeviceId, the same id
 * as Android's AudioDeviceInfo.getId()), for Audio Info. 0 when unknown or no stream is open.
 */
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_processors_OboeOutputProcessor_nativeOboeGetDeviceId(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<OboeContext *>(handle);
    if (!ctx) return 0;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return 0;
    return static_cast<jint>(ctx->stream->getDeviceId());
}

} // extern "C"

