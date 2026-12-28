package com.madmax.player.core.dsp

import kotlin.math.log10
import kotlin.math.pow

/**
 * Pure policy and gain math for Direct Volume Control (DVC) and automatic volume-mode
 * selection. Android-compatible only (no Shizuku / hidden-API dependencies).
 * Shared by `PlaybackVolumeManager` so every rule is unit-tested on the JVM.
 */
object DvcPolicy {

    const val MIN_DB = -60.0
    const val ANDROID15_SDK = 35
    const val ANDROID15_COMPENSATE_DB = 6.0

    const val USB_VOLUME_AUTO = 0
    const val USB_VOLUME_HARDWARE = 1
    const val USB_VOLUME_SOFTWARE = 2
    const val USB_VOLUME_FIXED = 3

    /** Whether DVC may engage for the current output and route state. */
    fun shouldBeActive(
            dvcEnabled: Boolean,
            dvcBluetoothEnabled: Boolean,
            isBluetooth: Boolean,
            untouchedOutput: Boolean = false
    ): Boolean {
        if (!dvcEnabled || untouchedOutput) return false
        if (isBluetooth && !dvcBluetoothEnabled) return false
        return true
    }

    /** Maps a 0..100 DVC step to linear gain: 0 = mute, 1..100 = [MIN_DB]..+[boostDb] dB. */
    fun stepToLinear(step: Int, boostDb: Float): Double {
        if (step <= 0) return 0.0
        val db = MIN_DB + (boostDb.toDouble() - MIN_DB) * (step.coerceAtMost(100) / 100.0)
        return 10.0.pow(db / 20.0)
    }

    /** Extra compensation gain (dB) on Android 15+ when enabled. */
    fun compensationDb(compensateEnabled: Boolean, sdkInt: Int): Double =
        if (compensateEnabled && sdkInt >= ANDROID15_SDK) ANDROID15_COMPENSATE_DB else 0.0

    /** Full DVC linear gain including optional Android 15+ compensation and smooth-EQ headroom. */
    fun dvcGainLinear(
            step: Int,
            boostDb: Float,
            compensateEnabled: Boolean,
            sdkInt: Int,
            smoothEq: Boolean,
            eqBoostDb: Double
    ): Double {
        var gain = stepToLinear(step, boostDb)
        if (gain <= 0.0) return 0.0
        val compDb = compensationDb(compensateEnabled, sdkInt)
        if (compDb > 0.0) gain *= 10.0.pow(compDb / 20.0)
        if (smoothEq) {
            val reduction = EqHeadroom.reductionDb(20.0 * log10(gain), eqBoostDb)
            if (reduction > 0.0) gain *= 10.0.pow(-reduction / 20.0)
        }
        return gain
    }

    /**
     * Resolves the effective volume mode for a USB DAC route.
     * In [USB_VOLUME_AUTO], hardware volume is selected when the DAC exposes a hardware
     * Feature Unit volume control; otherwise software volume is used safely.
     */
    fun resolveUsbVolumeMode(requestedMode: Int, dacHasHardwareVolume: Boolean): Int = when (requestedMode) {
        USB_VOLUME_HARDWARE -> if (dacHasHardwareVolume) USB_VOLUME_HARDWARE else USB_VOLUME_SOFTWARE
        USB_VOLUME_SOFTWARE -> USB_VOLUME_SOFTWARE
        USB_VOLUME_FIXED -> USB_VOLUME_FIXED
        else -> if (dacHasHardwareVolume) USB_VOLUME_HARDWARE else USB_VOLUME_SOFTWARE
    }
}
