#include "usb_iso_stream.h"
#include "madmax_usb_dac.h"

#include <cmath>
#include <cstring>
#include <cstdlib>
#include <climits>
#include <cerrno>
#include <sched.h> // SCHED_FIFO, sched_param
#include <time.h>  // nanosleep
#include <linux/resource.h>
#include <sys/resource.h>

// ------------------------------------------------------------------ //
//  libusb transfer callback — called by libusb on the event thread
// ------------------------------------------------------------------ //

static void LIBUSB_CALL iso_transfer_callback(struct libusb_transfer *transfer) {
    UsbIsoStream *stream = static_cast<UsbIsoStream *>(transfer->user_data);
    stream->onTransferComplete(transfer);
}

static void LIBUSB_CALL feedback_transfer_callback(struct libusb_transfer *transfer) {
    UsbIsoStream *stream = static_cast<UsbIsoStream *>(transfer->user_data);
    stream->onFeedbackComplete(transfer);
}

// ------------------------------------------------------------------ //
//  Construction / destruction
// ------------------------------------------------------------------ //

UsbIsoStream::UsbIsoStream() {
    memset(transfers_, 0, sizeof(transfers_));
}

UsbIsoStream::~UsbIsoStream() {
    stop();
}

// ------------------------------------------------------------------ //
//  PCM float → packed integer conversion
// ------------------------------------------------------------------ //

/**
 * Converts [frames] interleaved float samples from [src] into the DAC's native
 * packed integer format and writes them to [dst].
 *
 * All formats are written as little-endian (the USB Audio spec mandates this).
 * The float values are expected to be in the [-1.0, 1.0] range; anything outside
 * is clamped to avoid wrapping artifacts.
 *
 * Bit-perfect scaling: decoders map an N-bit sample s to s / 2^(N-1), so the
 * inverse multiplies by 2^(N-1) and rounds to nearest, then clamps. Scaling by
 * 2^(N-1) - 1 and truncating (the previous code) changed almost every sample by
 * one step. The same formulas live in Kotlin as
 * com.madmax.player.engine.output.PcmQuantizer, where they are unit-tested;
 * keep the two in step. Rounding is floor(x + 0.5) to match Kotlin's roundToInt.
 */
static inline int64_t quantize(double scaled, int64_t lo, int64_t hi) {
    const int64_t v = static_cast<int64_t>(std::floor(scaled + 0.5));
    return v < lo ? lo : (v > hi ? hi : v);
}

void UsbIsoStream::convertAndPack(const float *src, uint8_t *dst, int frames) {
    const int samples = frames * channels_;
    const int depth = outputDepth();
    // Dither only at 16 or 24 bits, never while the stream carries DoP (it would break the DSD
    // data); Kotlin also turns it off for DoP and bit-perfect.
    const int type = ditherType_.load(std::memory_order_relaxed);
    const bool dither = type >= 0 && madmax_dither::usefulAt(depth) && dopRun_ == 0;
    if (dither) ditherer_.configure(type, depth, sampleRate_);

    for (int i = 0; i < samples; i++) {
        const float f = (src[i] < -1.f) ? -1.f : (src[i] > 1.f) ? 1.f
                                                                : src[i];
        int32_t code;
        if (dither) {
            code = ditherer_.code(f, i % channels_);
        } else if (depth == 16) {
            // 16-bit PCM: s16 = round(f * 2^15), clamped to [-32768, 32767]
            code = static_cast<int32_t>(quantize((double) f * 32768.0, -32768, 32767));
        } else if (depth == 24) {
            // 24-bit PCM: s24 = round(f * 2^23), clamped
            code = static_cast<int32_t>(quantize((double) f * 8388608.0, -8388608, 8388607));
        } else {
            // 32-bit PCM: s32 = round(f * 2^31), clamped. Computed in double and int64 so full
            // scale (f = 1.0 → 2^31) clamps instead of overflowing.
            code = static_cast<int32_t>(quantize((double) f * 2147483648.0, INT32_MIN, INT32_MAX));
        }

        if (subslotSize_ == 2) {
            dst[0] = static_cast<uint8_t>(code & 0xFF);
            dst[1] = static_cast<uint8_t>((code >> 8) & 0xFF);
            dst += 2;
        } else if (subslotSize_ == 3) {
            dst[0] = static_cast<uint8_t>(code & 0xFF);
            dst[1] = static_cast<uint8_t>((code >> 8) & 0xFF);
            dst[2] = static_cast<uint8_t>((code >> 16) & 0xFF);
            dst += 3;
        } else {
            // 4-byte slot. A 24-bit DAC reads the top 3 bytes: the sample is rounded (and
            // dithered) at 24 bits and shifted up, instead of being cut there by the DAC.
            const uint32_t v = (depth == 24) ? (static_cast<uint32_t>(code) << 8)
                                             : static_cast<uint32_t>(code);
            dst[0] = static_cast<uint8_t>(v & 0xFF);
            dst[1] = static_cast<uint8_t>((v >> 8) & 0xFF);
            dst[2] = static_cast<uint8_t>((v >> 16) & 0xFF);
            dst[3] = static_cast<uint8_t>((v >> 24) & 0xFF);
            dst += 4;
        }
    }
}

