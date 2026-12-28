package com.madmax.player.engine.output

import android.content.Context
import android.media.AudioFormat
import android.util.Log
import com.madmax.player.core.output.UsbQuirks
import com.madmax.player.engine.dsd.DopRoute
import com.madmax.player.engine.usb.UsbDacDriver
import com.madmax.player.engine.usb.UsbDacManager
import com.madmax.player.preferences.AudioPreferences

/**
 * Decides how the hardware output is opened: the sample rate (via [SampleRatePolicy]) and whether
 * Android's bit-perfect mixer is used (via [BitPerfectController]).
 *
 * Called by [com.madmax.player.engine.audio.SharedAudioMixer] on its own thread, only when the
 * hardware is (re)configured, so the [AudioCapabilityProbe] lookups are not on the per-buffer path.
 *
 * @param onBitPerfectChanged Invoked when bit-perfect mode turns on or off, so the caller can
 *                            bypass the DSP chain and software volume.
 * @param isDvcActive         Whether DVC is on for the current output (see [BitPerfectRules]).
 */
class OutputPolicy(
        context: Context,
        private val isDvcActive: () -> Boolean = { false },
        private val onBitPerfectChanged: (Boolean) -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val bitPerfect = BitPerfectController(appContext)

    /** Human-readable summary of the last decision, for Audio Info. */
    @Volatile
    var lastDecision: String = ""
        private set

    /** Result of the last bit-perfect attempt, for Audio Info. Empty when the option is off. */
    @Volatile
    var bitPerfectStatus: String = ""
        private set

    @Volatile
    var isBitPerfect: Boolean = false
        private set

    /**
     * The rate the hardware should be opened at for a track decoded at [trackRate].
     *
     * The USB exclusive driver negotiates its own rate with the DAC from the track rate, so
     * the track rate is passed through unchanged while it is active. Bit-perfect mode always
     * asks for the track rate, because any resampling would defeat it.
     */
    fun resolveRate(trackRate: Int): Int {
        if (trackRate <= 0) return trackRate
        if (UsbDacManager.isActive) {
            // DSD remastering needs the DAC at a DoP rate; the mixer resamples every track to it.
            // USB 1.1 compatibility: the link carries at most 96 kHz, so PCM is resampled down
            // (within its rate family) and DSD remastering, which needs higher DoP rates, is skipped.
            val fullSpeed = AudioPreferences.isUsbFullSpeedCompat()
            val remasterRate = DopRoute.remasterOutputRate(trackRate)
            if (remasterRate > 0 && (!fullSpeed || remasterRate <= UsbQuirks.FULL_SPEED_MAX_RATE)) {
                lastDecision = "USB exclusive, DSD remastering: ${AudioCapabilityProbe.formatRate(trackRate)} → " +
                        AudioCapabilityProbe.formatRate(remasterRate)
                return remasterRate
            }
            // The rates the DAC accepts: from its descriptors or its clock's RANGE answer, minus
            // any rate it was asked for and didn't really switch to.
            val accepted = try {
                UsbDacDriver.getInstance(appContext).acceptedRates()
            } catch (e: Exception) {
                Log.e(TAG, "Reading the DAC's rates failed", e)
                IntArray(0)
            }
            val usbRate = UsbQuirks.pickRate(trackRate, accepted, fullSpeed)
            val capped = UsbQuirks.capFormat(trackRate, UsbQuirks.FULL_SPEED_MAX_BITS, fullSpeed).first
            lastDecision = when {
                usbRate == trackRate -> "USB exclusive: ${AudioCapabilityProbe.formatRate(trackRate)} (DAC confirms the rate)"
                usbRate == capped -> "USB exclusive, USB 1.1 cap: ${AudioCapabilityProbe.formatRate(trackRate)} → " +
                        AudioCapabilityProbe.formatRate(usbRate)
                else -> "USB exclusive: ${AudioCapabilityProbe.formatRate(trackRate)} → " +
                        "${AudioCapabilityProbe.formatRate(usbRate)} (the DAC doesn't take ${AudioCapabilityProbe.formatRate(trackRate)})"
            }
            return usbRate
        }

        val output = try {
            AudioCapabilityProbe.currentOutput(appContext)
        } catch (e: Exception) {
            Log.e(TAG, "Capability probe failed", e)
            null
        }

        // Only skip the policy when bit-perfect can actually apply to this output; otherwise the
        // option would silently disable rate matching on speakers and Bluetooth.
        if (AudioPreferences.isBitPerfectEnabled() && output?.supportsBitPerfect == true) {
            lastDecision = "Bit-perfect: track rate ${AudioCapabilityProbe.formatRate(trackRate)}"
            return trackRate
        }

        val deviceRates = output?.sampleRates ?: IntArray(0)
        val fixed = AudioPreferences.getOutputSampleRate()
        val rate = SampleRatePolicy.choose(
                trackRate = trackRate,
                deviceRates = deviceRates,
                fixedRate = fixed,
                allowedMask = AudioPreferences.getAllowedSampleRates(),
                preferBaseRate = AudioPreferences.isPreferBaseRateEnabled()
        )

        val mode = if (fixed == SampleRatePolicy.FOLLOW_TRACK) "Follow track" else "Fixed ${AudioCapabilityProbe.formatRate(fixed)}"
        val device = output?.let { "${it.typeName}${if (it.productName.isNotBlank()) " (${it.productName})" else ""}" } ?: "unknown output"
        lastDecision = if (rate == trackRate) {
            "$mode: ${AudioCapabilityProbe.formatRate(rate)} on $device"
        } else {
            "$mode: ${AudioCapabilityProbe.formatRate(trackRate)} → ${AudioCapabilityProbe.formatRate(rate)} on $device"
        }
        Log.i(TAG, lastDecision)
        return rate
    }

    @Volatile
    private var lastWanted: Boolean = false

    @Volatile
    private var lastOutputSampleRate: Int = -1

    @Volatile
    private var lastAllowedSampleRates: Int = -1

    @Volatile
    private var lastPreferBaseRate: Boolean = false

    @Volatile
    private var lastForceStereoDownmix: Boolean = false

    /**
     * True when the bit-perfect preference, output sample-rate policy, or USB DAC state changed
     * since the last [onHardwareConfigure], so the mixer reconfigures the hardware even if the
     * previous open rate and channel count stay the same.
     */
    fun needsReconfigure(): Boolean =
        AudioPreferences.isBitPerfectEnabled() != lastWanted ||
                AudioPreferences.isStereoDownmixForced() != lastForceStereoDownmix ||
                ratePolicyChanged() ||
                UsbDacManager.isActive != lastUsb ||
                UsbDacDriver.rejectionCount != lastRejections ||
                (lastWanted && volumeRefusal() != lastVolumeRefusal)

    private fun ratePolicyChanged(): Boolean =
        lastOutputSampleRate >= 0 && (
                AudioPreferences.getOutputSampleRate() != lastOutputSampleRate ||
                        AudioPreferences.getAllowedSampleRates() != lastAllowedSampleRates ||
                        AudioPreferences.isPreferBaseRateEnabled() != lastPreferBaseRate
                )

    @Volatile
    private var lastUsb: Boolean = false

    @Volatile
    private var lastRejections: Int = 0

    /** [BitPerfectRules.volumeRefusal] at the last configure. */
    @Volatile
    private var lastVolumeRefusal: String? = null

    /**
     * True when the open output no longer matches the bit-perfect preference or the volume setup
     * (DVC turned on, USB volume mode changed), so the mixer reopens it now rather than at the
     * next track. Also true when the USB DAC refused the rate it was opened at, so the output
     * reopens at a rate it takes. Reads preferences: the mixer asks a few times a second.
     */
    fun bitPerfectStale(): Boolean {
        if (UsbDacDriver.rejectionCount != lastRejections) return true
        if (ratePolicyChanged()) return true
        val wanted = AudioPreferences.isBitPerfectEnabled()
        if (wanted != lastWanted) return true
        if (!wanted) return false
        if (AudioPreferences.isStereoDownmixForced() != lastForceStereoDownmix) return true
        return volumeRefusal() != lastVolumeRefusal
    }

    /** True when the user asked for bit-perfect output. */
    fun wantsBitPerfect(): Boolean = AudioPreferences.isBitPerfectEnabled()

    private fun volumeRefusal(): String? = BitPerfectRules.volumeRefusal(
            dvcActive = try { isDvcActive() } catch (e: Exception) { false },
            usb = UsbDacManager.isActive,
            usbVolumeMode = AudioPreferences.getUsbVolumeMode())

    /**
     * Called right before the hardware sink is configured. Engages or releases the bit-perfect
     * mixer to match the preference and the stream about to be opened.
     *
     * @param sourceBits Bits per sample of the track about to play (16, 24, 32; 0 = unknown).
     * @return true when bit-perfect playback is active for this stream.
     */
    fun onHardwareConfigure(rate: Int, channels: Int, floatOutput: Boolean, sourceBits: Int = 0, sourceChannels: Int = channels): Boolean {
        lastWanted = AudioPreferences.isBitPerfectEnabled()
        lastForceStereoDownmix = AudioPreferences.isStereoDownmixForced()
        lastOutputSampleRate = AudioPreferences.getOutputSampleRate()
        lastAllowedSampleRates = AudioPreferences.getAllowedSampleRates()
        lastPreferBaseRate = AudioPreferences.isPreferBaseRateEnabled()
        lastUsb = UsbDacManager.isActive
        lastRejections = UsbDacDriver.rejectionCount
        val volumeRefusal = if (lastWanted) volumeRefusal() else null
        lastVolumeRefusal = volumeRefusal
        val channelRefusal = if (lastWanted) {
            BitPerfectRules.channelRefusal(lastForceStereoDownmix, sourceChannels)
        } else {
            null
        }
        val trackRefusal = if (lastWanted && !UsbDacManager.isActive) {
            BitPerfectRules.trackRefusal(floatOutput, sourceBits)
        } else {
            null
        }
        val engaged = when {
            !lastWanted -> {
                bitPerfect.release()
                bitPerfectStatus = ""
                false
            }
            volumeRefusal != null || channelRefusal != null || trackRefusal != null -> {
                bitPerfect.release()
                bitPerfectStatus = "Not active — ${volumeRefusal ?: channelRefusal ?: trackRefusal}"
                Log.i(TAG, bitPerfectStatus)
                false
            }
            UsbDacManager.isActive -> {
                // The exclusive driver already bypasses Android's mixer and follows the track
                // rate. Bit-perfect here means nothing changes the samples (see MadMaxAudioSink's
                // runChain): the float samples reach the driver's exact integer conversion.
                // Volume stays on the DAC.
                bitPerfect.release()
                bitPerfectStatus = BitPerfectRules.usbActiveStatus(AudioPreferences.getUsbVolumeMode())
                true
            }
            else -> {
                val encoding = if (floatOutput) AudioFormat.ENCODING_PCM_FLOAT else AudioFormat.ENCODING_PCM_16BIT
                val result = bitPerfect.engage(AudioCapabilityProbe.currentOutput(appContext), rate, channels, encoding)
                bitPerfectStatus = if (result.engaged) "Active — ${result.reason}" else "Not active — ${result.reason}"
                result.engaged
            }
        }
        setBitPerfect(engaged)
        return engaged
    }

    /**
     * True when a DoP stream at [rate] with [channels] may be heard right now: see
     * [DopRoute.isSafeToPlay]. Asked by the mixer for every DoP block.
     */
    fun isDopSafe(rate: Int, channels: Int): Boolean = try {
        DopRoute.isSafeToPlay(appContext, rate, channels)
    } catch (e: Exception) {
        Log.e(TAG, "DoP check failed", e)
        false
    }

    /** Clears any platform mixer preference. Call when playback stops for good. */
    fun release() {
        bitPerfect.release()
        lastWanted = false
        setBitPerfect(false)
    }

    private fun setBitPerfect(value: Boolean) {
        if (isBitPerfect == value) return
        isBitPerfect = value
        try {
            onBitPerfectChanged(value)
        } catch (e: Exception) {
            Log.e(TAG, "onBitPerfectChanged failed", e)
        }
    }

    private companion object {
        const val TAG = "OutputPolicy"
    }
}
