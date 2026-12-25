package com.madmax.player.engine.dsd

/**
 * Decides whether a DSD file may be sent as DoP, and whether a DoP stream is still safe to
 * hear right now. DoP only works when every bit reaches the DAC unchanged; anything that
 * touches the samples turns it into loud noise, so the rules are strict.
 *
 * Pure logic: [DopRoute] fills in the conditions from the app's state.
 */
object DopRoutePolicy {

    /** DSD output setting: decode to PCM (every output). */
    const val MODE_PCM = 0

    /** DSD output setting: DoP through MadMax's USB driver when possible, PCM otherwise. */
    const val MODE_DOP = 1

    /**
     * DSD output setting: native DSD (the DAC's raw DSD alt-setting) when the DAC offers one,
     * else DoP, else PCM. Inside MadMax it travels as DoP; the USB driver repacks it.
     */
    const val MODE_NATIVE = 2

    val MODES = intArrayOf(MODE_PCM, MODE_DOP, MODE_NATIVE)

    /**
     * Rate (32-bit DSD words per second) to open the DAC's native DSD alt-setting at for DoP at
     * [dopRate], or 0 when native DSD is not used: it must be asked for, the DAC must offer it and
     * the stream must be mono or stereo DoP.
     */
    fun nativeWordRate(mode: Int, dacHasNativeDsd: Boolean, dopRate: Int, channels: Int): Int =
        if (mode == MODE_NATIVE && dacHasNativeDsd && channels in 1..2 && dopRate > 0 && dopRate % 2 == 0) {
            dopRate / 2
        } else {
            0
        }

    /** Highest DoP frame rate offered (DSD256 = 705.6 kHz). */
    const val MAX_DOP_RATE = 768_000

    /** Everything that decides whether DoP can be used. */
    data class Conditions(
            val mode: Int,
            val usbExclusiveActive: Boolean,
            val bitPerfectEnabled: Boolean,
            /** USB bit depth setting: 0 = Auto, else 16/24/32. */
            val usbBitDepthSetting: Int,
            val karaoke: Boolean,
            val nightMode: Boolean,
            val forcedDownmix: Boolean,
            val crossfade: Boolean,
            val skipSilence: Boolean,
            val speed: Float,
            /** Pitch shift in semitones; 0 = none. */
            val pitchSemitones: Float,
            /** Swap left and right needs the DSP, which DoP bypasses. */
            val channelSwap: Boolean = false
    )

    /**
     * Null when a stream with [dsdRate] and [channels] may start as DoP, else the reason it
     * plays as PCM instead (shown in Audio Info).
     */
    fun whyNotDop(c: Conditions, dsdRate: Int, channels: Int): String? = when {
        c.mode == MODE_PCM || c.mode !in MODES -> "DSD output is set to PCM"
        !c.usbExclusiveActive -> "DoP needs MadMax's USB DAC driver"
        !c.bitPerfectEnabled -> "DoP needs Bit-Perfect on"
        c.usbBitDepthSetting == 16 -> "DoP needs 24- or 32-bit USB output"
        channels !in 1..2 -> "DoP is limited to stereo"
        dsdRate <= 0 || dsdRate % 44_100 != 0 && dsdRate % 48_000 != 0 -> "Unknown DSD rate $dsdRate"
        dsdRate / DopPacker.DSD_BITS_PER_FRAME > MAX_DOP_RATE -> "DSD rate too high for DoP"
        else -> sampleChangers(c)
    }

    /**
     * True while a DoP stream may be heard: the DAC runs at exactly [dopRate] with at least
     * 24 bits and nothing in the chain changes samples. When false the mixer silences the
     * stream instead of letting noise through.
     */
    fun isSafeToPlay(c: Conditions, dopRate: Int, negotiatedRate: Int, negotiatedBits: Int): Boolean =
        c.usbExclusiveActive && c.bitPerfectEnabled &&
                negotiatedRate == dopRate && negotiatedBits >= 24 &&
                sampleChangers(c) == null

    /** Remastering setting: off. Otherwise the setting is the DoP PCM rate (176.4 / 352.8 kHz). */
    const val REMASTER_OFF = 0

    /** Remastering targets: DSD64 and DSD128 as DoP. */
    val REMASTER_RATES = intArrayOf(176_400, 352_800)

    /**
     * Rate the output should open at while DSD remastering is on, or 0 when it is not used.
     * Every track is resampled to the remastering rate, except DoP-rate tracks above it (a DSD128
     * file sent as DoP, or 352.8 kHz DXD), which keep their own rate and become DSD128.
     */
    fun remasterOutputRate(remasterSetting: Int, usbExclusiveActive: Boolean, usbBitDepthSetting: Int, trackRate: Int): Int {
        if (remasterSetting !in REMASTER_RATES || !usbExclusiveActive || usbBitDepthSetting == 16) return 0
        return if (trackRate in DsdRemaster.PCM_RATES && trackRate > remasterSetting) trackRate else remasterSetting
    }

    /**
     * True when the PCM about to go to the DAC should be remastered to DSD: the setting is on, the
     * USB driver runs at a DoP rate with at least 24 bits, and the stream is mono or stereo.
     */
    fun shouldRemaster(remasterSetting: Int, usbExclusiveActive: Boolean, negotiatedRate: Int,
                       negotiatedBits: Int, channels: Int): Boolean =
        remasterSetting in REMASTER_RATES && usbExclusiveActive && negotiatedBits >= 24 &&
                negotiatedRate in DsdRemaster.PCM_RATES && channels in 1..2

    private fun sampleChangers(c: Conditions): String? = when {
        c.karaoke -> "Karaoke changes the samples"
        c.nightMode -> "Night mode changes the samples"
        c.forcedDownmix -> "Mono or stereo downmix changes the samples"
        c.channelSwap -> "Swap left and right needs the DSP"
        c.crossfade -> "Crossfade changes the samples"
        c.skipSilence -> "Skip silence changes the samples"
        c.speed != 1f || c.pitchSemitones != 0f -> "Speed or pitch is not 1x"
        else -> null
    }
}