// ------------------------------------------------------------------ //
//  DoP gap filling
// ------------------------------------------------------------------ //

namespace {
constexpr int DSD_IDLE_BYTE = 0x69;    // DSD silence byte: four ones, four zeros
constexpr int DOP_MARKER_A = 0x05;
constexpr int DOP_MARKER_B = 0xFA;
constexpr int DOP_IDLE_BYTES = 0x6969; // DSD silence: equal ones and zeros
constexpr int DOP_MIN_RUN = 16;        // same as DopDetector.MIN_FRAMES
constexpr double SCALE_24 = 8388608.0;
}

void UsbIsoStream::trackDopMarkers(const float *buf, int frames) {
    for (int f = 0; f < frames; f++) {
        const auto s24 = static_cast<int32_t>(std::lround((double) buf[f * channels_] * SCALE_24));
        const int top = (s24 >> 16) & 0xFF;
        const bool isMarker = top == DOP_MARKER_A || top == DOP_MARKER_B;
        if (isMarker && dopLastMarker_ != 0 && top != dopLastMarker_) {
            if (dopRun_ < DOP_MIN_RUN) dopRun_++;
        } else {
            dopRun_ = isMarker ? 1 : 0;
        }
        dopLastMarker_ = isMarker ? top : 0;
    }
}

void UsbIsoStream::packNativeDsd(const float *src, uint8_t *dst, int frames) {
    for (int f = 0; f < frames; f++) {
        const float *first = src + (2 * f) * channels_;
        const float *second = first + channels_;
        for (int c = 0; c < channels_; c++) {
            // The 16 DSD bits of each DoP sample, oldest byte first; idle when it isn't DoP.
            uint8_t bytes[4];
            const float *halves[2] = {first, second};
            for (int h = 0; h < 2; h++) {
                const double x = static_cast<double>(halves[h][c]);
                const auto s24 = static_cast<int32_t>(std::lround(x * SCALE_24));
                const int marker = (s24 >> 16) & 0xFF;
                const bool valid = std::isfinite(x) && (marker == DOP_MARKER_A || marker == DOP_MARKER_B);
                bytes[2 * h] = valid ? static_cast<uint8_t>((s24 >> 8) & 0xFF) : DSD_IDLE_BYTE;
                bytes[2 * h + 1] = valid ? static_cast<uint8_t>(s24 & 0xFF) : DSD_IDLE_BYTE;
            }
            dst[0] = bytes[0];
            dst[1] = bytes[1];
            dst[2] = bytes[2];
            dst[3] = bytes[3];
            dst += 4;
        }
    }
}

bool UsbIsoStream::fillDopSilence(float *buf, int frames) {
    if (subslotSize_ < 3 || dopRun_ < DOP_MIN_RUN || dopLastMarker_ == 0) return false;
    for (int f = 0; f < frames; f++) {
        const int marker = (dopLastMarker_ == DOP_MARKER_A) ? DOP_MARKER_B : DOP_MARKER_A;
        dopLastMarker_ = marker;
        int32_t word = (marker << 16) | DOP_IDLE_BYTES;
        word = (word << 8) >> 8; // sign-extend 24 -> 32 bits
        const auto value = static_cast<float>(word / SCALE_24);
        for (int c = 0; c < channels_; c++) {
            buf[f * channels_ + c] = value;
        }
    }
    return true;
}

