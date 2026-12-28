package com.madmax.player.engine.services

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.madmax.player.core.audioinfo.RoutedDevice
import com.madmax.player.engine.managers.OutputProfileManager
import com.madmax.player.engine.output.SampleRatePolicy
import com.madmax.player.engine.utils.BluetoothCodecReader
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.OutputProfilePreferences
import com.madmax.player.repository.models.Audio

/*
 * Format, buffer and output-device helpers for the Audio Info snapshot built by
 * [MadMaxPlayerService]. Moved out of the service file unchanged; the two that need a
 * Context are extensions on it, so the service still calls them the same way.
 */

/**
 * Converts a MIME type string (e.g., `"audio/flac"`) to a short human-readable format
 * label (e.g., `"FLAC"`). Falls back to the subtype in uppercase for unknown types.
 *
 * @param mimeType The MIME type from [Format.sampleMimeType], or `null`.
 * @return A short uppercase label describing the audio format.
 */
internal fun mimeTypeToFormatString(mimeType: String?): String = when {
    mimeType == null -> "Unknown"
    mimeType == com.madmax.player.core.openmpt.TrackerFormats.MIME_TYPE -> "MODULE"
    // FFmpeg demuxer formats first: "wavpack" would otherwise match "wav" below.
    mimeType.contains("wavpack") -> "WAVPACK"
    mimeType.contains("musepack") -> "MPC"
    mimeType.contains("x-tta") -> "TTA"
    mimeType.contains("x-tak") -> "TAK"
    mimeType.contains("x-dff") -> "DSD"
    mimeType.contains("true-hd") || mimeType.contains("truehd") -> "TrueHD"
    mimeType.contains("eac3") || mimeType.contains("e-ac-3") -> "E-AC-3"
    mimeType.contains("ac3") || mimeType.contains("ac-3") -> "AC-3"
    mimeType.contains("dts") -> "DTS"
    mimeType.contains("matroska") -> "MKA"
    mimeType.contains("flac", ignoreCase = true) -> "FLAC"
    mimeType.contains("mp4a") || mimeType.contains("aac") -> "AAC"
    mimeType.contains("mpeg") || mimeType.contains("mp3") -> "MP3"
    mimeType.contains("vorbis") -> "OGG"
    mimeType.contains("opus") -> "OPUS"
    mimeType.contains("wav") || mimeType.contains("wave") -> "WAV"
    mimeType.contains("alac") -> "ALAC"
    mimeType.contains("aiff") -> "AIFF"
    mimeType.contains("aifc") -> "AIFC"
    mimeType.contains("wma") -> "WMA"
    mimeType.contains("raw") -> "PCM"
    mimeType.contains("dsd") || mimeType.contains("dsf") -> "DSD"
    mimeType.contains("ape") -> "APE"
    else -> mimeType.substringAfterLast('/', mimeType).uppercase()
}

/**
 * Maps a Media3 [C.ENCODING_PCM_*] constant to a bit-depth integer.
 *
 * @param encoding A PCM encoding constant from [C].
 * @return The bit depth (8, 16, 24, or 32), defaulting to 16 for unknown encodings.
 */
internal fun pcmEncodingToBitDepth(encoding: Int): Int = when (encoding) {
    C.ENCODING_PCM_8BIT -> 8
    C.ENCODING_PCM_16BIT -> 16
    C.ENCODING_PCM_24BIT -> 24
    C.ENCODING_PCM_32BIT -> 32
    C.ENCODING_PCM_FLOAT -> 32
    else -> 16
}

/**
 * Maps a Media3 [C.ENCODING_PCM_*] constant to a human-readable DSP format string.
 *
 * @param encoding A PCM encoding constant from [C].
 * @return A display string such as `"PCM 16-bit"` or `"Float32"`.
 */
internal fun pcmEncodingToFormatString(encoding: Int): String = when (encoding) {
    C.ENCODING_PCM_8BIT -> "PCM 8-bit"
    C.ENCODING_PCM_16BIT -> "PCM 16-bit"
    C.ENCODING_PCM_24BIT -> "PCM 24-bit"
    C.ENCODING_PCM_32BIT -> "PCM 32-bit"
    C.ENCODING_PCM_FLOAT -> "Float32"
    else -> "Unknown"
}

