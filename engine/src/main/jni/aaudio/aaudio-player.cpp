/**
 * @file aaudio-player.cpp
 * @brief AAudio output stream implementation for the MadMax DSP engine.
 *
 *
 * JNI surface:
 *   [nativeAaudioCreate]          — open stream; accepts [useSafeBuffers].
 *   [nativeAaudioStart]           — request start.
 *   [nativeAaudioWrite]           — write float PCM; converts to the stream's integer format if it has one.
 *   [nativeAaudioGetLatencyMs]    — timestamp-based latency estimate.
 *   [nativeAaudioGetActualFormat] — returns the HAL-negotiated format constant.
 *   [nativeAaudioStop]            — request stop without closing.
 *   [nativeAaudioDestroy]         — stop, close, free.
 *
 * @author Hamza417
 */

#include <jni.h>
#include <android/log.h>
#include <aaudio/AAudio.h>
#include <cstdlib>
#include <cstring>
#include <chrono>
#include <mutex>
#include <thread>

#include "aaudio-player.h"
#include "../output/pcm_convert.h"

#if defined(__ARM_NEON) || defined(__ARM_NEON__)
#include <arm_neon.h>
#define AAUDIO_NEON_ENABLED 1
#else
#define AAUDIO_NEON_ENABLED 0
#endif

#define AAUDIO_TAG  "MadMaxAaudio"
#define AAUDIO_LOGE(...) __android_log_print(ANDROID_LOG_ERROR, AAUDIO_TAG, __VA_ARGS__)
#define AAUDIO_LOGI(...) __android_log_print(ANDROID_LOG_INFO,  AAUDIO_TAG, __VA_ARGS__)
#define AAUDIO_LOGW(...) __android_log_print(ANDROID_LOG_WARN,  AAUDIO_TAG, __VA_ARGS__)

namespace {
/**
 * How long any JNI entry point will wait to acquire [AaudioContext::streamMutex]
 * before giving up and returning a "not ready" result. Kept short so a stuck
 * recovery thread (or any other bug) can never block the audio thread or a
 * Kotlin caller — this is the key property that prevents the whole-app freeze
 * that used to happen when a phone call disconnected the stream.
 */
    constexpr auto kLockTimeout = std::chrono::milliseconds(50);

/** Longer timeout used only by the recovery thread itself and by destroy(). */
    constexpr auto kRecoveryLockTimeout = std::chrono::milliseconds(1000);

    void aaudioErrorCallback(AAudioStream *stream, void *userData, aaudio_result_t error);

    /** Frees [ctx] once both the Kotlin handle and any recovery thread have released it. */
    void releaseAaudioContext(AaudioContext *ctx) {
        if (ctx->refCount.fetch_sub(1, std::memory_order_acq_rel) == 1) {
            free(ctx->conversionBuffer);
            ctx->conversionBuffer = nullptr;
            free(ctx->inputBuffer);
            ctx->inputBuffer = nullptr;
            delete ctx;
            AAUDIO_LOGI("AaudioContext destroyed");
        }
    }
}  // namespace

/** The AAudio format for a requested bit depth (0 = float). */
static aaudio_format_t aaudioFormatFor(int32_t bits) {
    switch (bits) {
        case 16: return AAUDIO_FORMAT_PCM_I16;
        case 24: return AAUDIO_FORMAT_PCM_I24_PACKED;
        case 32: return AAUDIO_FORMAT_PCM_I32;
        default: return AAUDIO_FORMAT_PCM_FLOAT;
    }
}

/** Bits of an AAudio format: 0 float, 16/24/32 integer, -1 unknown. */
static int32_t aaudioBitsOf(aaudio_format_t format) {
    switch (format) {
        case AAUDIO_FORMAT_PCM_FLOAT: return 0;
        case AAUDIO_FORMAT_PCM_I16: return 16;
        case AAUDIO_FORMAT_PCM_I24_PACKED: return 24;
        case AAUDIO_FORMAT_PCM_I32: return 32;
        default: return -1;
    }
}

