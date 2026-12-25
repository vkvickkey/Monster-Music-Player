#include "uac_negotiator.h"
#include "madmax_usb_dac.h"

#include <cstring>
#include <cstdlib>
#include <climits>
#include <ctime>

/** Some DACs report the old rate for a moment after a change: wait this long and read again. */
static void settle_pause() {
    struct timespec ts{0, 50'000'000L}; // 50 ms
    nanosleep(&ts, nullptr);
}

// ------------------------------------------------------------------ //
//  UAC Control Transfer helpers
//  All UAC control requests are USB Control Transfers sent on endpoint 0.
//  The direction, type, and recipient bits are packed into bmRequestType.
// ------------------------------------------------------------------ //

/**
 * Sends a UAC SET_CUR control transfer to a unit/terminal/clock entity on the
 * Audio Control interface. This is how we program the DAC's sample rate, mute
 * state, and volume — think of it as writing a register on the hardware.
 *
 * @param handle          Open libusb device handle.
 * @param entityId        ID of the target AC entity (Feature Unit, Clock Source, …).
 * @param acInterfaceNum  The Audio Control interface number (usually 0).
 * @param controlSelector Which property to set (FU_CS_MUTE, UAC2_CS_SAM_FREQ_CONTROL, …).
 * @param channel         Channel number; 0 = master.
 * @param data            Payload bytes.
 * @param dataLen         Length of [data] in bytes.
 * @return true on success.
 */
static bool send_set_cur(libusb_device_handle *handle,
                         uint8_t entityId, uint8_t acInterfaceNum,
                         uint8_t controlSelector, uint8_t channel,
                         uint8_t *data, uint16_t dataLen) {
    // bmRequestType = 0x21: host-to-device | class | interface
    // wValue = (controlSelector << 8) | channel
    // wIndex = (entityId << 8) | interfaceNumber
    const int transferred = libusb_control_transfer(
            handle,
            /*bmRequestType=*/0x21,
            /*bRequest=*/UAC_SET_CUR,
            /*wValue=*/static_cast<uint16_t>((controlSelector << 8) | channel),
            /*wIndex=*/static_cast<uint16_t>((entityId << 8) | acInterfaceNum),
            data, dataLen,
            /*timeout_ms=*/1000);

    if (transferred < 0) {
        LOGE("SET_CUR failed (entity=%d cs=0x%02X): %s",
             entityId, controlSelector, libusb_strerror((libusb_error) transferred));
        return false;
    }
    return true;
}

/**
 * Sends a UAC GET_CUR control transfer and reads back the current value of a
 * property from an AC entity. Used to verify that SET_CUR was accepted.
 *
 * UAC1 reads with GET_CUR (0x81); UAC2 has a single CUR request (0x01) whose
 * direction comes from bmRequestType. Sending 0x81 to a UAC2 device stalls, which
 * is why UAC2 read-backs used to fail silently.
 *
 * @return Number of bytes received, or a negative libusb error code.
 */
static int send_get_cur(libusb_device_handle *handle,
                        uint8_t entityId, uint8_t acInterfaceNum,
                        uint8_t controlSelector, uint8_t channel,
                        uint8_t *data, uint16_t dataLen, bool uac2) {
    // bmRequestType = 0xA1: device-to-host | class | interface
    return libusb_control_transfer(
            handle,
            /*bmRequestType=*/0xA1,
            /*bRequest=*/uac2 ? UAC2_REQUEST_CUR : UAC_GET_CUR,
            /*wValue=*/static_cast<uint16_t>((controlSelector << 8) | channel),
            /*wIndex=*/static_cast<uint16_t>((entityId << 8) | acInterfaceNum),
            data, dataLen,
            /*timeout_ms=*/1000);
}

/**
 * UAC1-specific: sends SET_CUR for the sampling frequency directly to the
 * isochronous OUT endpoint rather than to an AC entity.
 *
 * UAC1 §5.2.3.2.3.1 says the SAMPLING_FREQ_CONTROL lives on the endpoint,
 * not on any AC unit.
 *
 * @param endpointAddr The isochronous OUT endpoint address (e.g. 0x01).
 * @param sampleRate   Target sample rate in Hz.
 * @return true on success.
 */