// ------------------------------------------------------------------ //
//  Transfer buffer fill
// ------------------------------------------------------------------ //

/**
 * Computes how many audio frames the current microframe should carry so the
 * long-term data rate matches the negotiated sample rate exactly.
 *
 * USB high-speed runs at 8000 microframes per second.  For sample rates that are
 * integer multiples of 8000 (e.g. 48000, 96000) every microframe gets the same
 * number of frames.  For rates like 44100 Hz the ratio is fractional (5.5125);
 * we use a Bresenham-style accumulator so that the average over many microframes
 * is exactly 44100/8000, preventing the ring buffer from draining faster than the
 * DAC actually consumes audio.
 *
 * @return Number of frames to pack into this microframe's packet.
 */
int UsbIsoStream::framesForCurrentUframe() {
    const int baseFrames = sampleRate_ / 8000;
    const uint32_t remainder = static_cast<uint32_t>(sampleRate_ % 8000);

    if (remainder == 0) {
        // Exact integer ratio (e.g. 48000/8000 = 6) — no fractional tracking needed.
        return baseFrames;
    }

    uframeFraction_ += remainder;
    if (uframeFraction_ >= 8000u) {
        uframeFraction_ -= 8000u;
        return baseFrames + 1; // emit an extra frame this microframe
    }
    return baseFrames;
}

/**
 * Fills [transfer]'s buffer by reading from the ring buffer and converting each
 * packet worth of frames to packed PCM.  The number of frames packed into each
 * microframe is determined by [framesForCurrentUframe] so it matches the DAC's
 * audio clock rather than the endpoint's maximum bandwidth — this is what
 * prevents the chronic underruns that would otherwise happen when maxPacketSize
 * is dozens of times larger than the sample-rate-dictated packet size.
 *
 * Any packet that cannot be satisfied from live ring-buffer data is zero-filled
 * (silence) — this is the underrun guard.
 */
void UsbIsoStream::fillTransferBuffer(libusb_transfer *transfer) {
    const int bytesPerFrame = subslotSize_ * channels_;
    uint8_t *bufferPtr = transfer->buffer;

    for (int p = 0; p < transfer->num_iso_packets; p++) {
        libusb_iso_packet_descriptor &pkt = transfer->iso_packet_desc[p];

        // Determine how many audio frames belong in this packet based on the
        // negotiated sample rate and the physical bus speed (Full vs High).
        const int framesInPkt = framesForCurrentPacket();
        const int packetBytes = framesInPkt * bytesPerFrame;

        // Guard against exceeding the endpoint's hardware limit.
        if (packetBytes > static_cast<int>(maxPacketSize_)) {
            LOGW("Calculated packet size %d exceeds maxPacketSize %d — clamping",
                 packetBytes, maxPacketSize_);
            pkt.length = maxPacketSize_;
        } else {
            pkt.length = static_cast<unsigned int>(packetBytes);
        }

        if (framesInPkt > 0 && packetBytes > 0) {
            // Increased stack buffer. At Full Speed (1ms), 96kHz stereo requires 192 samples.
            // 2048 provides massive headroom for 8-channel or exotic sample rates.
            const int MAX_SAMPLES = 2048;
            float scratch[MAX_SAMPLES]{};

            // Native DSD: each 32-bit DSD frame is made of two DoP frames from the ring buffer.
            const int dopPerFrame = nativeDsd_ ? 2 : 1;
            int samplesNeeded = framesInPkt * channels_ * dopPerFrame;

            // Hardware clamp to prevent stack corruption
            if (samplesNeeded > MAX_SAMPLES) {
                LOGE("CRITICAL: samplesNeeded (%d) exceeds scratch buffer (%d). Truncating.",
                     samplesNeeded, MAX_SAMPLES);
                samplesNeeded = MAX_SAMPLES - MAX_SAMPLES % (channels_ * dopPerFrame);
            }

            const uint32_t got = ringBuffer_.read(scratch, static_cast<uint32_t>(samplesNeeded));
            // UsbRingBuffer::read pads with zeros when got < samplesNeeded. While the stream
            // carries DoP, replace that padding with DoP silence so the DAC stays in DSD mode.
            const int realFrames = static_cast<int>(got) / channels_;
            trackDopMarkers(scratch, realFrames);
            const int padFrames = samplesNeeded / channels_ - realFrames;
            if (padFrames > 0) {
                fillDopSilence(scratch + realFrames * channels_, padFrames);
            }

            // Convert float → packed PCM, or DoP → raw DSD
            if (nativeDsd_) {
                packNativeDsd(scratch, bufferPtr, samplesNeeded / channels_ / 2);
            } else {
                convertAndPack(scratch, bufferPtr, samplesNeeded / channels_);
            }
        }

        bufferPtr += pkt.length;
    }
}