/**
 * Builds and opens a brand new AAudio stream using the parameters already stored
 * on [ctx] (sampleRate / channelCount / safeBufferMode), registers the disconnect
 * error callback on it, and sizes its buffer the same way [nativeAaudioCreate]
 * originally did.
 *
 * Does **not** touch `ctx->stream` itself — callers (both the initial create and
 * the disconnect-recovery path) are responsible for swapping it in under
 * [AaudioContext::streamMutex]. This separation is what lets recovery build the
 * replacement stream *before* taking the lock, so the lock is only ever held for
 * the brief pointer-swap, not for the whole (possibly slow) reopen.
 *
 * @return The freshly opened stream (caller takes ownership), or nullptr on failure.
 */
static AAudioStream *openAaudioStream(AaudioContext *ctx, aaudio_format_t *outFormat) {
    AAudioStreamBuilder *builder = nullptr;
    aaudio_result_t result = AAudio_createStreamBuilder(&builder);
    if (result != AAUDIO_OK) {
        AAUDIO_LOGE("openAaudioStream: AAudio_createStreamBuilder failed (%d)", result);
        return nullptr;
    }

    AAudioStreamBuilder_setSampleRate(builder, ctx->sampleRate);
    AAudioStreamBuilder_setChannelCount(builder, ctx->channelCount);
    AAudioStreamBuilder_setUsage(builder, AAUDIO_USAGE_MEDIA);
    AAudioStreamBuilder_setContentType(builder, AAUDIO_CONTENT_TYPE_MUSIC);
    AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setErrorCallback(builder, aaudioErrorCallback, ctx);
    // Ask for room for twice the target queue; the platform may still give less.
    AAudioStreamBuilder_setBufferCapacityInFrames(builder, static_cast<int32_t>(
            (static_cast<int64_t>(ctx->sampleRate) * ctx->targetMs * 2) / 1000));

    AAudioStream *stream = nullptr;
    auto tryOpen = [&](aaudio_format_t format) {
        AAudioStreamBuilder_setFormat(builder, format);
        stream = nullptr;
        if (ctx->safeBufferMode) {
            AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_NONE);
            AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_SHARED);
            result = AAudioStreamBuilder_openStream(builder, &stream);
        } else {
            AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
            AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_EXCLUSIVE);
            result = AAudioStreamBuilder_openStream(builder, &stream);
            if (result != AAUDIO_OK) {
                AAUDIO_LOGW("openAaudioStream: exclusive open failed (%d), retrying shared", result);
                AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_SHARED);
                result = AAudioStreamBuilder_openStream(builder, &stream);
            }
        }
    };

    const aaudio_format_t wanted = aaudioFormatFor(ctx->requestedBits);
    tryOpen(wanted);
    if ((result != AAUDIO_OK || !stream) && wanted != AAUDIO_FORMAT_PCM_FLOAT) {
        // Integer formats other than 16-bit need Android 12, and some phones refuse them.
        AAUDIO_LOGW("openAaudioStream: format %d refused (%d), opening float instead",
                    static_cast<int>(wanted), result);
        tryOpen(AAUDIO_FORMAT_PCM_FLOAT);
    }

    AAudioStreamBuilder_delete(builder);

    if (result != AAUDIO_OK || !stream) {
        AAUDIO_LOGE("openAaudioStream: stream open failed (%d)", result);
        return nullptr;
    }

    *outFormat = AAudioStream_getFormat(stream);
    if (*outFormat != wanted) {
        AAUDIO_LOGW("openAaudioStream: asked for format=%d, stream opened with format=%d",
                    static_cast<int>(wanted), static_cast<int>(*outFormat));
    }

    const int32_t burstFrames = AAudioStream_getFramesPerBurst(stream);
    const int32_t actualSampleRate = AAudioStream_getSampleRate(stream);
    // Same rule as core OutputBuffer.frames: whole bursts, at least two, capped.
    const int32_t targetFrames = static_cast<int32_t>(
            (static_cast<int64_t>(actualSampleRate) * ctx->targetMs) / 1000);
    int32_t finalFrames;
    if (burstFrames > 0) {
        int32_t bursts = (targetFrames + burstFrames - 1) / burstFrames;
        if (bursts < 2) bursts = 2;
        finalFrames = bursts * burstFrames;
    } else {
        finalFrames = targetFrames > 0 ? targetFrames : 1;
    }
    const int32_t maxCapacity = AAudioStream_getBufferCapacityInFrames(stream);
    if (maxCapacity > 0 && finalFrames > maxCapacity) finalFrames = maxCapacity;
    AAudioStream_setBufferSizeInFrames(stream, finalFrames);

    AAUDIO_LOGI("AAudio stream (re)opened — sampleRate=%d (actual=%d), channels=%d, "
                "format=%d, safeMode=%d, burstFrames=%d, bufferFrames=%d",
                ctx->sampleRate, actualSampleRate, ctx->channelCount,
                static_cast<int>(*outFormat), ctx->safeBufferMode ? 1 : 0,
                burstFrames, finalFrames);

    return stream;
}

