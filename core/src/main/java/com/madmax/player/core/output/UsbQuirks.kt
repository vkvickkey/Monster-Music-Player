package com.madmax.player.core.output

/**
 * Workarounds for USB DACs that need them (Settings > Audio > Output > USB DAC).
 *
 * - Warm-up: some DACs take a moment to lock to a new stream and lose its first part, so
 *   silence is sent ahead of the audio when the stream starts.
 * - USB 1.1 compatibility: a full-speed (USB 1.1) link carries at most 1023 bytes per
 *   isochronous packet, about 96 kHz / 24-bit stereo. Some DACs and hubs claim more than
 *   they handle; the cap keeps them working.
 * - Volume mode: where the volume is applied.
 */
object UsbQuirks {

    /** The DAC's own volume control follows the phone volume (default). */
    const val VOLUME_HARDWARE = 0
    /** The DAC stays at 0 dB and MadMax scales the samples to the phone volume. */
    const val VOLUME_SOFTWARE = 1
    /** The DAC stays at 0 dB with no scaling: use the DAC's knob or MadMax volume control. */
    const val VOLUME_FIXED = 2

    val VOLUME_MODES = intArrayOf(VOLUME_HARDWARE, VOLUME_SOFTWARE, VOLUME_FIXED)

    val WARMUP_CHOICES_MS = intArrayOf(0, 100, 250, 500, 1000)

    const val FULL_SPEED_MAX_RATE = 96_000
    const val FULL_SPEED_MAX_BITS = 24

    fun isValidVolumeMode(mode: Int) = mode in VOLUME_MODES

    /** The rate and bit depth to ask for: unchanged, or capped for USB 1.1. */
    fun capFormat(sampleRate: Int, bitDepth: Int, fullSpeed: Boolean): Pair<Int, Int> {
        if (!fullSpeed) return sampleRate to bitDepth
        var rate = sampleRate
        // Halve until it fits, so 176.4 kHz becomes 88.2 kHz and stays in its family.
        while (rate > FULL_SPEED_MAX_RATE) rate /= 2
        return rate to minOf(bitDepth, FULL_SPEED_MAX_BITS)
    }

    /** Interleaved samples of silence for [ms] at [sampleRate] with [channels] channels. */
    fun warmupSamples(ms: Int, sampleRate: Int, channels: Int): Int {
        if (ms <= 0 || sampleRate <= 0 || channels <= 0) return 0
        return (sampleRate.toLong() * ms / 1000L).toInt() * channels
    }

    /** DAC volume in 1/256 dB for a mode: the mapped phone volume for hardware, else 0 dB. */
    fun dacVolumeDb256(mode: Int, mappedDb256: Short): Short =
        if (mode == VOLUME_HARDWARE) mappedDb256 else 0

    /** Gain MadMax applies to the samples: the mapped phone volume for software, else 1. */
    fun softwareGain(mode: Int, mappedGain: Float): Float =
        if (mode == VOLUME_SOFTWARE) mappedGain else 1f
}