int UsbIsoStream::framesForCurrentPacket() {
    // packetsPerSecond_ must be cached in start()
    // 1000 for LIBUSB_SPEED_FULL, 8000 for LIBUSB_SPEED_HIGH

    // An asynchronous DAC runs on its own clock and says how many frames per packet it
    // consumes. Following it keeps the DAC's buffer from slowly over- or underrunning.
    const uint32_t fb = feedbackQ16_.load(std::memory_order_relaxed);
    if (fb != 0) {
        feedbackAcc_ += fb;
        const int frames = static_cast<int>(feedbackAcc_ >> 16);
        feedbackAcc_ &= 0xFFFFu;
        return frames;
    }

    const int baseFrames = sampleRate_ / packetsPerSecond_;
    const int remainder = sampleRate_ % packetsPerSecond_;

    if (remainder == 0) {
        return baseFrames; // Clean integer division (e.g. 96000 / 1000 = 96)
    }

    // Bresenham fractional accumulator for odd rates (e.g. 44100)
    packetFraction_ += remainder;
    if (packetFraction_ >= packetsPerSecond_) {
        packetFraction_ -= packetsPerSecond_;
        return baseFrames + 1;
    }

    return baseFrames;
}

// ------------------------------------------------------------------ //
//  Transfer lifecycle
// ------------------------------------------------------------------ //

bool UsbIsoStream::allocateTransfers(libusb_device_handle *handle,
                                     uint8_t endpointAddr,
                                     uint16_t maxPacketSize) {
    const int bufferSize = PACKETS_PER_URB * maxPacketSize;

    for (int i = 0; i < NUM_TRANSFERS; i++) {
        libusb_transfer *t = libusb_alloc_transfer(PACKETS_PER_URB);
        if (!t) {
            LOGE("libusb_alloc_transfer failed for URB %d", i);
            return false;
        }

        // Each URB gets its own heap-allocated PCM buffer.
        auto *buf = static_cast<uint8_t *>(calloc(1, bufferSize));
        if (!buf) {
            libusb_free_transfer(t);
            LOGE("Failed to allocate PCM buffer for URB %d", i);
            return false;
        }

        libusb_fill_iso_transfer(
                t,
                handle,
                endpointAddr,
                buf,
                bufferSize,
                PACKETS_PER_URB,
                iso_transfer_callback,
                this, // user_data → routed to onTransferComplete
                0     // no timeout — isochronous transfers don't use one
        );

        libusb_set_iso_packet_lengths(t, maxPacketSize);
        transfers_[i] = t;
    }
    return true;
}

void UsbIsoStream::freeTransfers() {
    for (int i = 0; i < NUM_TRANSFERS; i++) {
        if (transfers_[i]) {
            free(transfers_[i]->buffer);
            libusb_free_transfer(transfers_[i]);
            transfers_[i] = nullptr;
        }
    }
    if (feedbackTransfer_) {
        libusb_free_transfer(feedbackTransfer_); // its buffer is the member feedbackBuf_
        feedbackTransfer_ = nullptr;
    }
    feedbackQ16_.store(0, std::memory_order_relaxed);
}

// ------------------------------------------------------------------ //
//  Explicit (asynchronous) feedback
// ------------------------------------------------------------------ //