namespace {

/**
 * Runs on a detached background thread in response to [aaudioErrorCallback]. Closes
 * the now-dead stream and opens a fresh replacement, swapping it into [ctx->stream]
 * under [AaudioContext::streamMutex] only for the brief pointer-assignment — never
 * while the (potentially slow) HAL open call itself is in flight.
 *
 * Guarded by [AaudioContext::recovering] so a burst of extra error callbacks (AAudio
 * can fire more than one in quick succession) only triggers one reopen at a time, and
 * by [AaudioContext::destroyed] so a reopen that races against [nativeAaudioDestroy]
 * backs off instead of resurrecting a stream nobody owns anymore.
 */
    void recoverAaudioStream(AaudioContext *ctx) {
        if (ctx->destroyed.load()) return;

        bool expected = false;
        if (!ctx->recovering.compare_exchange_strong(expected, true)) {
            return; // Another recovery is already in flight.
        }

        AAudioStream *oldStream = nullptr;
        {
            std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kRecoveryLockTimeout);
            if (!lock.owns_lock() || ctx->destroyed.load()) {
                AAUDIO_LOGE("recoverAaudioStream: could not safely detach old stream — aborting");
                ctx->recovering.store(false);
                return;
            }
            oldStream = ctx->stream;
            ctx->stream = nullptr;
            ctx->running.store(false);
        }

        if (oldStream) {
            // The AAudio docs are explicit that requestStop()/close() must not be called
            // from inside the error callback itself — but we are on our own dedicated
            // thread here, so this is safe.
            AAudioStream_requestStop(oldStream);
            AAudioStream_close(oldStream);
        }

        aaudio_format_t newFormat = AAUDIO_FORMAT_PCM_FLOAT;
        AAudioStream *newStream = ctx->destroyed.load() ? nullptr : openAaudioStream(ctx,
                                                                                     &newFormat);

        std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kRecoveryLockTimeout);
        if (!lock.owns_lock() || ctx->destroyed.load()) {
            if (newStream) {
                AAudioStream_requestStop(newStream);
                AAudioStream_close(newStream);
            }
            ctx->recovering.store(false);
            return;
        }

        if (newStream) {
            ctx->stream = newStream;
            ctx->actualFormat = newFormat;
            AAUDIO_LOGI("recoverAaudioStream: stream successfully reopened after disconnect");
        } else {
            AAUDIO_LOGE("recoverAaudioStream: reopen failed — route stays silent until the "
                        "next configure() call recreates it from the Kotlin side");
        }
        ctx->recovering.store(false);
    }

