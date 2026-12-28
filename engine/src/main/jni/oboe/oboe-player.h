/**
 * @file oboe-player.h
 * @brief Oboe output stream context for the MadMax DSP engine.
 *
 * Defines [OboeContext], the aggregate state for one Oboe output stream.
 *
 * Oboe is Google's C++ audio library that sits transparently on top of both
 * AAudio (API 26+) and OpenSL ES (older devices). At runtime Oboe picks the
 * best available backend automatically, so callers do not need to branch on
 * Android version at all.
 *
 * Two important correctness properties guaranteed by [oboe-player.cpp]:
 *
 * 1. **Format fallback safety.** [oboe::AudioFormat::Float] is only a hint; the
 *    HAL or Oboe's internal resampler may negotiate [oboe::AudioFormat::I16].
 *    After opening the stream the implementation reads the actual format via
 *    [stream->getFormat()] and stores it in [actualFormat]. The write path in
 *    [nativeOboeWrite] inspects this field and performs a NEON-accelerated
 *    float→int16 conversion when necessary, so callers always hand over
 *    [FloatArray] data regardless of what the HAL accepted.
 *
 * 2. **Bluetooth buffer-starvation prevention.** When [safeBufferMode] is true
 *    (set by the Kotlin caller when a Bluetooth output device is detected) the
 *    stream is opened with [oboe::PerformanceMode::None] and a larger buffer
 *    to accommodate the Bluetooth stack's latency.
 *
 * @author Hamza417
 */

#pragma once

#include "oboe/Oboe.h"
#include <atomic>
#include <cstddef>
#include <cstdint>
#include "../output/dither.h"
#include <memory>
#include <mutex>
#include <string>

/**
 * Aggregate state for a single Oboe output stream.
 *
 * One [OboeContext] is heap-allocated per [nativeOboeCreate] call and freed by
 * [nativeOboeDestroy]. The opaque pointer is handed to Kotlin as a jlong handle.
 *
 * **Disconnect recovery:** Exclusive low-latency Oboe/AAudio streams are forcibly
 * disconnected by the audio HAL when a higher-priority client needs the DSP —
 * most notably an incoming/outgoing phone call. This is distinct from a normal
 * audio-focus loss (another app ducking/pausing us), which never disconnects the
 * stream. Without handling this, every later call into the dead stream handle
 * (start/pause/write) either fails silently or — on some HALs — blocks forever,
 * which is what causes the whole app to freeze until force-closed. [errorCallback]
 * plus [streamMutex] let the native layer detect the disconnect (via Oboe's
 * [oboe::AudioStreamErrorCallback::onErrorAfterClose]) and transparently reopen a
 * fresh stream on a background thread, with every Kotlin-facing entry point using
 * a bounded try-lock so it can never hang even if recovery itself is slow or stuck.
 *
 * @author Hamza417
 */
struct OboeContext {
    /** The underlying Oboe audio output stream. Null when not open. */
    std::shared_ptr<oboe::AudioStream> stream;

    /** Sample rate in Hz the stream was opened with. */
    int32_t sampleRate;

    /** Number of interleaved audio channels (1 = mono, 2 = stereo). */
    int32_t channelCount;

    /**
     * The PCM format Oboe / the HAL actually negotiated after opening the stream.
     * May differ from [oboe::AudioFormat::Float] when the HAL or driver layer
     * rejects float and the builder falls back to [oboe::AudioFormat::I16].
     * [nativeOboeWrite] consults this field to decide whether conversion is needed.
     */
    oboe::AudioFormat actualFormat;

    /**
     * Which audio API Oboe chose at runtime (AAudio or OpenSL ES).
     * Stored as a string so it can be returned cheaply to Kotlin for display.
     */
    std::string actualApiName;

    /**
     * When true the stream was opened with [oboe::PerformanceMode::None] and a
     * larger buffer to accommodate Bluetooth audio latency. When false the stream
     * uses [oboe::PerformanceMode::LowLatency] for the direct-to-HAL fast path.
     */
    bool safeBufferMode;

    /** Queue length to aim for, in milliseconds (see core OutputBuffer). */
    int32_t targetMs;

    /** When true, Oboe is told to use its OpenSL ES backend instead of choosing. */
    bool forceOpenSl;

    /**
     * Heap scratch buffer used by [nativeOboeWrite] to convert float to the integer format
     * the stream opened with (16, 24 packed or 32-bit). Null before the first integer write.
     */
    void *conversionBuffer;

    /** Current size of [conversionBuffer] in bytes. */
    size_t conversionBufferBytes;

    /**
     * Copy of the caller's float block (GetFloatArrayRegion), reused by every write. It replaced
     * GetFloatArrayElements, which on ART copies a movable array into newly allocated memory on
     * every call. Preallocated in create; grows only for a bigger block than ever before.
     */
    void *inputBuffer;

    /** Current size of [inputBuffer] in bytes. */
    size_t inputBufferBytes;

    /** Format MadMax asks for: 0 = float, 16/24/32 = integer (core OutputPcmFormat). */
    int32_t requestedBits;

    /**
     * Dither for a 16- or 24-bit integer stream (output/dither.h), used only by the write
     * thread. [ditherType] is the user's type, or -1 when dither is off; Kotlin sets it with
     * nativeSetDither and the write thread reads it once per block.
     */
    madmax_dither::Ditherer ditherer;
    std::atomic<int32_t> ditherType{-1};

    /** True after the stream is successfully started; cleared by [nativeOboeStop]. */
    std::atomic<bool> running;

    /**
     * Most recently measured output latency in milliseconds.
     * Updated by [nativeOboeGetLatencyMs]; -1 when unavailable.
     */
    int32_t latencyMs;

    /**
     * Guards every read/write of [stream]. All JNI entry points acquire this with a
     * short bounded timeout (see oboe-player.cpp) instead of a plain lock, so a
     * slow or stuck recovery can never freeze the audio thread or the caller —
     * worst case a single buffer/call is dropped and retried next time.
     */
    std::timed_mutex streamMutex;

    /**
     * Set while a background reopen (triggered by the error callback) is in
     * flight, so a burst of extra error callbacks doesn't spawn duplicate
     * recovery threads racing each other.
     */
    std::atomic<bool> recovering{false};

    /**
     * Flipped to true at the very start of [nativeOboeDestroy], before it takes
     * the lock, so any recovery thread that is mid-flight bails out early instead
     * of resurrecting a stream nobody owns anymore.
     */
    std::atomic<bool> destroyed{false};

    /**
     * Reference count keeping [OboeContext] alive across [nativeOboeDestroy] and
     * any in-flight detached disconnect-recovery thread (starts at 1 for the
     * Kotlin handle; each recovery thread holds +1 until it exits).
     */
    std::atomic<int> refCount{1};

    /**
     * Owns the [oboe::AudioStreamErrorCallback] instance registered on every
     * (re)opened stream so disconnects are always caught, even across reopens.
     * Declared as a forward-declared opaque type here; the concrete class lives
     * in oboe-player.cpp.
     */
    std::unique_ptr<oboe::AudioStreamErrorCallback> errorCallback;
};

