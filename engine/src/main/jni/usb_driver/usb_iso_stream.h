#pragma once

#include "usb_ring_buffer.h"
#include "uac_descriptors.h"

#include <libusb.h>
#include <pthread.h>
#include <atomic>
#include <cstdint>
#include "../output/dither.h"

/**
 * Manages the full isochronous USB audio output pipeline.
 *
 * Responsibilities:
 *   - Holds a pool of pre-allocated [libusb_transfer] URBs.
 *   - Runs a dedicated high-priority pthread that calls libusb_handle_events()
 *     in a tight loop, which in turn fires the URB completion callbacks.
 *   - In each callback, drains fresh PCM from [ringBuffer], converts it from
 *     float to the DAC's native PCM format, refills the URB, and resubmits it.
 *   - On underrun (ring buffer momentarily empty) silently pads with zeros so
 *     the USB stream never collapses.
 *
 * Thread model:
 *   - DSP thread   → calls [pushPcm]  (ring buffer writer, only producer)
 *   - USB thread   → fires callbacks  (ring buffer reader, only consumer)
 *   - Kotlin thread → calls [start] / [stop]
 *
 * @author Hamza417
 */
class UsbIsoStream {
public:
    /**
     * URBs kept in-flight simultaneously. 16 gives ~32 ms of pipeline depth at
     * 96 kHz stereo, which is enough to absorb Android's scheduler jitter while
     * keeping teardown fast. The original value of 32 created a 256 ms pipeline
     * that took ~2 seconds to drain on shutdown.
     */
    static constexpr int NUM_TRANSFERS = 16;

    /**
     * Isochronous packets bundled inside each URB. 32 packets × 16 URBs = 512
     * micro-frames = 64 ms at USB high-speed. Combined with the ring buffer this
     * gives ~400 ms of total buffering — far more than any realistic scheduler
     * delay — without the excessive latency of the previous 64-packet value.
     */
    static constexpr int PACKETS_PER_URB = 32;

    UsbIsoStream();

    ~UsbIsoStream();

    /**
     * Allocates URBs sized for the given alt-setting, submits them, and spawns
     * the USB event thread. Must be called after format negotiation has completed.
     *
     * @param ctx            The libusb context (owned by the driver, not this class).
     * @param handle         The open libusb device handle.
     * @param alt            The chosen alt-setting (provides endpoint addr + maxPktSize).
     * @param subslotSize    Bytes per sample slot as negotiated (e.g. 3 for 24-bit).
     * @param bitResolution  Significant bits per sample (e.g. 24).
     * @param sampleRate     The negotiated sample rate in Hz (e.g. 44100, 96000).
     *                       Used to compute the exact frames-per-microframe so packets
     *                       are sized to match the audio clock rather than the maximum
     *                       endpoint bandwidth.
     * @return true if all URBs were submitted and the event thread started.
     */
    bool start(libusb_context *ctx, libusb_device_handle *handle, const UacAltSetting &alt,
               int subslotSize,
               int bitResolution, int sampleRate, int i);

    /**
     * Cancels all pending transfers and joins the event thread.
     * Blocks until teardown is complete — safe to call from any thread.
     */
    void stop();

    /**
     * Clears all pending audio from the ring buffer without stopping the
     * isochronous USB pipeline. The stream keeps running and plays silence
     * until the DSP refills the buffer with fresh audio after a seek.
     *
     * Much cheaper than a full stop/start cycle and avoids the audible gap
     * that would otherwise happen on every ExoPlayer flush.
     */
    void flushRingBuffer();

    /**
     * Delivers interleaved float PCM samples from the DSP thread into the ring
     * buffer. Thread-safe (SPSC — only one producer, only one consumer).
     *
     * @param samples Pointer to interleaved float samples in [-1.0, 1.0].
     * @param count   Total number of floats (frames × channels).
     * @return Number of samples actually accepted (may be less if buffer is full).
     */
    int pushPcm(const float *samples, int count);

    bool isRunning() const { return running_.load(std::memory_order_acquire); }

