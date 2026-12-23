package com.madmax.player.engine.output

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.util.Log
import com.madmax.player.engine.usb.UsbDacManager

/**
 * What an output device says it can play, read from public [AudioManager] / [AudioDeviceInfo]
 * APIs only. No vendor properties or hidden APIs are used.
 */
data class OutputCapabilities(
        val deviceId: Int,
        val type: Int,
        val typeName: String,
        val productName: String,
        /** Empty means the device accepts any rate (Android resamples as needed). */
        val sampleRates: IntArray,
        /** [AudioFormat] encoding constants. Empty means "not reported". */
        val encodings: IntArray,
        val channelCounts: IntArray,
        /** API 34+: the device offers a bit-perfect mixer (USB devices only, per the platform). */
        val supportsBitPerfect: Boolean,
        /** API 33+: at least one direct (non-mixed) PCM profile is offered for media playback. */
        val supportsDirectPcm: Boolean
) {
    val isUsb: Boolean
        get() = type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET

    val isBluetooth: Boolean
        get() = type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER))

    val maxSampleRate: Int
        get() = sampleRates.maxOrNull() ?: 0

    override fun equals(other: Any?): Boolean = other is OutputCapabilities && other.deviceId == deviceId
    override fun hashCode(): Int = deviceId
}

/**
 * Reads output capabilities and produces the "Output Detection Log" shown in Audio Info.
 */
object AudioCapabilityProbe {

    private const val TAG = "AudioCapabilityProbe"

    /**
     * Output types listed from most to least likely to be the one media is routed to when
     * several are connected. The platform does not expose the media route of a track that is
     * not playing yet, so this mirrors the usual Android routing priority.
     */
    private val ROUTE_PRIORITY = intArrayOf(
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            26, // TYPE_BLE_HEADSET (API 31)
            27, // TYPE_BLE_SPEAKER (API 31)
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
    )

    /** All media-capable output devices. Never throws. */
    fun outputs(context: Context): List<OutputCapabilities> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
        return try {
            am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                .filter { it.isSink && it.type != AudioDeviceInfo.TYPE_TELEPHONY && it.type != AudioDeviceInfo.TYPE_BUILTIN_EARPIECE }
                .map { read(am, it) }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to read output devices", e)
            emptyList()
        }
    }

    /** The output media is most likely routed to right now, or null when nothing is reported. */
    fun currentOutput(context: Context): OutputCapabilities? {
        val all = outputs(context)
        for (type in ROUTE_PRIORITY) {
            all.firstOrNull { it.type == type }?.let { return it }
        }
        return all.firstOrNull()
    }

    /** The [AudioDeviceInfo] matching [capabilities], for APIs that need the device object. */
    fun deviceInfo(context: Context, capabilities: OutputCapabilities): AudioDeviceInfo? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == capabilities.deviceId }
    }

    private fun read(am: AudioManager, device: AudioDeviceInfo): OutputCapabilities {
        return OutputCapabilities(
                deviceId = device.id,
                type = device.type,
                typeName = typeName(device.type),
                productName = device.productName?.toString().orEmpty(),
                sampleRates = device.sampleRates.distinct().sorted().toIntArray(),
                encodings = device.encodings.distinct().toIntArray(),
                channelCounts = device.channelCounts.distinct().sorted().toIntArray(),
                supportsBitPerfect = supportsBitPerfect(am, device),
                supportsDirectPcm = supportsDirectPcm(am, device)
        )
    }

    private fun supportsBitPerfect(am: AudioManager, device: AudioDeviceInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return try {
            am.getSupportedMixerAttributes(device).any {
                it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
            }
        } catch (e: Exception) {
            false
        }
    }

    @SuppressLint("WrongConstant")
    private fun supportsDirectPcm(am: AudioManager, device: AudioDeviceInfo): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return try {
            val attrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            am.getDirectProfilesForAttributes(attrs).any { profile ->
                isPcm(profile.format) && device.audioProfiles.any { it.format == profile.format }
            }
        } catch (e: Exception) {
            false
        }
    }

    /** Multi-line, human-readable report of every output and what this app will do with it. */
    fun detectionLog(context: Context): String {
        val sb = StringBuilder()
        sb.append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        am?.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.let { sb.append("Mixer sample rate: ").append(it).append(" Hz\n") }
        am?.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.let { sb.append("Mixer frames per buffer: ").append(it).append('\n') }
        sb.append("USB exclusive driver active: ").append(UsbDacManager.isActive).append('\n')

        val current = currentOutput(context)
        val all = outputs(context)
        if (all.isEmpty()) sb.append("\nNo output devices reported.\n")
        for (out in all) {
            sb.append('\n')
            if (out == current) sb.append("▶ ")
            sb.append(out.typeName)
            if (out.productName.isNotBlank()) sb.append(" — ").append(out.productName)
            sb.append('\n')
            sb.append("  Sample rates: ")
                .append(if (out.sampleRates.isEmpty()) "any" else out.sampleRates.joinToString { formatRate(it) })
                .append('\n')
            sb.append("  Encodings: ")
                .append(if (out.encodings.isEmpty()) "not reported" else out.encodings.joinToString { encodingName(it) })
                .append('\n')
            sb.append("  Channels: ")
                .append(if (out.channelCounts.isEmpty()) "not reported" else out.channelCounts.joinToString())
                .append('\n')
            sb.append("  Direct PCM: ").append(yesNo(out.supportsDirectPcm, Build.VERSION_CODES.TIRAMISU)).append('\n')
            sb.append("  Bit-perfect mixer: ").append(yesNo(out.supportsBitPerfect, Build.VERSION_CODES.UPSIDE_DOWN_CAKE)).append('\n')
        }
        return sb.toString()
    }

    private fun yesNo(value: Boolean, minApi: Int): String = when {
        Build.VERSION.SDK_INT < minApi -> "needs Android API $minApi"
        value -> "yes"
        else -> "no"
    }

    fun formatRate(rate: Int): String {
        return if (rate % 1000 == 0) "${rate / 1000} kHz" else String.format(java.util.Locale.US, "%.1f kHz", rate / 1000f)
    }

    private fun isPcm(encoding: Int): Boolean = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT,
        AudioFormat.ENCODING_PCM_16BIT,
        AudioFormat.ENCODING_PCM_FLOAT,
        AudioFormat.ENCODING_PCM_24BIT_PACKED,
        AudioFormat.ENCODING_PCM_32BIT -> true
        else -> false
    }

    fun encodingName(encoding: Int): String = when (encoding) {
        AudioFormat.ENCODING_PCM_8BIT -> "PCM 8-bit"
        AudioFormat.ENCODING_PCM_16BIT -> "PCM 16-bit"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "PCM 24-bit"
        AudioFormat.ENCODING_PCM_32BIT -> "PCM 32-bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "PCM Float"
        AudioFormat.ENCODING_AC3 -> "AC3"
        AudioFormat.ENCODING_E_AC3 -> "E-AC3"
        AudioFormat.ENCODING_DTS -> "DTS"
        AudioFormat.ENCODING_DTS_HD -> "DTS-HD"
        AudioFormat.ENCODING_IEC61937 -> "IEC61937"
        else -> "0x" + Integer.toHexString(encoding)
    }

    fun typeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB device"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB accessory"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "Line out (analog)"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "Line out (digital)"
        AudioDeviceInfo.TYPE_DOCK -> "Dock"
        26 -> "Bluetooth LE headset"
        27 -> "Bluetooth LE speaker"
        AudioDeviceInfo.TYPE_REMOTE_SUBMIX -> "Remote submix"
        else -> "Type $type"
    }
}