uint32_t UsbIsoStream::parseFeedback(const uint8_t *data, int bytes, uint32_t nominalQ16, bool highSpeed) {
    if (bytes < 3 || nominalQ16 == 0) return 0;
    uint32_t raw = static_cast<uint32_t>(data[0]) | (static_cast<uint32_t>(data[1]) << 8) |
                   (static_cast<uint32_t>(data[2]) << 16);
    if (bytes >= 4) raw |= static_cast<uint32_t>(data[3]) << 24;
    if (raw == 0) return 0;
    // The expected format first, then the ones DACs are known to send instead.
    const uint64_t r = raw;
    const uint64_t candidates[4] = {
            highSpeed ? r : r << 2,        // spec: 16.16 (HS) or 10.14 (FS)
            highSpeed ? r << 2 : r,        // the other format
            highSpeed ? r >> 3 : r,        // HS DAC reporting 16.16 frames per ms
            highSpeed ? (r << 2) >> 3 : r, // HS DAC reporting 10.14 frames per ms
    };
    const uint64_t lo = nominalQ16 - nominalQ16 / 8u;
    const uint64_t hi = nominalQ16 + nominalQ16 / 8u;
    for (uint64_t c : candidates) {
        if (c >= lo && c <= hi) return static_cast<uint32_t>(c);
    }
    return 0;
}

int64_t UsbIsoStream::measuredRateMilliHz() const {
    const uint32_t fb = feedbackQ16_.load(std::memory_order_relaxed);
    if (fb == 0) return 0;
    return (static_cast<int64_t>(fb) * packetsPerSecond_ * 1000LL) >> 16;
}

bool UsbIsoStream::startFeedback(libusb_device_handle *handle, uint8_t endpoint, uint16_t maxPacket) {
    const int len = maxPacket >= 4 ? 4 : (maxPacket >= 3 ? maxPacket : 4);
    feedbackTransfer_ = libusb_alloc_transfer(1);
    if (!feedbackTransfer_) return false;
    libusb_fill_iso_transfer(feedbackTransfer_, handle, endpoint, feedbackBuf_, len, 1,
                             feedback_transfer_callback, this, 0);
    libusb_set_iso_packet_lengths(feedbackTransfer_, static_cast<unsigned int>(len));
    const int ret = libusb_submit_transfer(feedbackTransfer_);
    if (ret != LIBUSB_SUCCESS) {
        LOGW("Feedback URB submit failed: %s", libusb_strerror((libusb_error) ret));
        libusb_free_transfer(feedbackTransfer_);
        feedbackTransfer_ = nullptr;
        return false;
    }
    pendingCount_.fetch_add(1, std::memory_order_relaxed);
    LOGI("Async feedback on endpoint 0x%02X (%d bytes)", endpoint, len);
    return true;
}

void UsbIsoStream::onFeedbackComplete(libusb_transfer *transfer) {
    if (transfer->status == LIBUSB_TRANSFER_CANCELLED || !running_.load(std::memory_order_acquire)) {
        pendingCount_.fetch_sub(1, std::memory_order_release);
        return;
    }
    if (transfer->status == LIBUSB_TRANSFER_COMPLETED) {
        const libusb_iso_packet_descriptor &pkt = transfer->iso_packet_desc[0];
        if (pkt.status == LIBUSB_TRANSFER_COMPLETED && pkt.actual_length >= 3) {
            const uint32_t v = parseFeedback(transfer->buffer, static_cast<int>(pkt.actual_length),
                                             nominalQ16_, highSpeed_);
            if (v != 0) feedbackQ16_.store(v, std::memory_order_relaxed);
        }
    }
    if (libusb_submit_transfer(transfer) != LIBUSB_SUCCESS) {
        // Without feedback the nominal packet sizes take over again.
        feedbackQ16_.store(0, std::memory_order_relaxed);
        pendingCount_.fetch_sub(1, std::memory_order_release);
    }
}

// ------------------------------------------------------------------ //
//  Callback — called by libusb on the event thread
// ------------------------------------------------------------------ //