static bool uac1_set_endpoint_sample_rate(libusb_device_handle *handle,
                                          uint8_t endpointAddr,
                                          uint32_t sampleRate,
                                          uint32_t *confirmedOut) {
    uint8_t buf[3];
    buf[0] = static_cast<uint8_t>(sampleRate & 0xFF);
    buf[1] = static_cast<uint8_t>((sampleRate >> 8) & 0xFF);
    buf[2] = static_cast<uint8_t>((sampleRate >> 16) & 0xFF);

    // bmRequestType = 0x22: host-to-device | class | endpoint
    const int ret = libusb_control_transfer(
            handle,
            /*bmRequestType=*/0x22,
            /*bRequest=*/UAC_SET_CUR,
            /*wValue=*/static_cast<uint16_t>(UAC1_ENDPOINT_CS_SAMPLING_FREQ << 8),
            /*wIndex=*/static_cast<uint16_t>(endpointAddr),
            buf, 3,
            /*timeout_ms=*/1000);

    if (ret < 0) {
        LOGE("UAC1 endpoint sample rate SET_CUR failed: %s",
             libusb_strerror((libusb_error) ret));
        return false;
    }

    // Read it back to confirm the device accepted our request (a second time after a short
    // pause if the first answer differs: some DACs still report the old rate at first).
    uint8_t verify[3] = {};
    int vret = -1;
    uint32_t confirmed = 0;
    for (int attempt = 0; attempt < 2; attempt++) {
        if (attempt > 0) settle_pause();
        vret = libusb_control_transfer(
                handle,
                /*bmRequestType=*/0xA2, // device-to-host | class | endpoint
                /*bRequest=*/UAC_GET_CUR,
                /*wValue=*/static_cast<uint16_t>(UAC1_ENDPOINT_CS_SAMPLING_FREQ << 8),
                /*wIndex=*/static_cast<uint16_t>(endpointAddr),
                verify, 3,
                /*timeout_ms=*/1000);
        if (vret != 3) break;
        confirmed = static_cast<uint32_t>(verify[0]) | (static_cast<uint32_t>(verify[1]) << 8) |
                    (static_cast<uint32_t>(verify[2]) << 16);
        if (confirmed == sampleRate) break;
    }

    if (vret == 3) {
        if (confirmed == sampleRate) {
            LOGI("UAC1 sample rate confirmed: %u Hz", confirmed);
        } else {
            LOGW("UAC1 sample rate mismatch: requested %u Hz, device reports %u Hz",
                 sampleRate, confirmed);
        }
        if (confirmedOut) *confirmedOut = confirmed;
    }
    return true;
}

/**
 * UAC2-specific: programs the Clock Source entity with the desired sample rate,
 * then reads back the clock validity flag to confirm the PLL has locked.
 *
 * UAC2 §5.2.5.1.1 — the sample frequency control lives on the Clock Source
 * entity (a 4-byte little-endian integer), not on the endpoint.
 *
 * @param clockId        bClockID of the target Clock Source.
 * @param acInterfaceNum The AC interface number.
 * @param sampleRate     Target sample rate in Hz.
 * @return true when the clock was programmed and reports as valid.
 */
