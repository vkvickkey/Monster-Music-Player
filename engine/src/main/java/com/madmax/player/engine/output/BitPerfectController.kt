package com.madmax.player.engine.output

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi

/**
 * Requests Android's bit-perfect mixer (API 34+, USB outputs only) for media playback.
 *
 * With a bit-perfect mixer the platform sends the app's PCM to the USB device without mixing,
 * resampling, volume or effects. It only works when the app plays exactly the format of the
 * mixer attributes, so [engage] picks the attributes matching the format the app will write,
 * and the caller must make sure its own chain (DSP, software volume, resampling) is bypassed.
 *
 * All methods are safe to call on any API level; below API 34 they do nothing.
 */
class BitPerfectController(private val context: Context) {

    /** Result of an [engage] attempt, also shown in Audio Info. */
    data class Result(val engaged: Boolean, val reason: String)

    private var engagedDeviceId: Int = NO_DEVICE

    val isEngaged: Boolean
        get() = engagedDeviceId != NO_DEVICE

    /**
     * Tries to set a bit-perfect mixer on [output] for the given stream format.
     *
     * @param pcmEncoding An [AudioFormat] PCM encoding the app will write (e.g. ENCODING_PCM_FLOAT).
     */
    fun engage(output: OutputCapabilities?, sampleRate: Int, channelCount: Int, pcmEncoding: Int): Result {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            release()
            return Result(false, "Needs Android 14 or newer")
        }
        if (output == null) {
            release()
            return Result(false, "No output device")
        }
        if (!output.isUsb) {
            release()
            return Result(false, "Only available for USB outputs")
        }
        return engageApi34(output, sampleRate, channelCount, pcmEncoding)
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun engageApi34(output: OutputCapabilities, sampleRate: Int, channelCount: Int, pcmEncoding: Int): Result {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return Result(false, "AudioManager unavailable")
        val device = AudioCapabilityProbe.deviceInfo(context, output)
            ?: return Result(false, "Device disconnected")

        return try {
            val candidates = am.getSupportedMixerAttributes(device)
                .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            if (candidates.isEmpty()) {
                release()
                return Result(false, "Device offers no bit-perfect mixer")
            }

            val match = candidates.firstOrNull { matches(it.format, sampleRate, channelCount, pcmEncoding) }
            if (match == null) {
                release()
                val offered = candidates.joinToString { describe(it.format) }
                return Result(false, "No bit-perfect mixer for ${describeRequest(sampleRate, channelCount, pcmEncoding)} (offered: $offered)")
            }

            if (engagedDeviceId != NO_DEVICE && engagedDeviceId != device.id) release()

            val ok = am.setPreferredMixerAttributes(MEDIA_ATTRIBUTES, device, match)
            if (ok) {
                engagedDeviceId = device.id
                Log.i(TAG, "Bit-perfect mixer set on ${output.typeName} ${output.productName}: ${describe(match.format)}")
                Result(true, describe(match.format))
            } else {
                engagedDeviceId = NO_DEVICE
                Result(false, "Platform refused the bit-perfect mixer")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to set bit-perfect mixer", e)
            engagedDeviceId = NO_DEVICE
            Result(false, "Error: ${e.message}")
        }
    }

    /** Clears the preferred mixer so other apps and normal playback get the default mixer back. */
    fun release() {
        if (engagedDeviceId == NO_DEVICE) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val device = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.firstOrNull { it.id == engagedDeviceId }
                if (am != null && device != null) am.clearPreferredMixerAttributes(MEDIA_ATTRIBUTES, device)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to clear bit-perfect mixer", e)
            }
        }
        engagedDeviceId = NO_DEVICE
    }

    private fun matches(format: AudioFormat, sampleRate: Int, channelCount: Int, pcmEncoding: Int): Boolean {
        return format.encoding == pcmEncoding &&
                format.sampleRate == sampleRate &&
                format.channelCount == channelCount
    }

    private fun describeRequest(sampleRate: Int, channelCount: Int, encoding: Int): String =
        "${AudioCapabilityProbe.encodingName(encoding)} ${AudioCapabilityProbe.formatRate(sampleRate)} ${channelCount}ch"

    private fun describe(format: AudioFormat): String =
        describeRequest(format.sampleRate, format.channelCount, format.encoding)

    companion object {
        private const val TAG = "BitPerfectController"
        private const val NO_DEVICE = -1

        /** Must match the usage of the player's audio attributes (Media3 uses USAGE_MEDIA). */
        private val MEDIA_ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }
}