    /**
     * Estimates the playback position in microseconds based on how many samples
     * have been pushed into the ring buffer versus how many are still waiting
     * to be sent over USB.
     *
     * The position represents audio that has already left the ring buffer and
     * is either in-flight in a URB or already at the DAC's speaker output.
     * It intentionally does not attempt to account for the small USB pipeline
     * depth (a few ms) because that constant offset is negligible for seek/
     * progress display purposes and would require per-packet accounting.
     *
     * @param channelCount Number of interleaved channels (matches how samples were pushed).
     * @param sampleRate   Negotiated sample rate in Hz.
     * @return Estimated playback position in microseconds, or -1 if the stream
     *         has not yet produced any frames.
     */
    int64_t getPlaybackPositionUs(int channelCount, int sampleRate) const;

    /**
     * Measured queued audio depth in microseconds, computed from the ring buffer's
     * current fill plus the frames still in flight in submitted URBs, at the
     * negotiated clock and channel count. Returns -1 when the stream is stopped.
     */
    int64_t getBufferedLatencyUs() const;

    /**
     * Called from the libusb transfer callback — not for external use.
     * Refills and resubmits the transfer, or decrements the pending count if
     * we are shutting down.
     */
    void onTransferComplete(libusb_transfer *transfer);

    /** Called from the feedback transfer callback — not for external use. */
    void onFeedbackComplete(libusb_transfer *transfer);

    /** True when an async feedback endpoint is steering the packet sizes. */
    bool hasFeedback() const { return feedbackQ16_.load(std::memory_order_relaxed) != 0; }

    /** The DAC clock measured from feedback, in mHz, or 0 when unknown. */
    int64_t measuredRateMilliHz() const;

    /**
     * Converts a raw feedback value ([bytes] long) to frames per packet in Q16.16, or 0 when
     * it is not within ±12.5 % of [nominalQ16]. Full-speed DACs send 10.14 in 3 bytes and
     * high-speed ones 16.16 in 4, but some send the other format or a per-ms value, so each
     * reading is checked against the nominal rate.
     */
    static uint32_t parseFeedback(const uint8_t *data, int bytes, uint32_t nominalQ16, bool highSpeed);

private:
    bool allocateTransfers(libusb_device_handle *handle,
                           uint8_t endpointAddr,
                           uint16_t maxPacketSize);

    void freeTransfers();

    void fillTransferBuffer(libusb_transfer *transfer);

    /**
     * Returns the number of audio frames that should be packed into the current
     * 125 µs USB microframe to match the negotiated sample rate.
     *
     * For integer ratios (e.g. 48000 Hz / 8000 = 6) the return value is constant.
     * For fractional ratios (e.g. 44100 Hz / 8000 = 5.5125) a Bresenham-style
     * accumulator toggles between floor and ceil so the long-term average is exact.
     */
    int framesForCurrentUframe();

    void convertAndPack(const float *src, uint8_t *dst, int frames);

    /**
     * Native DSD: turns 2 × [frames] DoP frames of [src] into [frames] raw DSD frames of 32 bits
     * per channel, big-endian, oldest bit first (DSD_U32_BE). A DoP sample without a valid
     * marker becomes DSD silence, so nothing but DSD ever reaches a raw DSD input. Kotlin mirror:
     * engine/dsd/NativeDsdPacker.kt, unit-tested.
     */
    void packNativeDsd(const float *src, uint8_t *dst, int frames);

    /**
     * Dither for the integer samples sent to the DAC (USB callback thread only), at the DAC's
     * real depth: 16 bits, or 24 bits in a 3- or 4-byte slot. [ditherType_] is the user's type,
     * or -1 when off (also off for DoP and bit-perfect: set by Kotlin, and DoP is checked here too).
     */
    madmax_dither::Ditherer ditherer_;

    /**
     * Follows the DoP marker sequence in the frames just read ([frames] interleaved
     * frames in [buf]) so a gap can be filled with DoP silence instead of PCM zeros.
     */
    void trackDopMarkers(const float *buf, int frames);

