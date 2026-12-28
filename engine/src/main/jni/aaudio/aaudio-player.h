/**
 * @file aaudio-player.h
 * @brief AAudio output stream context for the MadMax DSP engine.
 *
 * Defines [AaudioContext], the aggregate state for one AAudio output stream.
 *
 * Two important correctness properties guaranteed by [aaudio-player.cpp]:
 *
 * 1. **Format fallback safety.** [AAUDIO_FORMAT_PCM_FLOAT] is only a request; the HAL
 *    may honour it with [AAUDIO_FORMAT_PCM_I16] instead. After opening the stream the
 *    implementation reads the actual negotiated format via [AAudioStream_getFormat] and
 *    stores it in [actualFormat]. The write path in [nativeAaudioWrite] inspects this
 *    field and performs a NEON-accelerated float→int16 conversion when necessary, so
 *    callers always hand over [FloatArray] data regardless of what the HAL accepted.
 *
 * 2. **Bluetooth buffer-starvation prevention.** When [safeBufferMode] is true (set by
 *    the Kotlin caller when a Bluetooth output device is detected) the stream is opened
 *    with [AAUDIO_PERFORMANCE_MODE_NONE] and [AAUDIO_SHARING_MODE_SHARED] instead of
 *    [AAUDIO_PERFORMANCE_MODE_LOW_LATENCY] / [AAUDIO_SHARING_MODE_EXCLUSIVE]. After
 *    opening, the buffer is sized to 8× the burst count so the Bluetooth stack can drain
 *    it without underruns.
 *
 * @author Hamza417
 */

#pragma once

#include <aaudio/AAudio.h>
#include <atomic>
#include <cstddef>
#include <cstdint>
#include "../output/dither.h"
#include <mutex>

/**
 * Aggregate state for the AAudio output stream.
 *
 * One [AaudioContext] is allocated per [nativeAaudioCreate] call and freed by
 * [nativeAaudioDestroy].
 *
 * **Disconnect recovery:** Exclusive low-latency AAudio streams are forcibly
 * disconnected by the audio HAL when a higher-priority client needs the DSP —
 * most notably an incoming/outgoing phone call. This is distinct from a normal
 * audio-focus loss (another app ducking/pausing us), which never disconnects
 * the stream. Without handling this, every later call into the dead stream
 * handle (start/pause/write) either fails silently or — on some HALs — blocks
 * forever, which is what causes the whole app to freeze until force-closed.
 * [AAudioStream_setErrorCallback] plus [streamMutex] here let the native layer
 * detect the disconnect and transparently reopen a fresh stream on a background
 * thread, with every Kotlin-facing entry point using a bounded try-lock so it
 * can never hang even if recovery itself is slow or stuck.
 *
 * @author Hamza417
 */
struct AaudioContext {
    /** The underlying AAudio output stream. Null when not open. */
    AAudioStream *stream;

    /** Sample rate in Hz the stream was opened with. */
    int32_t sampleRate;

    /** Number of interleaved audio channels (1 = mono, 2 = stereo). */
    int32_t channelCount;

    /**
     * The PCM format AAudio actually negotiated after opening the stream.
     * This may differ from [AAUDIO_FORMAT_PCM_FLOAT] when the HAL rejects float
     * and silently falls back to [AAUDIO_FORMAT_PCM_I16].
     * [nativeAaudioWrite] consults this field to decide whether conversion is needed.
     */
    aaudio_format_t actualFormat;

    /**
     * When true the stream was opened with [AAUDIO_PERFORMANCE_MODE_NONE] and a
     * larger buffer to accommodate Bluetooth audio latency. When false the stream
     * uses [AAUDIO_PERFORMANCE_MODE_LOW_LATENCY] for the direct-to-HAL fast path.
     */
    bool safeBufferMode;

    /** Queue length to aim for, in milliseconds (see core OutputBuffer). */
    int32_t targetMs;

    /**
     * Heap scratch buffer used by [nativeAaudioWrite] to convert float to the integer
     * format the stream opened with (16, 24 packed or 32-bit). Null before the first
     * integer write.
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

    /** True after [AAudioStream_requestStart] succeeds; cleared by [nativeAaudioStop]. */
    std::atomic<bool> running;

    /**
     * Most recently measured output latency in milliseconds.
     * Updated by [nativeAaudioGetLatencyMs]; -1 when unavailable.
     */
    int32_t latencyMs;

    /**
     * Guards every read/write of [stream]. All JNI entry points acquire this with a
     * short bounded timeout (see aaudio-player.cpp) instead of a plain lock, so a
     * slow or stuck recovery can never freeze the audio thread or the caller —
     * worst case a single buffer/call is dropped and retried next time.
     */
    std::timed_mutex streamMutex;

    /**
     * Set while a background reopen (triggered by [aaudioErrorCallback]) is in
     * flight, so a burst of extra error callbacks doesn't spawn duplicate
     * recovery threads racing each other.
     */
    std::atomic<bool> recovering{false};

    /**
     * Flipped to true at the very start of [nativeAaudioDestroy], before it takes
     * the lock, so any recovery thread that is mid-flight bails out early instead
     * of resurrecting a stream nobody owns anymore.
     */
    std::atomic<bool> destroyed{false};

    /**
     * Reference count keeping [AaudioContext] alive across [nativeAaudioDestroy] and
     * any in-flight detached disconnect-recovery thread (starts at 1 for the Kotlin
     * handle; each recovery thread holds +1 until it exits).
     */
    std::atomic<int> refCount{1};
};