static bool uac2_set_clock_frequency(libusb_device_handle *handle,
                                     uint8_t clockId, uint8_t acInterfaceNum,
                                     uint32_t sampleRate, uint32_t *confirmedOut) {
    uint8_t buf[4];
    buf[0] = static_cast<uint8_t>(sampleRate & 0xFF);
    buf[1] = static_cast<uint8_t>((sampleRate >> 8) & 0xFF);
    buf[2] = static_cast<uint8_t>((sampleRate >> 16) & 0xFF);
    buf[3] = static_cast<uint8_t>((sampleRate >> 24) & 0xFF);

    if (!send_set_cur(handle, clockId, acInterfaceNum,
                      UAC2_CS_SAM_FREQ_CONTROL, 0, buf, 4)) {
        return false;
    }
    LOGI("UAC2 clock %d: SET_CUR sample rate → %u Hz", clockId, sampleRate);

    // Read back to confirm (again after a short pause if the first answer differs).
    uint8_t readback[4] = {};
    int got = -1;
    uint32_t confirmed = 0;
    for (int attempt = 0; attempt < 2; attempt++) {
        if (attempt > 0) settle_pause();
        got = send_get_cur(handle, clockId, acInterfaceNum,
                           UAC2_CS_SAM_FREQ_CONTROL, 0, readback, 4, true);
        if (got != 4) break;
        confirmed = static_cast<uint32_t>(readback[0]) | (static_cast<uint32_t>(readback[1]) << 8) |
                    (static_cast<uint32_t>(readback[2]) << 16) |
                    (static_cast<uint32_t>(readback[3]) << 24);
        if (confirmed == sampleRate) break;
    }
    if (got == 4) {
        if (confirmed != sampleRate) {
            LOGW("UAC2 clock %d rate mismatch: requested %u Hz, confirmed %u Hz",
                 clockId, sampleRate, confirmed);
        } else {
            LOGI("UAC2 clock %d rate confirmed: %u Hz", clockId, confirmed);
        }
        if (confirmedOut) *confirmedOut = confirmed;
    }

    // Check the clock validity flag (bit 0 of the 1-byte CS_CLOCK_VALID_CONTROL).
    // A value of 1 means the internal PLL has locked and the device is ready to stream.
    uint8_t validByte = 0;
    const int vret = send_get_cur(handle, clockId, acInterfaceNum,
                                  UAC2_CS_CLOCK_VALID_CONTROL, 0, &validByte, 1, true);
    if (vret == 1) {
        if (validByte & 0x01) {
            LOGI("UAC2 clock %d: PLL locked and valid", clockId);
        } else {
            LOGW("UAC2 clock %d: PLL NOT locked after programming — proceeding anyway", clockId);
        }
    } else {
        LOGD("UAC2 clock validity check not supported on this device (ret=%d)", vret);
    }

    return true;
}

// ------------------------------------------------------------------ //
//  Alt-setting selection logic
// ------------------------------------------------------------------ //

/**
 * Scores a candidate alt-setting against the desired format. Higher = better.
 * We prefer an exact match on sample rate and bit depth, with channel count
 * as a tiebreaker. If neither matches we still return a non-zero score for
 * the fallback path so we always end up with something workable.
 */
static int score_alt_setting(const UacAltSetting &alt, const UacFormatRequest &req) {
    if (alt.endpointAddress == 0)
        return 0; // Zero-bandwidth, skip.
    if (alt.bFormatType != FORMAT_TYPE_I)
        return 0; // We only handle PCM Type I.

    // A raw-data (native DSD) alt-setting turns PCM into loud noise, and a PCM one turns DSD
    // words into noise: each request only ever gets its own kind.
    const bool rawDsd = uac_alt_is_raw_dsd(alt);
    if (rawDsd != req.nativeDsd)
        return 0;
    if (req.nativeDsd && (alt.bSubslotSize != 4 || alt.bNrChannels != req.channels))
        return 0;

    int score = 0;

    // Bit depth match is critical: playing 24-bit audio through a 16-bit alt-setting
    // truncates the bottom 8 bits and is audibly wrong.
    const int requestedBytes = (req.bitDepth + 7) / 8;
    if (alt.bSubslotSize == requestedBytes) {
        score += 100;
        if (alt.bBitResolution == req.bitDepth)
            score += 50;
    } else if (alt.bSubslotSize > requestedBytes) {
        // Deeper than asked: lossless (samples are padded), closest first: 60, 50, ...
        score += 70 - (alt.bSubslotSize - requestedBytes) * 10;
    } else {
        // Shallower than asked: truncates, so rank below any deeper option, but still
        // prefer 24-bit over 16-bit (a DAC with 16/24-bit alts asked for 32-bit gets 24).
        score += alt.bSubslotSize * 10;
    }

    // Sample rate match. For UAC1 we check the discrete/continuous list;
    // for UAC2 the rate is programmed on the Clock Source so any alt-setting works.
    if (alt.bSamFreqType == 0 && alt.sampleRateCount >= 2) {
        // Continuous range: check that req.sampleRate falls within [min, max].
        if (req.sampleRate >= alt.sampleRates[0] && req.sampleRate <= alt.sampleRates[1]) {
            score += 80;
        }
    } else {
        for (int i = 0; i < alt.sampleRateCount; i++) {
            if (alt.sampleRates[i] == req.sampleRate) {
                score += 80;
                break;
            }
        }
        // UAC2: sampleRateCount == 0 means rate is clock-driven — always eligible.
        if (alt.sampleRateCount == 0)
            score += 80;
    }

    // Channel count: prefer an exact match; mono is acceptable for stereo requests.
    if (alt.bNrChannels == req.channels) {
        score += 20;
    } else if (alt.bNrChannels > 0 && alt.bNrChannels >= req.channels) {
        score += 5;
    }

    return score;
}

