#include "madmax_usb_dac.h"
#include "uac_parser.h"
#include "uac_negotiator.h"
#include "usb_iso_stream.h"

#include <atomic>

static const int audio_interfaces[] = {USB_AUDIO_CONTROL_INTERFACE, USB_AUDIO_STREAMING_INTERFACE};

// These globals live for the duration of a single DAC session.
// They are cleared by nativeReleaseUsb so stale state is always detectable.
static libusb_context *g_usb_ctx = nullptr;
static libusb_device_handle *g_usb_handle = nullptr;

// Replaced single int with a bitmask so we can selectively claim and release interfaces.
static uint32_t g_claimed_interfaces_mask = 0;

// Descriptor snapshot populated by nativeNegotiateFormat after the parser runs.
// Kept alive so re-negotiation (e.g. sample rate change) skips the parse step.
static UacDeviceInfo g_device_info{};
static bool g_device_info_valid = false;

// The active ISO stream — created by nativeStartStream, destroyed by nativeStopStream.
// Using a pointer so its constructor does not run at static-init time.
static UsbIsoStream *g_iso_stream = nullptr;

/**
 * Atomic flag that gates PCM pushes so the DSP thread never feeds audio into
 * a stream that hasn't finished spinning up its URBs.  It is set to true only
 * after nativeStartStream() has successfully submitted all isochronous transfers
 * and the USB event thread is running.  Without this guard the DSP can flood the
 * log with "ISO stream not running" errors during the brief window between
 * negotiation and the actual stream start — a window that widens significantly
 * on slower DACs like the HiBy FC3 and Fiio K3.
 */
static std::atomic<bool> g_iso_stream_ready{false};

/** The user's dither type for the DAC's samples, or -1 for none (applied to each new stream). */
static std::atomic<int> g_dither_type{-1};

// The sample rate last negotiated with the DAC.  nativeStartStream() reads this to
// tell the isochronous stream how many audio frames belong in each 125 µs USB
// microframe.  Stored separately from the alt-setting because UacAltSetting only
// carries *supported* rates, not the one we actually programmed.
static int g_negotiated_sample_rate = 0;

/**
 * Index into g_device_info.altSettings[] of the alt-setting that was last activated by
 * uac_negotiate_format(). nativeStartStream() uses this to open the isochronous stream
 * with the exact endpoint address and packet parameters that match the negotiated format.
 *
 * Storing -1 here means "no format has been negotiated yet" — nativeStartStream() will
 * refuse to run in that state rather than silently picking the wrong alt-setting.
 */
static int g_active_alt_idx = -1;

/**
 * Snapshot of the most recent successful format negotiation.  When the audio engine
 * pauses and resumes (or transitions between tracks that share the same sample rate),
 * we reuse the cached alt-setting instead of hitting the DAC with another
 * libusb_set_interface_alt_setting() handshake.  This avoids transient "Entity not
 * found" errors some DACs return when asked to re-activate an already-active
 * alt-setting, and it makes pause/resume effectively instant.
 */
static int g_cached_sample_rate = 0;
static int g_cached_bit_depth = 0;
static int g_cached_channels = 0;

/** The active alt-setting is the DAC's raw (native) DSD one; the stream repacks DoP. */
static bool g_native_dsd = false;
static bool g_cached_native_dsd = false;

/** The rate the DAC reported back after the last rate change (0 when it doesn't answer). */
static int g_confirmed_sample_rate = 0;

/** Standard rates the DAC accepts, read once per session; -1 = not read yet. */
static uint32_t g_supported_rates[UAC_MAX_SAMPLE_RATES * 2];
static int g_supported_rate_count = -1;

static void reset_format_state() {
    g_active_alt_idx = -1;
    g_negotiated_sample_rate = 0;
    g_cached_sample_rate = 0;
    g_cached_bit_depth = 0;
    g_cached_channels = 0;
    g_cached_native_dsd = false;
    g_native_dsd = false;
    g_confirmed_sample_rate = 0;
}