/**
 * Fired by AAudio on its own internal thread when the stream is disconnected —
 * most commonly because a phone call (or other higher-priority client) forced the
 * audio HAL to tear down our exclusive low-latency stream. This is what used to
 * leave the app frozen: every later call into the dead handle either failed
 * silently or blocked, and nothing ever told the Kotlin side to recreate it.
 *
 * Per AAudio's threading rules we must not call requestStop()/close() on the
 * stream from directly within this callback, so all we do here is flip the
 * running flag and hand off to [recoverAaudioStream] on a detached thread.
 */
    void aaudioErrorCallback(AAudioStream * /*stream*/, void *userData, aaudio_result_t error) {
        auto *ctx = static_cast<AaudioContext *>(userData);
        if (!ctx || ctx->destroyed.load(std::memory_order_acquire)) return;
        AAUDIO_LOGW("aaudioErrorCallback: stream error %d — scheduling recovery", error);
        ctx->running.store(false);
        ctx->refCount.fetch_add(1, std::memory_order_acq_rel);
        try {
            std::thread([ctx]() {
                recoverAaudioStream(ctx);
                releaseAaudioContext(ctx);
            }).detach();
        } catch (...) {
            AAUDIO_LOGE("aaudioErrorCallback: failed to spawn recovery thread");
            releaseAaudioContext(ctx);
        }
    }

}  // namespace