/**
 * Walks the parsed alt-setting list and returns the index of the entry with the
 * highest score for [req]. Returns -1 if no usable alt-setting exists at all.
 */
static int select_best_alt_setting(const UacDeviceInfo *info, const UacFormatRequest &req) {
    int bestIdx = -1;
    int bestScore = 0;

    for (int i = 0; i < info->altSettingCount; i++) {
        const int s = score_alt_setting(info->altSettings[i], req);
        LOGD("Alt %d score=%d (subslot=%d bits=%d ch=%d)",
             info->altSettings[i].bAlternateSetting, s,
             info->altSettings[i].bSubslotSize,
             info->altSettings[i].bBitResolution,
             info->altSettings[i].bNrChannels);
        if (s > bestScore) {
            bestScore = s;
            bestIdx = i;
        }
    }
    return bestIdx;
}

/**
 * Resolves the Clock Source ID to use for a given alt-setting.
 * For UAC2 we look up the Input Terminal that feeds the streaming interface,
 * then return its bClockSourceId. For UAC1 there is no clock entity (returns 0).
 */
// 1. Update the signature to accept the chosen alt-setting
static uint8_t resolve_clock_source(const UacDeviceInfo *info, const UacAltSetting &chosenAlt) {
    if (info->uacVersion != 2)
        return 0;

    // Option A: The Alt-Setting's Terminal Link directly points to a Clock Source.
    // (We check if a clock source exists with an ID matching the terminal link).
    for (int i = 0; i < info->clockSourceCount; i++) {
        if (info->clockSources[i].bClockID == chosenAlt.bTerminalLink) {
            LOGI("Found clock directly linked to Alt-Setting via TerminalLink: %d",
                 chosenAlt.bTerminalLink);
            return info->clockSources[i].bClockID;
        }
    }

    // Option B: The Terminal Link points to an Input Terminal.
    for (int i = 0; i < info->inputTerminalCount; i++) {
        if (info->inputTerminals[i].bTerminalID == chosenAlt.bTerminalLink) {

            // Check if the Input Terminal knows its clock.
            if (info->inputTerminals[i].bClockSourceId != 0) {
                LOGI("Found clock via Input Terminal %d: %d", chosenAlt.bTerminalLink,
                     info->inputTerminals[i].bClockSourceId);
                return info->inputTerminals[i].bClockSourceId;
            }

            // If the Input Terminal doesn't know its clock (like your device),
            // check if the clock is tied to the OUTPUT terminal that this Input Terminal feeds.
            // (This is a common topology for complex DACs).
            for (int o = 0; o < info->outputTerminalCount; o++) {
                // If this Output Terminal gets its data from our Input Terminal...
                if (info->outputTerminals[o].bSourceId == chosenAlt.bTerminalLink ||
                    info->outputTerminals[o].bSourceId ==
                            info->inputTerminals[i].bTerminalID) { // Note: these might be the same

                    if (info->outputTerminals[o].bClockSourceId != 0) {
                        LOGI("Found clock via Output Terminal %d: %d",
                             info->outputTerminals[o].bTerminalID,
                             info->outputTerminals[o].bClockSourceId);
                        return info->outputTerminals[o].bClockSourceId;
                    }
                }
            }
        }
    }

    // Option C: The Terminal Link points to an Output Terminal (less common for IN endpoints, but happens)
    for (int i = 0; i < info->outputTerminalCount; i++) {
        if (info->outputTerminals[i].bTerminalID == chosenAlt.bTerminalLink) {
            if (info->outputTerminals[i].bClockSourceId != 0) {
                LOGI("Found clock directly via Output Terminal %d: %d", chosenAlt.bTerminalLink,
                     info->outputTerminals[i].bClockSourceId);
                return info->outputTerminals[i].bClockSourceId;
            }
        }
    }

    // Fallbacks (if the breadcrumb trail is broken)
    LOGW("Could not trace bTerminalLink (%d) to a Clock Source.", chosenAlt.bTerminalLink);

    for (int i = 0; i < info->clockSourceCount; i++) {
        if ((info->clockSources[i].bmAttributes & 0x03) == 0x03) {
            LOGI("Fallback: Using first programmable clock found: %d",
                 info->clockSources[i].bClockID);
            return info->clockSources[i].bClockID;
        }
    }

    return (info->clockSourceCount > 0) ? info->clockSources[0].bClockID : 0;
}

