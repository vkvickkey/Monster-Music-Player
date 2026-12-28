package com.madmax.player.engine.output

import com.madmax.player.core.output.UsbQuirks

/**
 * When bit-perfect output is refused, and why. Bit-perfect means the samples reach the DAC
 * exactly as decoded: no DSP, ReplayGain, fades, DVC, headroom or software volume. Where that
 * would be unsafe or would still change the samples, it is refused with a reason the user sees
 * in Audio Info, and MadMax's normal processing runs instead.
 */
object BitPerfectRules {

    /**
     * Reasons that depend on the volume setup, not on the track: checked when the output opens
     * and again while it plays, so turning DVC on reopens the output without bit-perfect.
     *
     * @param dvcActive     DVC is on for this output: it pins the device volume at maximum and
     *                      turns the level down digitally, so skipping it would be full volume.
     * @param usb           The USB exclusive driver is the output.
     * @param usbVolumeMode [UsbQuirks.VOLUME_HARDWARE], [UsbQuirks.VOLUME_SOFTWARE] or
     *                      [UsbQuirks.VOLUME_FIXED].
     */
    fun volumeRefusal(dvcActive: Boolean, usb: Boolean, usbVolumeMode: Int): String? = when {
        dvcActive ->
            "DVC is on for this output: it needs to turn the level down digitally. Turn DVC off for bit-perfect."
        usb && usbVolumeMode == UsbQuirks.VOLUME_SOFTWARE ->
            "USB volume is set to Software, which scales the samples. Pick Hardware or Fixed for bit-perfect."
        else -> null
    }

    /**
     * Reason the track itself can't go out bit-perfect on Android's bit-perfect mixer, or null.
     *
     * @param floatStream The stream would be opened as float (hi-res output on).
     * @param sourceBits  Bits per sample of the decoded track: 16, 24 or 32 (32 also for float);
     *                    0 when unknown.
     */
    fun trackRefusal(floatStream: Boolean, sourceBits: Int): String? =
        if (!floatStream && sourceBits > 16) {
            "the track is decoded at $sourceBits bits and the stream would be 16-bit. Turn on Hi-Res Output for a float stream."
        } else {
            null
        }

    /** Audio Info status for the USB route while bit-perfect is engaged. */
    fun usbActiveStatus(usbVolumeMode: Int): String {
        val volume = if (usbVolumeMode == UsbQuirks.VOLUME_FIXED) "volume on the DAC's own knob"
                     else "volume on the DAC's own control"
        return "Active — USB exclusive driver: no DSP, ReplayGain, fades, DVC or software volume; $volume"
    }

    /**
     * Reason a multichannel track cannot claim bit-perfect when forced stereo downmix is enabled.
     */
    fun channelRefusal(forceStereo: Boolean, channels: Int): String? =
        if (forceStereo && channels > 2) {
            "forced stereo downmix is on for this $channels-channel track. Turn off Force Stereo Downmix for bit-perfect."
        } else {
            null
        }

    /** True for a bit depth that a 16-bit stream would cut. */
    fun isDeep(bits: Int): Boolean = bits > 16
}