extern "C" {

/**
 * Opens an AAudio output stream and allocates an [AaudioContext].
 *
 * When [useSafeBuffers] is false (normal / wired output):
 *   - [AAUDIO_PERFORMANCE_MODE_LOW_LATENCY] with [AAUDIO_SHARING_MODE_EXCLUSIVE]
 *     (falls back to SHARED on failure), buffer = 2× burst size.
 *
 * When [useSafeBuffers] is true (Bluetooth output detected by caller):
 *   - [AAUDIO_PERFORMANCE_MODE_NONE] with [AAUDIO_SHARING_MODE_SHARED],
 *     buffer = 8× burst size to prevent BT stack starvation.
 *
 * Also registers [aaudioErrorCallback] so a later forced disconnect (e.g. a phone
 * call taking over the HAL) triggers automatic stream recovery instead of leaving
 * every subsequent call stuck against a dead handle.
 *
 * @param env          JNI environment pointer.
 * @param thiz         Calling object (unused).
 * @param sampleRate   Target sample rate in Hz.
 * @param channelCount Number of interleaved output channels (1 or 2).
 * @param useSafeBuffers When [JNI_TRUE], use Bluetooth-safe performance mode and buffer sizing.
 * @return Opaque pointer to [AaudioContext] cast to jlong, or 0 on failure.
 */
/**
 * Turns dither on for this stream's integer conversion with [type] (core Dither.TYPE_*), or off
 * with -1. Takes effect at the next write; a 32-bit or float stream is never dithered.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioSetDither(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle, jint type) {
    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return;
    ctx->ditherType.store(type >= 0 ? static_cast<int32_t>(type) : -1, std::memory_order_relaxed);
}

JNIEXPORT jlong JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioCreate(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jint sampleRate, jint channelCount, jboolean useSafeBuffers, jint targetMs,
        jint pcmBits) {

    auto *ctx = new(std::nothrow) AaudioContext();
    if (!ctx) {
        AAUDIO_LOGE("nativeAaudioCreate: context allocation failed");
        return 0L;
    }

    ctx->sampleRate = static_cast<int32_t>(sampleRate);
    ctx->channelCount = static_cast<int32_t>(channelCount);
    ctx->safeBufferMode = (useSafeBuffers == JNI_TRUE);
    ctx->targetMs = targetMs > 0 ? static_cast<int32_t>(targetMs) : 200;
    ctx->running.store(false);
    ctx->latencyMs = -1;
    ctx->stream = nullptr;
    ctx->conversionBuffer = nullptr;
    ctx->conversionBufferBytes = 0;
    ctx->inputBuffer = nullptr;
    ctx->inputBufferBytes = 0;
    ctx->requestedBits = (pcmBits == 16 || pcmBits == 24 || pcmBits == 32) ? pcmBits : 0;
    ctx->actualFormat = AAUDIO_FORMAT_PCM_FLOAT;

    AAudioStream *stream = openAaudioStream(ctx, &ctx->actualFormat);
    if (!stream) {
        ctx->destroyed.store(true, std::memory_order_release);
        releaseAaudioContext(ctx);
        return 0L;
    }
    ctx->stream = stream;

    // Allocate the write buffers now, not on the first blocks of playback: room for 8192 frames
    // (the mixer writes 1024). A bigger block still grows them once. Failure is not fatal here:
    // the write then tries again.
    const size_t preallocSamples = static_cast<size_t>(8192) * static_cast<size_t>(ctx->channelCount);
    madmax_pcm::ensure(ctx->inputBuffer, ctx->inputBufferBytes, preallocSamples * sizeof(jfloat));
    if (ctx->actualFormat != AAUDIO_FORMAT_PCM_FLOAT) {
        madmax_pcm::ensure(ctx->conversionBuffer, ctx->conversionBufferBytes, preallocSamples * 4);
    }

    return reinterpret_cast<jlong>(ctx);
}

/**
 * Requests the AAudio stream to start.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeAaudioCreate].
 * @return [JNI_TRUE] when started successfully; [JNI_FALSE] otherwise.
 */
JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioStart(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return JNI_FALSE;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return JNI_FALSE;

    const aaudio_result_t result = AAudioStream_requestStart(ctx->stream);
    if (result != AAUDIO_OK) {
        AAUDIO_LOGE("nativeAaudioStart: requestStart failed (%d)", result);
        return JNI_FALSE;
    }

    ctx->running.store(true);
    AAUDIO_LOGI("AAudio stream started (safeBufferMode=%d)", ctx->safeBufferMode ? 1 : 0);
    return JNI_TRUE;
}

/**
 * Writes interleaved float32 PCM frames to the AAudio stream.
 *
 * **Format dispatch:** if [AaudioContext::actualFormat] is an integer format
 * (16, 24 packed or 32-bit), the float input is converted with
 * madmax_pcm::convert (output/pcm_convert.h) before the [AAudioStream_write] call. The conversion
 * scratch buffer ([AaudioContext::conversionBuffer]) is grown via [realloc]
 * only when the incoming block size exceeds the previous maximum; in steady
 * state no allocation occurs.
 *
 * **Blocking on purpose:** the write waits (up to [kTimeoutNanos]) for the
 * hardware to have room, which is what keeps playback smooth and gap-free.
 * If the stream has been disconnected (e.g. mid phone-call) and a recovery is
 * in flight, [streamMutex] simply fails to lock within [kLockTimeout] and this
 * returns 0 immediately rather than touching the dead/being-replaced handle —
 * ExoPlayer will retry the same buffer on the next cycle, and once recovery
 * finishes [AAudioOutputProcessor.isRunning] reflects the new stream so
 * [MadMaxAudioSink] auto-restarts it.
 *
 * @param env       JNI environment pointer.
 * @param thiz      Calling object (unused).
 * @param handle    Opaque pointer from [nativeAaudioCreate].
 * @param pcmBuffer Interleaved float PCM; length = numFrames × channelCount.
 * @return Number of samples actually accepted by the hardware buffer (may be
 *         less than the input length, or 0 if the buffer is currently full or
 *         the stream is mid-recovery), or -1 if the stream reported an error.
 */
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioWrite(
        JNIEnv *env, jobject /*thiz*/,
        jlong handle, jfloatArray pcmBuffer, jint length) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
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
        AAUDIO_LOGE("write: out of memory for %d samples", totalSamples);
        return -1;
    }
    auto *buf = static_cast<jfloat *>(ctx->inputBuffer);
    env->GetFloatArrayRegion(pcmBuffer, 0, totalSamples, buf);

    static constexpr int64_t kTimeoutNanos = 100'000'000LL; // 100 ms
    jint framesWritten = 0;

    if (ctx->actualFormat == AAUDIO_FORMAT_PCM_FLOAT) {
        /** Fast path: HAL accepted float — write directly with no conversion. */
        const aaudio_result_t written =
                AAudioStream_write(ctx->stream, buf, numFrames, kTimeoutNanos);
        if (written < 0) {
            if (written == AAUDIO_ERROR_DISCONNECTED) {
                AAUDIO_LOGW("nativeAaudioWrite: stream disconnected — recovery will handle it");
                ctx->running.store(false);
            } else {
                AAUDIO_LOGE("nativeAaudioWrite: float write error (%d)", written);
            }
            framesWritten = -1;
        } else {
            framesWritten = written;
        }
    } else {
        /**
         * Conversion path: the stream is 16, 24 (packed) or 32-bit integer. The scratch
         * buffer only grows when a block is bigger than before (steady state: no allocation).
         * 16- and 24-bit get the user's dither when it is on (32-bit never needs it).
         */
        const int32_t bits = aaudioBitsOf(ctx->actualFormat);
        const int32_t width = madmax_pcm::bytesPerSample(bits);
        if (width == 0 || !madmax_pcm::ensure(ctx->conversionBuffer, ctx->conversionBufferBytes,
                                              static_cast<size_t>(totalSamples) * width)) {
            AAUDIO_LOGE("nativeAaudioWrite: can't convert to format %d (%d samples)",
                        static_cast<int>(ctx->actualFormat), totalSamples);
            return -1;
        }

        // Dither follows the stream that really opened (16 or 24 bits), with the user's type.
        const int32_t ditherType = ctx->ditherType.load(std::memory_order_relaxed);
        madmax_pcm::convert(buf, ctx->conversionBuffer, totalSamples, bits, ctx->channelCount,
                            ditherType >= 0 ? &ctx->ditherer : nullptr, ditherType,
                            ctx->sampleRate);

        const aaudio_result_t written =
                AAudioStream_write(ctx->stream, ctx->conversionBuffer, numFrames, kTimeoutNanos);
        if (written < 0) {
            if (written == AAUDIO_ERROR_DISCONNECTED) {
                AAUDIO_LOGW("nativeAaudioWrite: stream disconnected — recovery will handle it");
                ctx->running.store(false);
            } else {
                AAUDIO_LOGE("nativeAaudioWrite: integer write error (%d)", written);
            }
            framesWritten = -1;
        } else {
            framesWritten = written;
        }
    }


    if (framesWritten < 0) return -1;
    return framesWritten * ctx->channelCount;
}