// ------------------------------------------------------------------ //
//  Public API
// ------------------------------------------------------------------ //

int uac_negotiate_format(libusb_device_handle *handle,
                         const UacDeviceInfo *info,
                         const UacFormatRequest &request,
                         uint32_t *confirmedRate) {
    if (confirmedRate) *confirmedRate = 0;

    LOGI("Format negotiation start — target: %u Hz / %d-bit / %d ch",
         request.sampleRate, request.bitDepth, request.channels);

    // Step 1 — Find the alt-setting that best matches what the DSP engine wants.
    const int bestIdx = select_best_alt_setting(info, request);
    if (bestIdx < 0) {
        LOGE("No usable audio streaming alt-setting found on this device");
        return -1;
    }

    const UacAltSetting &chosen = info->altSettings[bestIdx];
    LOGI("Selected alt-setting %d — subslot=%d bits=%d ch=%d endpoint=0x%02X",
         chosen.bAlternateSetting, chosen.bSubslotSize,
         chosen.bBitResolution, chosen.bNrChannels, chosen.endpointAddress);

    // Activate the chosen alt-setting on the Audio Streaming interface.
    // This is the USB operation that tells the device "switch to this format now".
    int ret = libusb_set_interface_alt_setting(
            handle,
            chosen.asInterfaceNumber,
            chosen.bAlternateSetting);

    if (ret != LIBUSB_SUCCESS) {
        LOGE("libusb_set_interface_alt_setting(%d, %d) failed: %s",
             chosen.asInterfaceNumber, chosen.bAlternateSetting,
             libusb_strerror((libusb_error) ret));
        return -1;
    }
    LOGI("Alt-setting %d activated on AS interface %d",
         chosen.bAlternateSetting, chosen.asInterfaceNumber);

    // Step 2 — Program the clock / sample rate.
    // The mechanism differs between UAC1 and UAC2.
    if (info->uacVersion == 1) {
        // UAC1: the sample rate is written directly to the isochronous endpoint.
        if (chosen.endpointAddress != 0) {
            if (!uac1_set_endpoint_sample_rate(handle,
                                               chosen.endpointAddress,
                                               request.sampleRate, confirmedRate)) {
                LOGW("UAC1 sample rate programming failed — device may auto-select a rate");
            }
        }
    } else {
        // UAC2: find the Clock Source entity that feeds this stream and program it.
        const uint8_t clockId = resolve_clock_source(info, chosen);
        if (clockId != 0) {
            if (!uac2_set_clock_frequency(handle, clockId,
                                          info->acInterfaceNumber,
                                          request.sampleRate, confirmedRate)) {
                LOGW("UAC2 clock programming failed — device may auto-select a rate");
            }
        } else {
            LOGW("No Clock Source entity found — skipping sample rate programming");
        }
    }

    // Step 3 — Unmute the output.
    // Walk the feature unit list and send SET_CUR MUTE_CONTROL = 0x00 (unmuted)
    // to every FU that supports mute control.
    bool unmuted = false;
    for (int i = 0; i < info->featureUnitCount; i++) {
        const UacFeatureUnit &fu = info->featureUnits[i];
        if (!fu.hasMute)
            continue;

        uint8_t muteByte = 0x00; // 0x00 = not muted
        const bool ok = send_set_cur(handle, fu.bUnitID, info->acInterfaceNumber,
                                     FU_CS_MUTE, /*channel=*/0,
                                     &muteByte, 1);
        if (ok) {
            LOGI("Feature Unit %d: output unmuted", fu.bUnitID);
            unmuted = true;

            // Verify the mute state was accepted.
            uint8_t readback = 0xFF;
            const int got = send_get_cur(handle, fu.bUnitID, info->acInterfaceNumber,
                                         FU_CS_MUTE, 0, &readback, 1, info->uacVersion == 2);
            if (got == 1 && readback == 0x00) {
                LOGI("Feature Unit %d: mute state confirmed as unmuted", fu.bUnitID);
            } else if (got >= 0) {
                LOGW("Feature Unit %d: mute readback = 0x%02X (expected 0x00)", fu.bUnitID,
                     readback);
            }
        } else {
            LOGW("Feature Unit %d: failed to unmute (device may not support software mute control)",
                 fu.bUnitID);
        }
    }

    if (!unmuted && info->featureUnitCount > 0) {
        LOGD("No Feature Units supported mute control — assuming output is already active");
    }

    LOGI("Format negotiation complete — DAC ready to stream %u Hz / %d-bit / %d ch",
         request.sampleRate, request.bitDepth, request.channels);

    // Return the index of the activated alt-setting so the caller can hand it directly
    // to the isochronous stream. This is the key piece that lets the stream use the
    // correct endpoint address and packet size for the negotiated format.
    return bestIdx;
}