void UsbIsoStream::onTransferComplete(libusb_transfer *transfer) {
    // Cancellation means we are shutting down. Just count it down.
    if (transfer->status == LIBUSB_TRANSFER_CANCELLED) {
        LOGD("URB cancelled (shutdown in progress), pending=%d",
             pendingCount_.load(std::memory_order_relaxed) - 1);
        pendingCount_.fetch_sub(1, std::memory_order_release);
        return;
    }

    // If the stream is no longer running, release this slot and exit.
    //
    // The previous approach called libusb_cancel_transfer() here, but that is
    // wrong: by the time the callback fires the transfer has already completed
    // and is no longer in-flight. libusb returns LIBUSB_ERROR_NOT_FOUND,
    // no second callback fires, and pendingCount_ stays stuck above zero —
    // causing the 2-second timeout in stop() and the audible restart gap.
    // Decrementing the count directly here is the correct fix.
    if (!running_.load(std::memory_order_acquire)) {
        pendingCount_.fetch_sub(1, std::memory_order_release);
        return;
    }

    // Log non-success statuses but keep going — a one-off error is far less
    // harmful than stopping the entire USB stream over it.
    if (transfer->status != LIBUSB_TRANSFER_COMPLETED) {
        LOGW("ISO transfer status %d — continuing", transfer->status);
    }

    // Refill the transfer buffer with fresh PCM (or silence on underrun).
    fillTransferBuffer(transfer);

    // Resubmit immediately so the pipeline is always full.
    const int ret = libusb_submit_transfer(transfer);
    if (ret != LIBUSB_SUCCESS) {
        LOGE("libusb_submit_transfer failed after callback: %s — stream may stall",
             libusb_strerror((libusb_error) ret));
        pendingCount_.fetch_sub(1, std::memory_order_release);
    }
}

// ------------------------------------------------------------------ //
//  Event thread
// ------------------------------------------------------------------ //

void *UsbIsoStream::eventThreadEntry(void *arg) {
    static_cast<UsbIsoStream *>(arg)->eventThreadLoop();
    return nullptr;
}

void UsbIsoStream::eventThreadLoop() {
    // Elevate this thread to Android's URGENT_AUDIO priority (-19).
    // This replaces SCHED_FIFO, which Android blocks for unprivileged apps.
    // It dramatically reduces isochronous timing jitter on busy systems,
    // preventing underruns when the user interacts with the UI.
    if (setpriority(PRIO_PROCESS, 0, -19) != 0) {
        LOGW("Could not set URGENT_AUDIO priority (errno=%d) — using default scheduler", errno);
    } else {
        LOGI("USB event thread running at URGENT_AUDIO priority (-19)");
    }

    LOGI("USB event thread started");

    // 10 ms poll interval — short enough for low-latency audio, long enough
    // that a tear-down signal is noticed promptly without burning CPU in a spin.
    struct timeval tv{0, 10000};

    while (!eventThreadExit_.load(std::memory_order_acquire)) {
        int ret = libusb_handle_events_timeout(ctx_, &tv);
        if (ret != LIBUSB_SUCCESS && ret != LIBUSB_ERROR_INTERRUPTED) {
            LOGE("libusb_handle_events error: %s", libusb_strerror((libusb_error) ret));
        }
    }

    LOGI("USB event thread exiting");
}

// ------------------------------------------------------------------ //
//  Public API
// ------------------------------------------------------------------ //