/**
 * Returns the HAL-negotiated PCM format constant for this stream.
 *
 * Callers can compare the returned value against [AAUDIO_FORMAT_PCM_FLOAT] (2)
 * and [AAUDIO_FORMAT_PCM_I16] (1) to log or report the actual output format.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeAaudioCreate].
 * @return The [aaudio_format_t] constant, cast to jint; -1 if the handle is invalid.
 */
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioGetActualFormat(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return -1;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return -1;
    return static_cast<jint>(ctx->actualFormat);
}

/**
 * Returns whether the stream is currently started and running, straight from the
 * native [AaudioContext::running] flag.
 *
 * This is the single source of truth [AAudioOutputProcessor.isRunning] delegates
 * to on the Kotlin side. Tying it to live native state (instead of a Kotlin-side
 * cached boolean) is what lets [MadMaxAudioSink]'s existing
 * `if (!isPaused && !stream.isRunning) stream.start()` auto-restart check in
 * `handleBuffer` notice — on its own, with no extra plumbing — that a disconnect
 * happened and automatically resume playback once recovery has reopened the
 * stream, instead of staying silently stuck forever.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeAaudioCreate].
 */
JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioIsRunning(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return JNI_FALSE;
    return ctx->running.load() ? JNI_TRUE : JNI_FALSE;
}