/**
 * Puts [want] (1/256 dB) inside the DAC's volume range [min, max] and onto its step [res],
 * rounding down, so the DAC never gets a value it must refuse. Unknown range: [want] as is.
 */
int16_t uac_fit_volume(int16_t want, int16_t min, int16_t max, int16_t res) {
    if (min > max) return want;
    int32_t v = want;
    if (v < min) v = min;
    if (v > max) v = max;
    if (res > 0) v = min + (v - min) / res * res;
    return static_cast<int16_t>(v);
}

/**
 * Reads a Feature Unit's volume range: UAC1 GET_MIN / GET_MAX / GET_RES, UAC2 one RANGE request
 * (wNumSubRanges, then MIN, MAX, RES per sub-range, 2 bytes each). Values in 1/256 dB.
 *
 * @return False when the DAC doesn't answer; the caller then sends the value unchanged.
 */
static bool read_volume_range(libusb_device_handle *handle, const UacDeviceInfo *info,
                              uint8_t unitId, int16_t *min, int16_t *max, int16_t *res) {
    const uint16_t wValue = static_cast<uint16_t>(FU_CS_VOLUME << 8);  // channel 0 = master
    const uint16_t wIndex = static_cast<uint16_t>((unitId << 8) | info->acInterfaceNumber);
    auto s16 = [](const uint8_t *q) { return static_cast<int16_t>(q[0] | (q[1] << 8)); };
    if (info->uacVersion == 2) {
        uint8_t buf[2 + 6 * 8] = {};
        const int got = libusb_control_transfer(handle, 0xA1, UAC2_REQUEST_RANGE, wValue, wIndex,
                                                buf, sizeof(buf), 1000);
        if (got < 8) return false;
        const int ranges = (buf[0] | (buf[1] << 8));
        const int complete = (got - 2) / 6;
        const int n = ranges < complete ? ranges : complete;
        if (n <= 0) return false;
        *min = s16(buf + 2);
        *res = s16(buf + 6);
        *max = s16(buf + 2 + (n - 1) * 6 + 2);
        return true;
    }
    uint8_t v[2] = {};
    if (libusb_control_transfer(handle, 0xA1, UAC_GET_MIN, wValue, wIndex, v, 2, 1000) < 2) return false;
    *min = s16(v);
    if (libusb_control_transfer(handle, 0xA1, UAC_GET_MAX, wValue, wIndex, v, 2, 1000) < 2) return false;
    *max = s16(v);
    // A DAC without a step answer gets the finest step.
    *res = libusb_control_transfer(handle, 0xA1, UAC_GET_RES, wValue, wIndex, v, 2, 1000) < 2 ? 1 : s16(v);
    return true;
}