bool
UsbIsoStream::start(libusb_context *ctx, libusb_device_handle *handle, const UacAltSetting &alt,
                    int subslotSize, int bitResolution, int sampleRate, int deviceSpeed) {
    if (alt.endpointAddress == 0 || alt.wMaxPacketSize == 0) {
        LOGE("Cannot start ISO stream — alt-setting has no valid endpoint");
        return false;
    }
    if (sampleRate <= 0) {
        LOGE("Cannot start ISO stream — invalid sample rate %d", sampleRate);
        return false;
    }

    ctx_ = ctx;
    subslotSize_ = subslotSize;
    bitResolution_ = bitResolution;
    maxPacketSize_ = alt.wMaxPacketSize;
    channels_ = (alt.bNrChannels > 0) ? alt.bNrChannels : 2;
    sampleRate_ = sampleRate;

    // Reset the accumulators
    packetFraction_ = 0;
    feedbackAcc_ = 0;
    feedbackQ16_.store(0, std::memory_order_relaxed);
    dopLastMarker_ = 0;
    dopRun_ = 0;

    // Cache the packet rate based on physical bus speed
    // Full Speed = 1000 frames/sec | High Speed = 8000 microframes/sec
    packetsPerSecond_ = (deviceSpeed == LIBUSB_SPEED_FULL) ? 1000 : 8000;
    highSpeed_ = deviceSpeed != LIBUSB_SPEED_FULL;
    nominalQ16_ = static_cast<uint32_t>((static_cast<uint64_t>(sampleRate_) << 16) /
                                        static_cast<uint64_t>(packetsPerSecond_));

    const int baseFramesPerPacket = sampleRate_ / packetsPerSecond_;

    LOGI("Starting ISO stream: ep=0x%02X maxPkt=%d subslot=%d bits=%d ch=%d rate=%dHz "
         "baseFramesPerPacket=%d (via %d pkts/sec)",
         alt.endpointAddress, maxPacketSize_, subslotSize_, bitResolution_, channels_,
         sampleRate_, baseFramesPerPacket, packetsPerSecond_);

    if (!allocateTransfers(handle, alt.endpointAddress, maxPacketSize_)) {
        freeTransfers();
        return false;
    }

    // Pre-fill the ring buffer with enough silence to cover the entire USB
    // pipeline depth before the DSP thread pushes its first audio chunk.
    // Without this cushion the first few dozen URB completions would hit an
    // empty ring buffer and pad every packet with zeros — producing an
    // audible gap at the start of playback and making the pipeline vulnerable
    // to underrun-then-burst cycles that sound like a skipping CD.
    //
    // We pre-fill with roughly half the ring buffer's capacity so the USB
    // consumer has immediate data to drain while the DSP producer is still
    // ramping up. At 96 kHz stereo this is ~170 ms of silence, well under
    // the perceptual threshold for an initial gap.
    ringBuffer_.flush();
    ringBuffer_.prefillSilence(UsbRingBuffer::CAPACITY / 2u);

    running_.store(true, std::memory_order_release);
    eventThreadExit_.store(false, std::memory_order_release);

    // Submit all URBs before starting the event thread to ensure the DAC has a
    // full pipeline immediately on open, avoiding an initial starvation burst.
    pendingCount_.store(0, std::memory_order_relaxed);
    for (int i = 0; i < NUM_TRANSFERS; i++) {
        fillTransferBuffer(transfers_[i]);
        int ret = libusb_submit_transfer(transfers_[i]);
        if (ret != LIBUSB_SUCCESS) {
            LOGE("Failed to submit initial URB %d: %s", i, libusb_strerror((libusb_error) ret));
            // Don't abort — the event thread will retry on the next cycle.
        } else {
            pendingCount_.fetch_add(1, std::memory_order_relaxed);
        }
    }

    if (alt.feedbackEndpoint != 0 && !startFeedback(handle, alt.feedbackEndpoint, alt.feedbackMaxPacket)) {
        LOGW("Feedback endpoint 0x%02X could not start — using the nominal packet sizes",
             alt.feedbackEndpoint);
    }

    // Spawn the dedicated USB event thread.
    if (pthread_create(&eventThread_, nullptr, eventThreadEntry, this) != 0) {
        LOGE("Failed to create USB event thread (errno=%d)", errno);
        running_.store(false, std::memory_order_release);
        freeTransfers();
        return false;
    }
    threadStarted_ = true;

    LOGI("ISO stream started — %d URBs in flight", pendingCount_.load());
    return true;
}