/**
 * Returns the estimated output latency in milliseconds.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeAaudioCreate].
 * @return Estimated latency in ms, or -1 if unavailable.
 */
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioGetLatencyMs(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return -1;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream || !ctx->running.load()) return -1;

    const int64_t framesWritten = AAudioStream_getFramesWritten(ctx->stream);
    int64_t presentedFrames = 0;
    int64_t presentationTimeNanos = 0;

    const aaudio_result_t result = AAudioStream_getTimestamp(
            ctx->stream, CLOCK_MONOTONIC, &presentedFrames, &presentationTimeNanos);

    if (result != AAUDIO_OK || framesWritten <= 0) {
        const int32_t bufFrames = AAudioStream_getBufferSizeInFrames(ctx->stream);
        ctx->latencyMs = (ctx->sampleRate > 0 && bufFrames > 0)
                         ? static_cast<int32_t>(bufFrames * 1000LL / ctx->sampleRate)
                         : -1;
        return ctx->latencyMs;
    }

    const int64_t framesInFlight = framesWritten - presentedFrames;
    ctx->latencyMs = (ctx->sampleRate > 0 && framesInFlight > 0)
                     ? static_cast<int32_t>(framesInFlight * 1000LL / ctx->sampleRate)
                     : 0;
    return ctx->latencyMs;
}

/**
 * Buffer layout for Audio Info: {bufferSizeFrames, framesPerBurst, capacityFrames, sampleRate},
 * written into the caller's [out] (at least 6 ints, reused every call: no allocation on the
 * mixer thread). Returns false, leaving [out] alone, when the stream is not open.
 */
JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioReadBufferInfo(
        JNIEnv *env, jobject /*thiz*/, jlong handle, jintArray out) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx || !out || env->GetArrayLength(out) < 6) return JNI_FALSE;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return JNI_FALSE;

    // Then the underrun (xrun) count since the stream opened, then the stream's format
    // (0 float, 16/24/32 integer, -1 unknown).
    const jint values[6] = {
            AAudioStream_getBufferSizeInFrames(ctx->stream),
            AAudioStream_getFramesPerBurst(ctx->stream),
            AAudioStream_getBufferCapacityInFrames(ctx->stream),
            AAudioStream_getSampleRate(ctx->stream),
            AAudioStream_getXRunCount(ctx->stream),
            aaudioBitsOf(AAudioStream_getFormat(ctx->stream))
    };
    env->SetIntArrayRegion(out, 0, 6, values);
    return JNI_TRUE;
}

/**
 * Returns the estimated playback position in microseconds by asking AAudio for the
 * most recently presented frame and its wall-clock timestamp, then extrapolating
 * forward to the current moment. This gives a smooth, low-jitter position that
 * ExoPlayer can use for seeking and progress display.
 *
 * Falls back to a buffer-depth estimate when the timestamp API is unavailable
 * (e.g., during the first few milliseconds after a stream is started).
 *
 * @param env         JNI environment pointer.
 * @param thiz        Calling object (unused).
 * @param handle      Opaque pointer from [nativeAaudioCreate].
 * @param sourceEnded JNI_TRUE when the source has finished delivering data.
 * @return Playback position in microseconds, or -1 if the stream is not ready.
 */
