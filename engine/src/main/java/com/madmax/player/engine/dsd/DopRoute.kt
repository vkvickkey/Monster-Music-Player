package com.madmax.player.engine.dsd

import android.content.Context
import android.util.Log
import com.madmax.player.engine.usb.UsbDacDriver
import com.madmax.player.engine.usb.UsbDacManager
import com.madmax.player.preferences.AudioPreferences
import com.madmax.player.preferences.EqualizerPreferences

/**
 * Feeds [DopRoutePolicy] from the app's live state. The extractor asks [whyNotDop] when a DSD
 * file is opened; the mixer asks [isSafeToPlay] for every DoP block and silences it when the
 * answer is no, so a setting changed mid-track can never turn DoP into noise.
 */
object DopRoute {

    private const val TAG = "DopRoute"

    /** Last decision, for Audio Info. */
    @Volatile
    var status: String = ""
        private set

    fun conditions(): DopRoutePolicy.Conditions = DopRoutePolicy.Conditions(
            mode = when (AudioPreferences.getDsdOutputMode()) {
                AudioPreferences.DSD_OUTPUT_NATIVE -> DopRoutePolicy.MODE_NATIVE
                AudioPreferences.DSD_OUTPUT_DOP -> DopRoutePolicy.MODE_DOP
                else -> DopRoutePolicy.MODE_PCM
            },
            usbExclusiveActive = UsbDacManager.isActive,
            bitPerfectEnabled = AudioPreferences.isBitPerfectEnabled(),
            usbBitDepthSetting = AudioPreferences.getUsbBitDepth(),
            karaoke = EqualizerPreferences.isKaraokeModeEnabled(),
            nightMode = EqualizerPreferences.isNightModeEnabled(),
            forcedDownmix = AudioPreferences.isStereoDownmixForced() || AudioPreferences.isMonoOutputEnabled(),
            crossfade = AudioPreferences.isCrossfadeEnabled(),
            skipSilence = AudioPreferences.isSkipSilenceEnabled(),
            speed = EqualizerPreferences.getPlaybackSpeed(),
            pitchSemitones = EqualizerPreferences.getPitch(),
            channelSwap = AudioPreferences.isChannelSwapEnabled()
    )

    /** True when the user asked for DoP (or native DSD, which travels as DoP inside MadMax). */
    fun isWanted(): Boolean = AudioPreferences.getDsdOutputMode() != AudioPreferences.DSD_OUTPUT_PCM

    /** True when the user asked for native DSD where the DAC offers it. */
    fun wantsNative(): Boolean = AudioPreferences.getDsdOutputMode() == AudioPreferences.DSD_OUTPUT_NATIVE

    /** Last native DSD decision, for Audio Info; empty when native DSD isn't asked for. */
    @Volatile
    var nativeStatus: String = ""

    fun recordNative(status: String) {
        if (status != nativeStatus) Log.i(TAG, status)
        nativeStatus = status
    }

    /** Null when [info] may start as DoP, else why it plays as PCM. Records the result in [status]. */
    fun whyNotDop(info: DsdStreamInfo): String? {
        val reason = DopRoutePolicy.whyNotDop(conditions(), info.dsdRate, info.channels)
        status = if (reason == null) {
            "${info.rateName} → DoP ${info.dopPcmRate} Hz over USB"
        } else {
            "${info.rateName} → PCM ($reason)"
        }
        Log.i(TAG, status)
        return reason
    }

    /**
     * Records that [info] plays as PCM through MadMax's own converter at [outputRate], keeping the
     * reason DoP was not used (when DoP was asked for), for Audio Info.
     */
    fun recordPcm(info: DsdStreamInfo, outputRate: Int) {
        val why = if (isWanted()) status.substringAfter("→ PCM (", "").substringBefore(')') else ""
        status = "${info.rateName} → PCM ${outputRate / 1000.0} kHz by MadMax's DSD converter " +
                "(${DsdFilterDesign.STOPBAND_DB.toInt()} dB alias-free filter)" +
                if (why.isNotEmpty()) "; not DoP: $why" else ""
        Log.i(TAG, status)
    }

    /** Last remastering decision, for Audio Info. Empty while remastering is off. */
    @Volatile
    var remasterStatus: String = ""
        private set

    /** Rate the output opens at while DSD remastering applies, or 0. See [DopRoutePolicy.remasterOutputRate]. */
    fun remasterOutputRate(trackRate: Int): Int {
        val setting = AudioPreferences.getDsdRemasterRate()
        val rate = DopRoutePolicy.remasterOutputRate(
                setting, UsbDacManager.isActive, AudioPreferences.getUsbBitDepth(), trackRate)
        remasterStatus = when {
            setting == DopRoutePolicy.REMASTER_OFF -> ""
            rate == 0 && !UsbDacManager.isActive -> "DSD remastering: off (needs MadMax's USB DAC driver)"
            rate == 0 -> "DSD remastering: off (needs 24- or 32-bit USB output)"
            else -> "DSD remastering: ${trackRate} Hz → DSD${rate * 16 / 44_100} (DoP ${rate} Hz)"
        }
        return rate
    }

    /**
     * True when PCM about to go to the DAC at [rate] with [channels] should be remastered: the
     * setting is on and the DAC really runs at a DoP rate with at least 24 bits.
     */
    fun shouldRemaster(context: Context, rate: Int, channels: Int): Boolean {
        val setting = AudioPreferences.getDsdRemasterRate()
        if (setting == DopRoutePolicy.REMASTER_OFF || !UsbDacManager.isActive) return false
        val format = try {
            UsbDacDriver.getInstance(context).activeFormat()
        } catch (e: Throwable) {
            Log.e(TAG, "USB format query failed", e)
            null
        } ?: return false
        if (format.pipelineRate != rate) return false
        return DopRoutePolicy.shouldRemaster(setting, true, format.pipelineRate, format.pipelineBits, channels)
    }

    /**
     * True while a DoP stream at [dopRate] may be heard: the DAC really runs at that rate with
     * at least 24 bits and nothing in the chain changes samples.
     */
    fun isSafeToPlay(context: Context, dopRate: Int, channels: Int): Boolean {
        val c = conditions()
        if (!c.usbExclusiveActive) return false
        val format = try {
            UsbDacDriver.getInstance(context).activeFormat()
        } catch (e: Throwable) {
            Log.e(TAG, "USB format query failed", e)
            null
        } ?: return false
        if (format.channels != channels) return false
        return DopRoutePolicy.isSafeToPlay(c, dopRate, format.pipelineRate, format.pipelineBits)
    }
}