    /**
     * Fills [frames] frames of [buf] with DoP idle frames (DSD silence 0x69 with the
     * marker sequence continued), when the stream was carrying DoP. Returns false and
     * leaves [buf] alone otherwise.
     */
    bool fillDopSilence(float *buf, int frames);

    static void *eventThreadEntry(void *arg);

    void eventThreadLoop();

    libusb_context *ctx_ = nullptr;
    libusb_transfer *transfers_[NUM_TRANSFERS]{};
    UsbRingBuffer ringBuffer_;

    std::atomic<bool> running_{false};
    std::atomic<bool> eventThreadExit_{false};
    std::atomic<int> pendingCount_{0};

    pthread_t eventThread_{};
    bool threadStarted_ = false;

    int subslotSize_ = 2;
    int bitResolution_ = 16;
    uint16_t maxPacketSize_ = 0;
    int channels_ = 2;

    // Cache the physical bus speed divisor for the accumulator
    int packetsPerSecond_ = 8000; // Default to High Speed (UAC 2.0)
    int packetFraction_ = 0;      // Replaces uframeFraction_

    /**
     * DoP tracking for gap filling (USB callback thread only). A flush, seek or underrun
     * used to pad with PCM zeros, which makes a DSD DAC drop out of DSD mode and click.
     * dopLastMarker_ is the marker of the last frame read (0 for none); dopRun_ counts
     * consecutive frames whose markers alternated.
     */
    int dopLastMarker_ = 0;
    int dopRun_ = 0;

public:
    /**
     * Native DSD mode: the stream runs on the DAC's raw DSD alt setting at the DoP rate / 2 and
     * expects DoP from the ring buffer, which it repacks (see [packNativeDsd]). Set before start.
     */
    void setNativeDsd(bool on) { nativeDsd_ = on; }

    /** Dither type for the conversion (core Dither.TYPE_*), or -1 for none. Any thread. */
    void setDither(int type) { ditherType_.store(type >= 0 ? type : -1, std::memory_order_relaxed); }

    /** Bits actually carried per sample: 16, 24 (3-byte slot, or 24-bit resolution in 4) or 32. */
    int outputDepth() const {
        if (subslotSize_ == 2) return 16;
        if (subslotSize_ == 3) return 24;
        return (bitResolution_ > 0 && bitResolution_ <= 24) ? 24 : 32;
    }

private:
    std::atomic<int> ditherType_{-1};
    bool nativeDsd_ = false;

    /**
     * The sample rate negotiated with the DAC, used to calculate the exact number
     * of audio frames that should be packed into each 125 µs USB microframe.
     * For non-integer rates (e.g. 44100 Hz → 5.5125 frames/uframe), the fractional
     * remainder is tracked by [uframeFraction_] so the correct integer frame count
     * averages out to the target rate over many microframes.
     */
    int sampleRate_ = 0;

    /**
     * Accumulated fractional part of the frames-per-microframe calculation.
     * Each microframe we add `sampleRate_ % 8000`; when the accumulator reaches
     * or exceeds 8000 we emit one extra frame and subtract 8000.
     *
     * This implements Bresenham-style sample rate conversion — it guarantees the
     * long-term average frame count per microframe matches the DAC clock exactly,
     * preventing the ring buffer from draining faster than the DAC plays.
     */
    uint32_t uframeFraction_ = 0;

    int framesForCurrentPacket();

    bool startFeedback(libusb_device_handle *handle, uint8_t endpoint, uint16_t maxPacket);

    /** Explicit feedback: transfer on the IN endpoint, nominal and latest value in Q16.16. */
    libusb_transfer *feedbackTransfer_ = nullptr;
    uint8_t feedbackBuf_[8]{};
    uint32_t nominalQ16_ = 0;
    std::atomic<uint32_t> feedbackQ16_{0};
    uint32_t feedbackAcc_ = 0; // fractional frames carried between packets (Q16)
    bool highSpeed_ = true;
};