/**
 * Attempts to detach a kernel driver from the given interface, if one is attached.
 * On Android, the kernel sometimes binds a dummy driver to USB audio endpoints; we
 * must evict it before libusb can claim the interface for user-space use.
 *
 * Returns true when user-space has free access to the interface.
 */
static bool detach_kernel_driver_if_needed(libusb_device_handle *handle, int iface) {
    int active = libusb_kernel_driver_active(handle, iface);

    if (active == 0) {
        LOGD("No kernel driver on interface %d", iface);
        return true;
    }
    if (active == LIBUSB_ERROR_NOT_SUPPORTED) {
        // Android reports NOT_SUPPORTED for interfaces already in user-space.
        LOGD("libusb_kernel_driver_active NOT_SUPPORTED on interface %d — treating as no driver",
             iface);
        return true;
    }
    if (active < 0) {
        LOGE("Could not query kernel driver on interface %d: %s",
             iface, libusb_strerror((libusb_error) active));
        return false;
    }

    LOGI("Detaching kernel driver from interface %d…", iface);
    int ret = libusb_detach_kernel_driver(handle, iface);
    if (ret == 0 || ret == LIBUSB_ERROR_NOT_FOUND) {
        LOGI("Kernel driver detached from interface %d", iface);
        return true;
    }
    LOGE("Failed to detach kernel driver from interface %d: %s",
         iface, libusb_strerror((libusb_error) ret));
    return false;
}