JNIEXPORT jlong JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioGetPlaybackPositionUs(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle, jboolean sourceEnded) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return -1L;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return -1L;

    const int64_t framesWritten = AAudioStream_getFramesWritten(ctx->stream);
    if (framesWritten <= 0) return -1L;

    int64_t presentedFrames = 0;
    int64_t presentationTimeNanos = 0;
    const aaudio_result_t tsResult = AAudioStream_getTimestamp(
            ctx->stream, CLOCK_MONOTONIC, &presentedFrames, &presentationTimeNanos);

    if (tsResult != AAUDIO_OK || presentedFrames <= 0) {
        /** Timestamp not yet available — estimate from frames written minus buffer depth. */
        const int32_t bufFrames = AAudioStream_getBufferSizeInFrames(ctx->stream);
        const int64_t estimated = framesWritten - bufFrames;
        return (estimated > 0 && ctx->sampleRate > 0)
               ? (estimated * 1000000LL / ctx->sampleRate)
               : -1L;
    }

    /**
     * Interpolate from the last known presentation timestamp to "right now".
     * The HAL tells us "frame N was at the speakers at time T". We find out
     * how much time has passed since T and add those extra frames on top.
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
 * Gracefully pauses the stream without tearing it down or flushing the buffers.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeAaudioCreate].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioPause(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return;

    ctx->running.store(false);

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return;

    // Use requestPause instead of requestStop to avoid HAL teardown latency
    const aaudio_result_t result = AAudioStream_requestPause(ctx->stream);
    if (result != AAUDIO_OK) {
        AAUDIO_LOGW("nativeAaudioPause: requestPause returned (%d)", result);
    }
    AAUDIO_LOGI("AAudio stream paused");
}

/**
 * Gracefully stops the stream without closing it.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeAaudioCreate].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioStop(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return;

    ctx->running.store(false);

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return;

    // Pause and flush first so up to 200 ms of queued audio from the old position is
    // dropped instead of played out (stop is only used by the seek/skip flush).
    if (AAudioStream_requestPause(ctx->stream) == AAUDIO_OK) {
        aaudio_stream_state_t next = AAUDIO_STREAM_STATE_UNINITIALIZED;
        AAudioStream_waitForStateChange(ctx->stream, AAUDIO_STREAM_STATE_PAUSING, &next,
                                        100'000'000LL);
        if (next == AAUDIO_STREAM_STATE_PAUSED) AAudioStream_requestFlush(ctx->stream);
    }
    const aaudio_result_t result = AAudioStream_requestStop(ctx->stream);
    if (result != AAUDIO_OK) {
        AAUDIO_LOGW("nativeAaudioStop: requestStop returned (%d)", result);
    }
    AAUDIO_LOGI("AAudio stream stopped");
}

/**
 * Stops, closes, and frees all resources owned by the [AaudioContext], including
 * the float→integer [AaudioContext::conversionBuffer].
 *
 * Sets [AaudioContext::destroyed] before taking the lock so any disconnect-recovery
 * thread that is mid-flight (see [recoverAaudioStream]) notices and backs off
 * instead of resurrecting or touching a stream that is being torn down.
 *
 * @param env    JNI environment pointer.
 * @param thiz   Calling object (unused).
 * @param handle Opaque pointer from [nativeAaudioCreate].
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioDestroy(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return;

    ctx->destroyed.store(true, std::memory_order_release);
    ctx->running.store(false);

    AAudioStream *stream = nullptr;
    {
        std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kRecoveryLockTimeout);
        if (lock.owns_lock()) {
            stream = ctx->stream;
            ctx->stream = nullptr;
        } else {
            AAUDIO_LOGE("nativeAaudioDestroy: could not acquire stream lock in time — "
                        "releasing context without closing the stream (will be reclaimed by "
                        "the OS on process exit if this ever happens)");
        }
    }

    if (stream) {
        AAudioStream_requestStop(stream);
        AAudioStream_close(stream);
    }

    releaseAaudioContext(ctx);
}

/**
 * The output device the open stream really plays on (AAudioStream_getDeviceId, the same id as
 * Android's AudioDeviceInfo.getId()), for Audio Info. 0 when unknown or no stream is open.
 */
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_processors_AAudioOutputProcessor_nativeAaudioGetDeviceId(
        JNIEnv * /*env*/, jobject /*thiz*/, jlong handle) {

    auto *ctx = reinterpret_cast<AaudioContext *>(handle);
    if (!ctx) return 0;

    std::unique_lock<std::timed_mutex> lock(ctx->streamMutex, kLockTimeout);
    if (!lock.owns_lock() || !ctx->stream) return 0;
    return static_cast<jint>(AAudioStream_getDeviceId(ctx->stream));
}

} // extern "C"