void UsbIsoStream::stop() {
    if (!running_.load(std::memory_order_acquire) && !threadStarted_)
        return;

    LOGI("Stopping ISO stream…");

    // 1. Signal the pipeline to stop accepting new submissions.
    running_.store(false, std::memory_order_release);

    // 2. Cancel all pending transfers. The cancellations are processed by
    //    libusb_handle_events() on the event thread; each fires the callback
    //    with LIBUSB_TRANSFER_CANCELLED, which decrements pendingCount_.
    for (int i = 0; i < NUM_TRANSFERS; i++) {
        if (transfers_[i]) {
            libusb_cancel_transfer(transfers_[i]);
        }
    }
    if (feedbackTransfer_) {
        libusb_cancel_transfer(feedbackTransfer_);
    }

    // 3. Wait for all callbacks to confirm cancellation (max 500 ms).
    //    With the fixed onTransferComplete this should complete in one or two
    //    event-thread poll cycles (≤ 20 ms). The 500 ms cap is a last-resort
    //    safety net in case a kernel driver holds a transfer unexpectedly long.
    const int maxWaitMs = 500;
    int waitedMs = 0;
    while (pendingCount_.load(std::memory_order_acquire) > 0 && waitedMs < maxWaitMs) {
        struct timespec ts{0, 5'000'000L}; // 5 ms
        nanosleep(&ts, nullptr);
        waitedMs += 5;
    }

    if (pendingCount_.load(std::memory_order_acquire) > 0) {
        LOGW("Timed out waiting for %d URBs to cancel — forcing thread exit",
             pendingCount_.load());
    } else {
        LOGI("All URBs cancelled cleanly");
    }

    // 4. Tell the event thread to exit and wait for it to finish.
    eventThreadExit_.store(true, std::memory_order_release);
    if (threadStarted_) {
        pthread_join(eventThread_, nullptr);
        threadStarted_ = false;
        LOGI("USB event thread joined");
    }

    // 5. Flush the ring buffer so stale samples do not bleed into the next session.
    ringBuffer_.flush();

    // 6. Release all URB memory.
    freeTransfers();

    LOGI("ISO stream stopped");
}

int UsbIsoStream::pushPcm(const float *samples, int count) {
    return static_cast<int>(ringBuffer_.write(samples, static_cast<uint32_t>(count)));
}

void UsbIsoStream::flushRingBuffer() {
    // Throw away whatever audio was sitting in the ring buffer.
    // The isochronous pipeline keeps running and will naturally read zeros
    // (silence) until the DSP starts delivering fresh audio after the seek.
    // This is much cheaper than a full stop/start cycle and avoids the
    // audible gap that a teardown would create.
    ringBuffer_.flush();
    ringBuffer_.resetWriteCounter();
}

int64_t UsbIsoStream::getPlaybackPositionUs(int channelCount, int sampleRate) const {
    if (channelCount <= 0 || sampleRate <= 0) return -1LL;

    const uint64_t totalSamples = ringBuffer_.totalWritten();
    if (totalSamples == 0) return -1LL;

    /**
     * Estimate how many interleaved samples have left the ring buffer and are
     * on their way to (or already at) the DAC. We subtract what's still
     * sitting in the buffer from the lifetime total, which gives us the
     * samples that the USB pipeline has already consumed.
     *
     * Converting from interleaved samples → frames → microseconds:
     *   frames = samples / channelCount
     *   positionUs = frames * 1_000_000 / sampleRate
     */
    const uint32_t bufferSamples = ringBuffer_.available();
    const int64_t consumedSamples = static_cast<int64_t>(totalSamples) - bufferSamples;
    if (consumedSamples <= 0) return 0LL;

    const int64_t consumedFrames = consumedSamples / channelCount;
    return consumedFrames * 1000000LL / sampleRate;
}

int64_t UsbIsoStream::getBufferedLatencyUs() const {
    const int channelCount = channels_;
    const int sampleRate = sampleRate_;
    if (!running_.load(std::memory_order_acquire) ||
        channelCount <= 0 || sampleRate <= 0 || packetsPerSecond_ <= 0) {
        return -1LL;
    }

    const int64_t ringSamples = static_cast<int64_t>(ringBuffer_.available());
    const int64_t pendingUrbs = static_cast<int64_t>(pendingCount_.load(std::memory_order_acquire));
    // Multiply before dividing so fractional rates (e.g. 44100 / 8000 = 5.5125) aren't truncated.
    const int64_t inFlightFrames = (pendingUrbs * PACKETS_PER_URB * static_cast<int64_t>(sampleRate_)) / packetsPerSecond_;
    if (ringSamples <= 0 && inFlightFrames <= 0) return 0LL;

    const int64_t totalFrames = ringSamples / channelCount + inFlightFrames;
    const int64_t latencyUs = totalFrames * 1000000LL / sampleRate;
    return (latencyUs > 1000000LL) ? 1000000LL : latencyUs;
}
