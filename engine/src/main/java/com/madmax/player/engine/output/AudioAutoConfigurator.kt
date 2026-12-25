package com.madmax.player.engine.output

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.os.Build
import android.util.Log
import com.madmax.player.engine.usb.UsbDacManager
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.EffectsPreferences
import com.madmax.player.preferences.EqualizerPreferences

/**
 * Applies [AudioAutoConfig]'s recommendation for the current output to the audio preferences.
 *
 * Two entry points:
 * - [applyForCurrentOutput]: the "Auto-Configure Audio" button in the Audio Engine settings.
 * - [onOutputChanged]: called by the player service when the output device changes. When
 *   [AudioPreferences.isAutoConfigureOutputsEnabled] is on, an output device seen for the first
 *   time is configured once; anything the user changes afterwards is left alone.
 *
 * Only values that differ are written, because some writes have a cost (switching Hi-Res output
 * rebuilds the player). Rate and bit-perfect changes take effect the next time the output is
 * opened: the next track, a seek, or a skip.
 */
object AudioAutoConfigurator {

    private const val TAG = "AudioAutoConfigurator"

    /** Configures the current output now. Null when no output could be read. */
    fun applyForCurrentOutput(context: Context): AudioAutoConfig.Result? {
        val output = try {
            AudioCapabilityProbe.currentOutput(context.applicationContext)
        } catch (e: Exception) {
            Log.e(TAG, "Capability probe failed", e)
            null
        } ?: return null
        val result = AudioAutoConfig.recommend(inputFor(output, mixerRateOf(context)))
        write(result.settings)
        AudioPreferences.addAutoConfiguredDevice(deviceKey(output))
        Log.i(TAG, "Configured ${deviceKey(output)}: ${result.reasons.joinToString("; ")}")
        return result
    }

    /**
     * Configures a newly seen output device once. The first time this runs at all (right after
     * the update that added it) the current output is only recorded, so existing users' settings
     * are not changed behind their back.
     */
    fun onOutputChanged(context: Context) {
        if (!AudioPreferences.isAutoConfigureOutputsEnabled()) return
        val output = try {
            AudioCapabilityProbe.currentOutput(context.applicationContext)
        } catch (e: Exception) {
            Log.e(TAG, "Capability probe failed", e)
            null
        } ?: return
        val key = deviceKey(output)
        val known = AudioPreferences.getAutoConfiguredDevices()
        when {
            known == null -> AudioPreferences.addAutoConfiguredDevice(key)
            key !in known -> applyForCurrentOutput(context)
        }
    }

    private fun deviceKey(output: OutputCapabilities): String = "${output.type}:${output.productName}"

    /** The rate Android's mixer runs at, from AudioManager; 0 when the phone doesn't say. */
    private fun mixerRateOf(context: Context): Int = try {
        (context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager)
                .getProperty(android.media.AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 0
    } catch (e: Exception) {
        0
    }

    private fun inputFor(output: OutputCapabilities, mixerRate: Int): AudioAutoConfig.Input {
        val kind = when {
            output.isUsb -> AudioAutoConfig.OutputKind.USB
            output.isBluetooth -> AudioAutoConfig.OutputKind.BLUETOOTH
            output.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER ||
                    output.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> AudioAutoConfig.OutputKind.SPEAKER
            output.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                    output.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    output.type == AudioDeviceInfo.TYPE_LINE_ANALOG ||
                    output.type == AudioDeviceInfo.TYPE_AUX_LINE -> AudioAutoConfig.OutputKind.WIRED
            else -> AudioAutoConfig.OutputKind.OTHER
        }
        return AudioAutoConfig.Input(
                kind = kind,
                sampleRates = output.sampleRates,
                supportsHighResEncoding = output.encodings.any { isHighResEncoding(it) },
                supportsBitPerfect = output.supportsBitPerfect,
                usbExclusiveActive = UsbDacManager.isActive,
                dspInUse = isDspInUse(),
                mixerRate = mixerRate
        )
    }

    private fun isHighResEncoding(encoding: Int): Boolean {
        if (encoding == AudioFormat.ENCODING_PCM_FLOAT || encoding == AudioFormat.ENCODING_PCM_32BIT) return true
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                encoding == AudioFormat.ENCODING_PCM_24BIT_PACKED
    }

    /**
     * True when an equalizer setting or an effect would change the sound. A switched-on but flat
     * graphic EQ does not count; a parametric EQ always does. The limiter alone doesn't count
     * (it only acts when something else can raise peaks), and nothing counts while the global
     * DSP bypass is on.
     */
    private fun isDspInUse(): Boolean {
        if (AudioPreferences.isDspBypassed()) return false
        val eqActive = EqualizerPreferences.isEqEnabled() && (
                EqualizerPreferences.getEqMode() == EqualizerPreferences.EQ_MODE_PARAMETRIC ||
                        EqualizerPreferences.getAllBandGains().any { it != 0f } ||
                        EqualizerPreferences.getPreampDb() != 0f ||
                        EqualizerPreferences.getBassDb() != 0f ||
                        EqualizerPreferences.getTrebleDb() != 0f)
        return eqActive ||
                AudioPreferences.isCrossfeedEnabled() ||
                AudioPreferences.isMonoOutputEnabled() ||
                AudioPreferences.isChannelSwapEnabled() ||
                EqualizerPreferences.isKaraokeModeEnabled() ||
                EqualizerPreferences.isNightModeEnabled() ||
                EffectsPreferences.isSpatialEnabled() ||
                EffectsPreferences.isBassEnhanceEnabled() ||
                EffectsPreferences.isClarityEnabled() ||
                EffectsPreferences.isLoudnessEnabled() ||
                EffectsPreferences.isLevelerEnabled()
    }

    private fun write(s: AudioAutoConfig.Settings) {
        if (AudioPreferences.getOutputSampleRate() != s.outputSampleRate) AudioPreferences.setOutputSampleRate(s.outputSampleRate)
        if (AudioPreferences.getAllowedSampleRates() != s.allowedRatesMask) AudioPreferences.setAllowedSampleRates(s.allowedRatesMask)
        if (AudioPreferences.isPreferBaseRateEnabled() != s.preferBaseRate) AudioPreferences.setPreferBaseRate(s.preferBaseRate)
        if (AudioPreferences.isDitherEnabled() != s.dither) AudioPreferences.setDither(s.dither)
        if (AudioPreferences.isBitPerfectEnabled() != s.bitPerfect) AudioPreferences.setBitPerfect(s.bitPerfect)
        if (AudioPreferences.isGaplessRateSwitchEnabled() != s.gaplessRateSwitch) AudioPreferences.setGaplessRateSwitch(s.gaplessRateSwitch)
        if (AudioPreferences.getUsbBitDepth() != s.usbBitDepth) AudioPreferences.setUsbBitDepth(s.usbBitDepth)
        // Last: switching Hi-Res rebuilds the player, which then picks up everything above.
        if (AudioPreferences.isHiresOutputEnabled() != s.hiresOutput) AudioPreferences.setHiresOutput(s.hiresOutput)
    }
}