extern "C"
{

JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeInitUsb(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jint fileDescriptor, jint vendorId, jint productId) {

    LOGI("nativeInitUsb — FD=%d VID=0x%04X PID=0x%04X", fileDescriptor, vendorId, productId);

    // Release any leftover session before starting fresh.
    if (g_usb_ctx != nullptr) {
        LOGW("Previous libusb context still open — releasing before re-init");
        if (g_usb_handle != nullptr) {
            if (g_claimed_interfaces_mask != 0) {
                for (int i = 31; i >= 0; i--) {
                    if (g_claimed_interfaces_mask & (1U << i)) {
                        libusb_release_interface(g_usb_handle, i);
                    }
                }
                g_claimed_interfaces_mask = 0;
            }
            libusb_close(g_usb_handle);
            g_usb_handle = nullptr;
        }

        libusb_exit(g_usb_ctx);
        g_usb_ctx = nullptr;
    }
    g_device_info_valid = false;
    g_iso_stream_ready.store(false, std::memory_order_release);
    reset_format_state();
    g_supported_rate_count = -1;

    // --- CRITICAL FIX FOR ANDROID SELINUX ---
    // Prevent libusb from scanning the device tree, which is blocked by Android.
    libusb_set_option(nullptr, LIBUSB_OPTION_NO_DEVICE_DISCOVERY);

    // Initialize libusb context.
    int ret = libusb_init(&g_usb_ctx);
    if (ret != LIBUSB_SUCCESS) {
        LOGE("libusb_init failed: %s", libusb_strerror((libusb_error) ret));
        return JNI_FALSE;
    }
    LOGI("libusb context initialized");

    // Wrap the Android FD — avoids needing /dev/bus/usb enumeration.
    ret = libusb_wrap_sys_device(g_usb_ctx,
                                 static_cast<intptr_t>(fileDescriptor),
                                 &g_usb_handle);
    if (ret != LIBUSB_SUCCESS || g_usb_handle == nullptr) {
        LOGE("libusb_wrap_sys_device failed: %s", libusb_strerror((libusb_error) ret));
        libusb_exit(g_usb_ctx);
        g_usb_ctx = nullptr;
        return JNI_FALSE;
    }
    LOGI("libusb handle wrapped from FD=%d", fileDescriptor);

    // Extract the physical device pointer from our open handle
    libusb_device *device = libusb_get_device(g_usb_handle);

    // Get the active configuration to see how many interfaces this DAC actually has
    libusb_config_descriptor *config = nullptr;
    ret = libusb_get_active_config_descriptor(device, &config);

    if (ret != LIBUSB_SUCCESS || config == nullptr) {
        LOGE("Failed to get config descriptor: %s", libusb_strerror((libusb_error) ret));
        libusb_close(g_usb_handle);
        g_usb_handle = nullptr;
        libusb_exit(g_usb_ctx);
        g_usb_ctx = nullptr;
        return JNI_FALSE;
    }

    int num_interfaces = config->bNumInterfaces;
    LOGI("Device has %d interfaces. Selectively detaching and claiming audio paths...",
         num_interfaces);

    // --- FIX FOR COMPOSITE HEADSET DACS ---
    for (int i = 0; i < num_interfaces; i++) {
        const libusb_interface *iface = &config->interface[i];
        if (iface->num_altsetting == 0)
            continue;

        const libusb_interface_descriptor *desc = &iface->altsetting[0];

        // Skip non-audio interfaces (like HID / Media Control buttons)
        if (desc->bInterfaceClass != LIBUSB_CLASS_AUDIO) {
            LOGD("Skipping interface %d (Class %d) — Not USB Audio", i, desc->bInterfaceClass);
            continue;
        }

        // Safely skip Capture/Microphone interfaces
        bool is_capture_only = false;
        if (desc->bInterfaceSubClass == 2) { // 2 = AUDIOSTREAMING
            bool has_playback = false;
            bool has_capture = false;

            for (int j = 0; j < iface->num_altsetting; j++) {
                const libusb_interface_descriptor *alt = &iface->altsetting[j];
                for (int k = 0; k < alt->bNumEndpoints; k++) {
                    // Endpoint directions: 0x80 bit 0 = OUT (Playback), 1 = IN (Capture)
                    if ((alt->endpoint[k].bEndpointAddress & 0x80) == 0) {
                        LOGD("Interface %d alt %d has OUT endpoint 0x%02X — marking as Playback",
                             i, alt->bAlternateSetting, alt->endpoint[k].bEndpointAddress);
                        has_playback = true;
                    } else {
                        LOGD("Interface %d alt %d has IN endpoint 0x%02X — marking as Capture",
                             i, alt->bAlternateSetting, alt->endpoint[k].bEndpointAddress);
                        has_capture = true;
                    }
                }
            }
            if (has_capture && !has_playback) {
                is_capture_only = true;
            }
        }

        if (is_capture_only) {
            LOGI("Skipping interface %d — Capture/Microphone path", i);
            continue;
        }

        // If it's a playback or control interface, claim it safely.
        if (!detach_kernel_driver_if_needed(g_usb_handle, i)) {
            LOGW("Could not detach kernel driver from interface %d — claiming anyway", i);
        }

        ret = libusb_claim_interface(g_usb_handle, i);
        if (ret != LIBUSB_SUCCESS) {
            LOGE("Failed to claim interface %d: %s", i, libusb_strerror((libusb_error) ret));
        } else {
            LOGI("Interface %d claimed successfully", i);
            g_claimed_interfaces_mask |= (1U << i);
        }
    }

    // Free the config descriptor since we are done with it
    libusb_free_config_descriptor(config);

    LOGI("USB DAC initialized — VID=0x%04X PID=0x%04X", vendorId, productId);
    return JNI_TRUE;
}

/**
 * Parses the DAC's descriptors once per device session and keeps only the playback
 * alt-settings. Returns false when the DAC has no usable playback interface.
 */
static bool ensure_device_parsed() {
    if (g_device_info_valid) return true;
    if (!uac_parse_device(g_usb_handle, &g_device_info)) {
        LOGE("Descriptor parse failed — cannot negotiate format");
        return false;
    }

    // Keep the endpoint filter as a fail-safe in case uac_parse_device
    // aggressively grabs endpoints from unclaimed interfaces.
    int playbackSettingCount = 0;
    for (int i = 0; i < g_device_info.altSettingCount; i++) {
        uint8_t epAddr = g_device_info.altSettings[i].endpointAddress;

        if ((epAddr & 0x80) == 0) {
            if (playbackSettingCount != i) {
                g_device_info.altSettings[playbackSettingCount] = g_device_info.altSettings[i];
            }
            playbackSettingCount++;
        } else {
            LOGD("Filtering out recording alt-setting index %d (endpoint=0x%02X)", i, epAddr);
        }
    }

    g_device_info.altSettingCount = playbackSettingCount;

    if (g_device_info.altSettingCount == 0) {
        LOGE("Sanitization error: No valid OUT/Playback interfaces found.");
        return false;
    }

    // Correct the device-level asInterfaceNumber to match the remaining
    // playback alt-settings.  The parser naively stores the *last* AS
    // interface it encounters, which is wrong for DACs that expose
    // separate playback and capture AudioStreaming interfaces (e.g.
    // HiBy FC3 where playback is on interface 1 but capture is on
    // interface 2).  Since we just filtered out all capture alt-settings,
    // every remaining entry points at the playback AS interface.
    if (g_device_info.altSettingCount > 0) {
        g_device_info.asInterfaceNumber =
                g_device_info.altSettings[0].asInterfaceNumber;
        LOGD("Corrected asInterfaceNumber to %d based on filtered alt-settings",
             g_device_info.asInterfaceNumber);
    }

    g_device_info_valid = true;
    return true;
}

JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeNegotiateFormat(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jint sampleRate, jint bitDepth, jint channels, jboolean strictRate, jboolean nativeDsd) {

    if (g_usb_handle == nullptr) {
        LOGE("nativeNegotiateFormat called but no device is open");
        return JNI_FALSE;
    }

    LOGI("nativeNegotiateFormat — %d Hz / %d-bit / %d ch", sampleRate, bitDepth, channels);

    if (!ensure_device_parsed()) return JNI_FALSE;

    // Smart re-negotiation: if the requested format exactly matches the last
    // successful negotiation, skip the USB handshake entirely.  Some DACs
    // (notably the HiBy FC3) return "Entity not found" when asked to
    // re-activate an already-active alt-setting via libusb_set_interface_alt_setting.
    // Reusing the cached state avoids that error and makes pause/resume gapless.
    const bool wantDsd = nativeDsd == JNI_TRUE;
    if (g_active_alt_idx >= 0 && g_cached_sample_rate == sampleRate &&
        g_cached_bit_depth == bitDepth && g_cached_channels == channels &&
        g_cached_native_dsd == wantDsd) {
        LOGI("Format unchanged (%d Hz / %d-bit / %d ch) — reusing cached alt-setting %d",
             sampleRate, bitDepth, channels, g_active_alt_idx);
        return JNI_TRUE;
    }

    UacFormatRequest req{};
    req.sampleRate = static_cast<uint32_t>(sampleRate);
    req.bitDepth = static_cast<uint8_t>(bitDepth);
    req.channels = static_cast<uint8_t>(channels);
    req.nativeDsd = wantDsd;

    uint32_t confirmed = 0;
    int chosenIdx = uac_negotiate_format(g_usb_handle, &g_device_info, req, &confirmed);
    g_confirmed_sample_rate = static_cast<int>(confirmed);
    // A real mismatch: a plausible rate more than 1 % away (an answer of a few Hz off, zero or
    // garbage is firmware noise, not another clock). The engine stops being strict after a
    // few refusals, so a DAC that misreports still plays.
    const bool plausible = confirmed >= 8000u && confirmed <= 1536000u;
    const uint32_t diff = confirmed > req.sampleRate ? confirmed - req.sampleRate : req.sampleRate - confirmed;
    if (chosenIdx >= 0 && strictRate && plausible && diff * 100u > req.sampleRate) {
        // The DAC runs at another rate than asked. Streaming now would play at the wrong
        // speed, so the negotiation fails and the engine resamples to a rate the DAC takes.
        LOGE("DAC clock is at %u Hz after asking for %d Hz — refusing to stream at the wrong rate",
             confirmed, sampleRate);
        reset_format_state();
        g_confirmed_sample_rate = static_cast<int>(confirmed);
        chosenIdx = -1;
    }
    if (chosenIdx >= 0) {
        g_active_alt_idx = chosenIdx;
        g_negotiated_sample_rate = sampleRate;
        g_cached_sample_rate = sampleRate;
        g_cached_bit_depth = bitDepth;
        g_cached_channels = channels;
        g_cached_native_dsd = wantDsd;
        g_native_dsd = wantDsd;
        // Do NOT reset hardware volume to 0 dB here: Kotlin immediately applies the user's
        // chosen USB volume mode (Hardware/Software/Fixed) via syncSystemVolumeToDac(),
        // avoiding a transient full-scale volume jump on connect or sample-rate switches.
    } else {
        LOGE("Format negotiation failed — DAC cannot stream at %d Hz / %d-bit / %d ch. "
             "Check that the requested format is supported and the DAC is still connected.",
             sampleRate, bitDepth, channels);
    }
    return chosenIdx >= 0 ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeReleaseUsb(
        JNIEnv * /*env*/, jobject /*thiz*/) {

    LOGI("nativeReleaseUsb — tearing down USB DAC session");

    // Clear the ready flag before touching the stream so any concurrent
    // PCM pushes bail out immediately.
    g_iso_stream_ready.store(false, std::memory_order_release);

    // Phase 5 teardown: stop the ISO stream and cancel all pending transfers
    if (g_iso_stream != nullptr) {
        g_iso_stream->stop();
        delete g_iso_stream;
        g_iso_stream = nullptr;
        LOGI("ISO stream torn down");
    }

    if (g_usb_handle != nullptr) {
        if (g_claimed_interfaces_mask != 0) {
            // Loop backwards over all possible interface indices
            for (int i = 31; i >= 0; i--) {
                if (g_claimed_interfaces_mask & (1U << i)) {
                    libusb_release_interface(g_usb_handle, i);
                }
            }
            g_claimed_interfaces_mask = 0;
            LOGD("USB interfaces released");
        }
        libusb_close(g_usb_handle);
        g_usb_handle = nullptr;
        LOGI("libusb device handle closed");
    }

    if (g_usb_ctx != nullptr) {
        libusb_exit(g_usb_ctx);
        g_usb_ctx = nullptr;
        LOGI("libusb context destroyed");
    }

    g_device_info_valid = false;
    g_iso_stream_ready.store(false, std::memory_order_release);
    reset_format_state();
    g_supported_rate_count = -1;
}

JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeStartStream(
        JNIEnv * /*env*/, jobject /*thiz*/) {

    if (g_usb_handle == nullptr) {
        LOGE("nativeStartStream called but no USB device is open");
        return JNI_FALSE;
    }
    if (!g_device_info_valid || g_device_info.altSettingCount == 0) {
        LOGE("nativeStartStream called before format negotiation completed");
        return JNI_FALSE;
    }
    if (g_active_alt_idx < 0 || g_active_alt_idx >= g_device_info.altSettingCount) {
        LOGE("nativeStartStream called but no alt-setting has been negotiated yet");
        return JNI_FALSE;
    }

    if (g_iso_stream != nullptr) {
        g_iso_stream_ready.store(false, std::memory_order_release);
        g_iso_stream->stop();
        delete g_iso_stream;
        g_iso_stream = nullptr;
    }

    // Determine physical USB bus speed to calculate accurate frame intervals
    libusb_device *dev = libusb_get_device(g_usb_handle);
    int device_speed = libusb_get_device_speed(dev);

    const char *speed_desc = (device_speed == LIBUSB_SPEED_FULL) ? "Full Speed (1ms)" :
                             (device_speed >= LIBUSB_SPEED_HIGH) ? "High Speed (125µs)" : "Unknown";

    const UacAltSetting &chosen = g_device_info.altSettings[g_active_alt_idx];
    LOGI("Starting stream with negotiated alt-setting %d (endpoint=0x%02X, subslot=%d, bits=%d, rate=%d Hz) via %s",
         chosen.bAlternateSetting, chosen.endpointAddress,
         chosen.bSubslotSize, chosen.bBitResolution, g_negotiated_sample_rate, speed_desc);

    g_iso_stream = new UsbIsoStream();
    g_iso_stream->setDither(g_dither_type.load(std::memory_order_relaxed));
    g_iso_stream->setNativeDsd(g_native_dsd);

    const bool ok = g_iso_stream->start(
            g_usb_ctx, g_usb_handle, chosen,
            chosen.bSubslotSize, chosen.bBitResolution, g_negotiated_sample_rate, device_speed);

    if (!ok) {
        delete g_iso_stream;
        g_iso_stream = nullptr;
        LOGE("Failed to start isochronous stream");
        return JNI_FALSE;
    }

    // Mark the stream as fully ready only after URBs are in flight.
    g_iso_stream_ready.store(true, std::memory_order_release);

    LOGI("Isochronous USB audio stream started");
    return JNI_TRUE;
}

JNIEXPORT void JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeStopStream(
        JNIEnv * /*env*/, jobject /*thiz*/) {

    // Clear the ready flag first so any in-flight PCM pushes bail out
    // immediately instead of racing with the teardown below.
    g_iso_stream_ready.store(false, std::memory_order_release);

    if (g_iso_stream == nullptr)
        return;

    LOGI("nativeStopStream — halting isochronous pipeline");
    g_iso_stream->stop();
    delete g_iso_stream;
    g_iso_stream = nullptr;
    LOGI("Isochronous USB audio stream stopped");
}

/**
 * Dither for the samples sent to the DAC: [type] is core Dither.TYPE_*, or -1 for off (Kotlin
 * passes -1 for DoP and bit-perfect). Kept for the next stream too.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeSetDither(
        JNIEnv * /*env*/, jobject /*thiz*/, jint type) {
    const int t = type >= 0 ? static_cast<int>(type) : -1;
    g_dither_type.store(t, std::memory_order_relaxed);
    // Same guard as nativePushPcm: only touch a stream that is fully running.
    if (g_iso_stream_ready.load(std::memory_order_acquire) && g_iso_stream) g_iso_stream->setDither(t);
}

/** Bits the DAC really receives per sample (16, 24 or 32), or 0 when no stream is open. */
JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeGetOutputDepth(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    if (!g_iso_stream_ready.load(std::memory_order_acquire) || g_iso_stream == nullptr) return 0;
    return g_iso_stream->outputDepth();
}

JNIEXPORT jint JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativePushPcm(
        JNIEnv *env, jobject /*thiz*/,
        jfloatArray samples, jint offset, jint count) {

    // Use the atomic ready flag as the primary gate.  This is more precise
    // than checking g_iso_stream->isRunning() because it guarantees the
    // stream object exists AND all URBs are in flight.  Dropping PCM frames
    // here is harmless — the ring buffer will fill once the DSP restarts
    // after the stream comes online, and logging every dropped frame at
    // ERROR level (as we used to) flooded logcat on slower DACs.
    if (!g_iso_stream_ready.load(std::memory_order_acquire)) {
        return 0;
    }

    // Pinned, not copied: GetFloatArrayElements copied the whole array into new memory on every
    // block (ART, movable arrays). Safe here because pushPcm only writes the lock-free ring
    // buffer: it never blocks and makes no JNI call inside the critical region.
    auto *ptr = static_cast<jfloat *>(env->GetPrimitiveArrayCritical(samples, nullptr));
    if (ptr == nullptr) {
        LOGE("Failed to pin the float array");
        return 0;
    }

    const int written = g_iso_stream->pushPcm(ptr + offset, count);
    env->ReleasePrimitiveArrayCritical(samples, ptr, JNI_ABORT);
    return written;
}

JNIEXPORT void JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeFlushStream(
        JNIEnv * /*env*/, jobject /*thiz*/) {

    if (!g_iso_stream_ready.load(std::memory_order_acquire) || g_iso_stream == nullptr) {
        LOGD("nativeFlushStream — stream not running, nothing to flush");
        return;
    }

    g_iso_stream->flushRingBuffer();
    LOGD("nativeFlushStream — ring buffer cleared after seek");
}

JNIEXPORT void JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeSetVolume(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jshort volumeDb256) {

    if (g_usb_handle == nullptr || !g_device_info_valid) {
        LOGD("nativeSetVolume — no active DAC to set volume on, ignoring");
        return;
    }

    LOGI("nativeSetVolume — pushing %d/256 dB (≈ %.1f dB) to DAC",
         volumeDb256, static_cast<float>(volumeDb256) / 256.0f);
    uac_set_volume(g_usb_handle, &g_device_info, static_cast<int16_t>(volumeDb256));
}

/**
 * Returns the estimated playback position for the active USB DAC stream in
 * microseconds. Delegates to [UsbIsoStream::getPlaybackPositionUs] which
 * computes the position from the ring buffer's write counter and current fill.
 *
 * @param env          JNI environment pointer.
 * @param thiz         Calling object (unused).
 * @param channelCount Number of interleaved output channels.
 * @param sampleRate   Negotiated sample rate in Hz.
 * @return Position in microseconds, or -1 if the stream is not running.
 */
JNIEXPORT jlong JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeGetPlaybackPositionUs(
        JNIEnv * /*env*/, jobject /*thiz*/,
        jint channelCount, jint sampleRate) {

    if (g_iso_stream == nullptr || !g_iso_stream->isRunning()) {
        return -1L;
    }
    return static_cast<jlong>(
            g_iso_stream->getPlaybackPositionUs(
                    static_cast<int>(channelCount),
                    static_cast<int>(sampleRate)));
}

/**
 * Returns the measured queued audio depth of the active USB DAC stream in
 * microseconds (ring buffer fill + in-flight URB frames), or -1 if stopped.
 */
JNIEXPORT jlong JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeGetBufferedLatencyUs(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    if (g_iso_stream == nullptr || !g_iso_stream->isRunning()) {
        return -1L;
    }
    return static_cast<jlong>(g_iso_stream->getBufferedLatencyUs());
}

/**
 * Returns {sampleRate, bitResolution, subslotBytes, channels} of the format last negotiated with
 * the DAC, or null when nothing is negotiated. DoP uses it to check that the DAC really runs at
 * the DoP rate with at least 24 bits before any DoP sample is heard.
 */
JNIEXPORT jintArray JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeGetActiveFormat(
        JNIEnv *env, jobject /*thiz*/) {
    if (!g_device_info_valid || g_active_alt_idx < 0 ||
        g_active_alt_idx >= g_device_info.altSettingCount || g_negotiated_sample_rate <= 0) {
        return nullptr;
    }
    const UacAltSetting &alt = g_device_info.altSettings[g_active_alt_idx];
    const jint values[5] = {
            static_cast<jint>(g_negotiated_sample_rate),
            static_cast<jint>(alt.bBitResolution),
            static_cast<jint>(alt.bSubslotSize),
            static_cast<jint>(alt.bNrChannels),
            static_cast<jint>(g_native_dsd ? 1 : 0)};
    jintArray out = env->NewIntArray(5);
    if (out != nullptr) env->SetIntArrayRegion(out, 0, 5, values);
    return out;
}

/**
 * True when the DAC has a native (raw) DSD alt-setting for [channels]: UAC2, raw-data format,
 * 4-byte slots. Only that, from the descriptors; whether it plays is up to the DAC.
 */
JNIEXPORT jboolean JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeHasNativeDsd(
        JNIEnv * /*env*/, jobject /*thiz*/, jint channels) {
    if (g_usb_handle == nullptr || !ensure_device_parsed()) return JNI_FALSE;
    if (g_device_info.uacVersion != 2) return JNI_FALSE;
    for (int i = 0; i < g_device_info.altSettingCount; i++) {
        const UacAltSetting &alt = g_device_info.altSettings[i];
        if (alt.endpointAddress != 0 && alt.bFormatType == FORMAT_TYPE_I &&
            uac_alt_is_raw_dsd(alt) && alt.bSubslotSize == 4 && alt.bNrChannels == channels) {
            return JNI_TRUE;
        }
    }
    return JNI_FALSE;
}

/**
 * The standard sample rates the DAC accepts (UAC1 format descriptors or a UAC2 clock
 * RANGE request), or an empty array when the DAC doesn't say.
 */
JNIEXPORT jintArray JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeGetSupportedRates(
        JNIEnv *env, jobject /*thiz*/) {
    if (g_usb_handle == nullptr || !ensure_device_parsed()) return env->NewIntArray(0);
    if (g_supported_rate_count < 0) {
        g_supported_rate_count = uac_read_supported_rates(
                g_usb_handle, &g_device_info, g_supported_rates,
                static_cast<int>(sizeof(g_supported_rates) / sizeof(g_supported_rates[0])));
    }
    const int n = g_supported_rate_count > 0 ? g_supported_rate_count : 0;
    jintArray out = env->NewIntArray(n);
    if (out == nullptr || n == 0) return out;
    jint tmp[sizeof(g_supported_rates) / sizeof(g_supported_rates[0])];
    for (int i = 0; i < n; i++) tmp[i] = static_cast<jint>(g_supported_rates[i]);
    env->SetIntArrayRegion(out, 0, n, tmp);
    return out;
}

/**
 * {confirmedRate, feedbackActive, measuredRateMilliHz}: the rate the DAC reported after the
 * last rate change (0 if it doesn't answer), whether an async feedback endpoint is steering
 * the packet sizes, and the DAC clock it measures (0 until known).
 */
JNIEXPORT jintArray JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeGetStreamInfo(
        JNIEnv *env, jobject /*thiz*/) {
    jint values[3] = {static_cast<jint>(g_confirmed_sample_rate), 0, 0};
    if (g_iso_stream != nullptr && g_iso_stream_ready.load(std::memory_order_acquire)) {
        values[1] = g_iso_stream->hasFeedback() ? 1 : 0;
        values[2] = static_cast<jint>(g_iso_stream->measuredRateMilliHz());
    }
    jintArray out = env->NewIntArray(3);
    if (out != nullptr) env->SetIntArrayRegion(out, 0, 3, values);
    return out;
}

/**
 * Puts the streaming interface back on its zero-bandwidth alt-setting so the DAC can idle
 * (called after a long pause). The next negotiation programs the format again.
 */
JNIEXPORT void JNICALL
Java_com_madmax_player_engine_usb_UsbDacDriver_nativeIdle(
        JNIEnv * /*env*/, jobject /*thiz*/) {
    if (g_usb_handle == nullptr || !g_device_info_valid) return;
    g_iso_stream_ready.store(false, std::memory_order_release);
    if (g_iso_stream != nullptr) {
        g_iso_stream->stop();
        delete g_iso_stream;
        g_iso_stream = nullptr;
    }
    const int ret = libusb_set_interface_alt_setting(g_usb_handle, g_device_info.asInterfaceNumber, 0);
    if (ret != LIBUSB_SUCCESS) {
        LOGW("Idle: alt-setting 0 failed: %s", libusb_strerror((libusb_error) ret));
    } else {
        LOGI("DAC idle: streaming interface %d on alt-setting 0", g_device_info.asInterfaceNumber);
    }
    reset_format_state();
}

} // extern "C"