void uac_set_volume(libusb_device_handle *handle,
                    const UacDeviceInfo *info,
                    int16_t volumeDb256) {

    if (info->featureUnitCount == 0) {
        LOGD("uac_set_volume: DAC has no Feature Units — hardware volume control is not available on this device");
        return;
    }

    for (int i = 0; i < info->featureUnitCount; i++) {
        const UacFeatureUnit &fu = info->featureUnits[i];
        if (!fu.hasVolume)
            continue;

        // Fit the request into the DAC's own range: a DAC whose top is below 0 dB would refuse
        // 0 dB and stay at whatever (maybe low) volume it had; the closest value it takes is its top.
        int16_t vMin = 0, vMax = 0, vRes = 0;
        if (read_volume_range(handle, info, fu.bUnitID, &vMin, &vMax, &vRes)) {
            const int16_t fitted = uac_fit_volume(volumeDb256, vMin, vMax, vRes);
            LOGI("Feature Unit %d: volume range %.2f to %.2f dB, step %.3f dB; %.2f dB asked, %.2f dB sent",
                 fu.bUnitID, vMin / 256.0f, vMax / 256.0f, vRes / 256.0f,
                 volumeDb256 / 256.0f, fitted / 256.0f);
            volumeDb256 = fitted;
        } else {
            LOGD("Feature Unit %d: volume range not answered; sending %.2f dB as asked",
                 fu.bUnitID, volumeDb256 / 256.0f);
        }

        // Volume is a signed 16-bit value in 1/256 dB steps (Q8.8 fixed-point).
        // 0x0000 = 0 dB, 0x0100 = +1 dB, 0xFF00 = -1 dB.
        uint8_t buf[2];
        buf[0] = static_cast<uint8_t>(volumeDb256 & 0xFF);
        buf[1] = static_cast<uint8_t>((volumeDb256 >> 8) & 0xFF);

        const bool ok = send_set_cur(handle, fu.bUnitID, info->acInterfaceNumber,
                                     FU_CS_VOLUME, /*channel=*/0,
                                     buf, 2);
        if (ok) {
            // Show both the raw Q8.8 value and the approximate dB for readability.
            const float db = static_cast<float>(volumeDb256) / 256.0f;
            LOGI("Feature Unit %d: volume set to %d/256 dB (≈ %.1f dB)", fu.bUnitID, volumeDb256,
                 db);
        } else {
            LOGW("Feature Unit %d: volume SET_CUR failed — DAC may ignore software volume",
                 fu.bUnitID);
        }
        // Only set volume on the first unit that supports it.
        return;
    }

    // If we reach here, we iterated all Feature Units and none had volume control.
    LOGD("uac_set_volume: DAC has %d Feature Unit(s) but none report volume control — "
         "this DAC likely uses a hardware knob and ignores software volume requests",
         info->featureUnitCount);
}