/**
 * Estimates the AudioTrack double-buffer size and total audio chain latency for the
 * given [dspInputFormat].
 *
 * Uses [AudioTrack.getMinBufferSize] to derive the minimum frame count at the
 * DSP sample rate, then estimates end-to-end latency as twice the buffer duration
 * plus a fixed 15 ms hardware/driver overhead.
 *
 * @param dspInputFormat The [AudioProcessor.AudioFormat] currently active in [NativeDspAudioProcessor].
 * @return A pair of (human-readable buffer string, estimated latency in ms).
 */
internal fun computeBufferInfo(dspInputFormat: AudioProcessor.AudioFormat): Pair<String, Int> {
    val sr = dspInputFormat.sampleRate.takeIf { it > 0 } ?: 44100
    val ch = dspInputFormat.channelCount.takeIf { it > 0 } ?: 2

    val channelConfig = if (ch == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
    val afEncoding = when (dspInputFormat.encoding) {
        C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> AudioFormat.ENCODING_PCM_FLOAT
        else -> AudioFormat.ENCODING_PCM_16BIT
    }

    val minBufBytes = AudioTrack.getMinBufferSize(sr, channelConfig, afEncoding).coerceAtLeast(1)
    val bytesPerFrame = when (dspInputFormat.encoding) {
        C.ENCODING_PCM_FLOAT, C.ENCODING_PCM_32BIT -> 4 * ch
        C.ENCODING_PCM_24BIT -> 3 * ch
        else -> 2 * ch
    }

    val framesInBuffer = minBufBytes / bytesPerFrame.coerceAtLeast(1)
    val bufferMs = framesInBuffer * 1000 / sr
    // Double-buffer (2×) is ExoPlayer's DefaultAudioSink default; add 15 ms for hardware latency.
    val latencyEstimate = bufferMs * 2 + 15

    return Pair("2x (${bufferMs}ms, $framesInBuffer frames)", latencyEstimate)
}

/**
 * Human-readable output transport for the pipeline dialog. For Bluetooth it tries to read
 * the active codec; when that is blocked it falls back to "Bluetooth" plus the rate we
 * hand to the audio stack.
 */
internal fun Context.describeOutputConnection(device: AudioDeviceInfo?, outputSampleRate: Int): String {
    return when (OutputProfileManager.categoryOf(device)) {
        OutputProfilePreferences.CATEGORY_BLUETOOTH -> {
            val codec = BluetoothCodecReader.readCodec(this)
            if (codec != null) {
                buildList {
                    add("Bluetooth")
                    add(codec.codec)
                    if (codec.sampleRateHz > 0) add("${codec.sampleRateHz} Hz")
                    if (codec.bitsPerSample > 0) add("${codec.bitsPerSample}-bit")
                }.joinToString(" · ")
            } else if (outputSampleRate > 0) {
                // The codec (and so the link's own rate) is hidden on this phone: this is the
                // rate MadMax sends, not necessarily the rate the earbuds receive.
                "Bluetooth · sent at $outputSampleRate Hz (codec not readable)"
            } else {
                "Bluetooth"
            }
        }
        OutputProfilePreferences.CATEGORY_USB_DAC -> "USB DAC"
        OutputProfilePreferences.CATEGORY_WIRED -> "Wired"
        else -> "Speaker"
    }
}

/**
 * The output device media plays on: Android's media route on Android 13+, otherwise the
 * highest-priority connected device (USB → Bluetooth → wired → speaker), which is a guess.
 *
 * @return The device, or `null` if no output devices are found.
 */
internal fun Context.detectActiveOutputDevice(): AudioDeviceInfo? = routedOutputDevice(0, false).first

/** Media audio attributes, for asking Android where media is routed. */
private val MEDIA_ATTRIBUTES: android.media.AudioAttributes = android.media.AudioAttributes.Builder()
        .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
        .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

/** What Android routes media to (Android 13+), or an empty list when it can't say. */
private fun AudioManager.mediaRoute(): List<AudioDeviceInfo> {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return emptyList()
    return try {
        getAudioDevicesForAttributes(MEDIA_ATTRIBUTES)
    } catch (e: RuntimeException) {
        emptyList()
    }
}

private fun AudioDeviceInfo.asRouted() = RoutedDevice.Device(id, type, productName?.toString().orEmpty())

/**
 * The device the audio really goes to and how that is known ([RoutedDevice]):
 * [usbDirect] when MadMax's USB driver plays (the DAC's Android entry is used, any USB
 * type), [streamDeviceId] from the open AAudio/Oboe stream (0 when none), then Android's media
 * route, then the priority guess.
 */
internal fun Context.routedOutputDevice(streamDeviceId: Int, usbDirect: Boolean): Pair<AudioDeviceInfo?, RoutedDevice.Source> {
    val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val usb = if (usbDirect) devices.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_USB_DEVICE || it.type == AudioDeviceInfo.TYPE_USB_HEADSET
                || it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    } else null
    // The USB driver plays even when Android lists no USB output: no Android device to name.
    if (usbDirect && usb == null) return null to RoutedDevice.Source.USB_DRIVER
    val choice = RoutedDevice.choose(
            usbDirect = usb?.asRouted(),
            streamDeviceId = streamDeviceId,
            mediaRoute = audioManager.mediaRoute().map { it.asRouted() },
            connected = devices.map { it.asRouted() },
            priority = ::outputDevicePriority)
    val device = choice.device?.let { d -> devices.firstOrNull { it.id == d.id } }
    return device to choice.source
}