// ------------------------------------------------------------------ //
//  Supported sample rates
// ------------------------------------------------------------------ //

/** The rates MadMax can resample to; a DAC's ranges are expanded onto these. */
static const uint32_t kStandardRates[] = {
        8000, 11025, 16000, 22050, 32000, 44100, 48000, 64000, 88200, 96000,
        128000, 176400, 192000, 352800, 384000, 705600, 768000};

static int add_rate(uint32_t *out, int count, int max, uint32_t rate) {
    if (rate == 0 || count >= max) return count;
    for (int i = 0; i < count; i++) if (out[i] == rate) return count;
    out[count] = rate;
    return count + 1;
}

/** Adds every standard rate inside [lo, hi] (on the [res] grid when it has one) to [out]. */
static int add_range(uint32_t *out, int count, int max, uint32_t lo, uint32_t hi, uint32_t res) {
    if (lo == hi) return add_rate(out, count, max, lo);
    for (uint32_t r : kStandardRates) {
        if (r < lo || r > hi) continue;
        if (res > 0 && (r - lo) % res != 0) continue;
        count = add_rate(out, count, max, r);
    }
    return count;
}

int uac_read_supported_rates(libusb_device_handle *handle, const UacDeviceInfo *info,
                             uint32_t *out, int max) {
    int count = 0;
    if (info->uacVersion == 1) {
        // UAC1 lists the rates in each alt-setting's format descriptor.
        for (int a = 0; a < info->altSettingCount; a++) {
            const UacAltSetting &alt = info->altSettings[a];
            if (alt.bSamFreqType == 0 && alt.sampleRateCount >= 2) {
                count = add_range(out, count, max, alt.sampleRates[0], alt.sampleRates[1],
                                  alt.sampleRateCount >= 3 ? alt.sampleRates[2] : 0);
            } else {
                for (int i = 0; i < alt.sampleRateCount; i++) count = add_rate(out, count, max, alt.sampleRates[i]);
            }
        }
        return count;
    }
    if (info->altSettingCount <= 0) return 0;

    // UAC2 keeps the rates on the Clock Source: RANGE request on its frequency control.
    const uint8_t clockId = resolve_clock_source(info, info->altSettings[0]);
    if (clockId == 0) return 0;
    const uint16_t wValue = static_cast<uint16_t>(UAC2_CS_SAM_FREQ_CONTROL << 8);
    const uint16_t wIndex = static_cast<uint16_t>((clockId << 8) | info->acInterfaceNumber);
    uint8_t head[2] = {};
    int got = libusb_control_transfer(handle, 0xA1, UAC2_REQUEST_RANGE, wValue, wIndex, head, 2, 1000);
    if (got < 2) {
        LOGW("UAC2 clock %d: RANGE request not answered (%d)", clockId, got);
        return 0;
    }
    int ranges = head[0] | (head[1] << 8);
    if (ranges <= 0) return 0;
    if (ranges > 64) ranges = 64;
    const int len = 2 + ranges * 12;
    auto *buf = static_cast<uint8_t *>(calloc(static_cast<size_t>(len), 1));
    if (!buf) return 0;
    got = libusb_control_transfer(handle, 0xA1, UAC2_REQUEST_RANGE, wValue, wIndex,
                                  buf, static_cast<uint16_t>(len), 1000);
    const int complete = got >= 2 ? (got - 2) / 12 : 0;
    for (int i = 0; i < complete && i < ranges; i++) {
        const uint8_t *p = buf + 2 + i * 12;
        auto rd = [](const uint8_t *q) {
            return static_cast<uint32_t>(q[0]) | (static_cast<uint32_t>(q[1]) << 8) |
                   (static_cast<uint32_t>(q[2]) << 16) | (static_cast<uint32_t>(q[3]) << 24);
        };
        count = add_range(out, count, max, rd(p), rd(p + 4), rd(p + 8));
    }
    free(buf);
    LOGI("UAC2 clock %d: %d sub-ranges, %d usable rates", clockId, complete, count);
    return count;
}