/**
 * Returns a numeric priority for the given [AudioDeviceInfo] type so the most
 * desirable (highest fidelity) output device wins in [detectActiveOutputDevice].
 *
 * @param type An [AudioDeviceInfo.TYPE_*] constant.
 * @return Priority integer; higher means more preferred.
 */
internal fun outputDevicePriority(type: Int): Int = when (type) {
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_USB_HEADSET -> 100
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_BLE_HEADSET,
    AudioDeviceInfo.TYPE_BLE_SPEAKER -> 80
    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> 75
    AudioDeviceInfo.TYPE_WIRED_HEADSET -> 60
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> 55
    AudioDeviceInfo.TYPE_HDMI,
    AudioDeviceInfo.TYPE_HDMI_ARC -> 50
    AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> 20
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 10
    else -> 0
}

/**
 * Returns the maximum PCM bit depth supported by [device] by inspecting
 * [AudioDeviceInfo.getEncodings]. Falls back to [fallback] when the device
 * reports no encodings or when [device] is `null`.
 *
 * @param device   The output device to inspect, or `null`.
 * @param fallback Bit depth to return when no encoding info is available.
 * @return Maximum supported bit depth: 8, 16, 24, or 32.
 */
internal fun getDeviceBitDepth(device: AudioDeviceInfo?, fallback: Int): Int {
    device ?: return fallback
    val encodings = device.encodings
    if (encodings.isEmpty()) return fallback
    return when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && encodings.contains(AudioFormat.ENCODING_PCM_32BIT) -> 32
        encodings.contains(AudioFormat.ENCODING_PCM_FLOAT) -> 32
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                && encodings.contains(AudioFormat.ENCODING_PCM_24BIT_PACKED) -> 24
        encodings.contains(AudioFormat.ENCODING_PCM_16BIT) -> 16
        else -> fallback
    }
}

/**
 * The rate [device] runs at for a stream of [sourceSampleRate], chosen by the same
 * [SampleRatePolicy] and settings the mixer uses, so Audio Info matches what is opened.
 * Returns [sourceSampleRate] when [device] is `null`.
 */
internal fun getDeviceSampleRate(device: AudioDeviceInfo?, sourceSampleRate: Int): Int {
    device ?: return sourceSampleRate
    return SampleRatePolicy.choose(
            trackRate = sourceSampleRate,
            deviceRates = device.sampleRates,
            fixedRate = AudioPreferences.getOutputSampleRate(),
            allowedMask = AudioPreferences.getAllowedSampleRates(),
            preferBaseRate = AudioPreferences.isPreferBaseRateEnabled())
}
