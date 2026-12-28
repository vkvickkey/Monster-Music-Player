package com.madmax.player.engine.output

/**
 * Chooses audio output settings for one output device from what that device reports.
 *
 * Pure logic (no Android types) so every rule is unit-tested; [AudioAutoConfigurator] gathers the
 * device facts and writes the result into the preferences. The rules are MadMax's own:
 *
 * - **Sample rate.** An output that runs at a single rate (most speakers, many Bluetooth links)
 *   gets that rate fixed, so MadMax's own sinc resampler does the conversion instead of Android's.
 *   An output that offers several rates follows the track, limited to the rates it reports.
 * - **Hi-Res (float) output** on wired, USB and other high-rate outputs; off on the speaker and
 *   Bluetooth, where the link or the amplifier cannot carry it and float only costs battery.
 * - **Dither** when the output is 16-bit (Hi-Res off), never on float output.
 * - **Bit-perfect** where the platform or the USB driver can provide it, but only when no
 *   equalizer or effect is in use, because bit-perfect bypasses them.
 * - **Rate switching between gapless tracks** only where the rate actually follows the track and
 *   the link is not Bluetooth (reconfiguring a Bluetooth stream can drop audio for seconds).
 */
object AudioAutoConfig {

    enum class OutputKind { SPEAKER, WIRED, BLUETOOTH, USB, OTHER }

    /** Facts about the current output, as reported by the platform. */
    data class Input(
            val kind: OutputKind,
            /** Rates the device reports; empty means "not reported". */
            val sampleRates: IntArray,
            /** Device reports float PCM or a 24/32-bit integer encoding. */
            val supportsHighResEncoding: Boolean,
            /** Android 14+ bit-perfect mixer offered for this device. */
            val supportsBitPerfect: Boolean,
            /** MadMax's own USB exclusive driver is driving this DAC. */
            val usbExclusiveActive: Boolean,
            /** An equalizer or any effect is switched on. */
            val dspInUse: Boolean,
            /** The rate Android's own mixer runs at (usually 48 kHz); 0 = unknown. */
            val mixerRate: Int = 0
    )

    /** The settings [AudioAutoConfigurator] writes. */
    data class Settings(
            val outputSampleRate: Int,
            val allowedRatesMask: Int,
            val preferBaseRate: Boolean,
            val hiresOutput: Boolean,
            val dither: Boolean,
            val bitPerfect: Boolean,
            val gaplessRateSwitch: Boolean,
            val usbBitDepth: Int
    )

    data class Result(val settings: Settings, val reasons: List<String>)

    /** Value of `AudioPreferences.USB_BIT_DEPTH_AUTO`. */
    const val USB_BIT_DEPTH_AUTO = 0

    fun recommend(input: Input): Result {
        val reasons = ArrayList<String>()
        val standard = input.sampleRates.filter { it in SampleRatePolicy.STANDARD_RATES }.distinct().sorted()
        val maxRate = input.sampleRates.maxOrNull() ?: 0

        // Sample rate and the set of rates Follow Track may use.
        val singleRate = input.sampleRates.distinct().singleOrNull()
        val outputRate: Int
        val mask: Int
        // Speaker and Bluetooth always go through Android's mixer, which converts anything that
        // isn't its own rate with a plain resampler. Sending it that rate already, converted by
        // MadMax's own resampler, is the cleaner path (the same choice Poweramp makes).
        val throughMixer = input.kind == OutputKind.SPEAKER || input.kind == OutputKind.BLUETOOTH
        if (throughMixer && input.mixerRate > 0) {
            outputRate = input.mixerRate
            mask = SampleRatePolicy.ALL_RATES_MASK
            reasons += "Output fixed to ${rateLabel(input.mixerRate)}, the phone's own rate: " +
                    "MadMax's resampler (SoX after Best sound) converts, not Android's mixer"
        } else if (singleRate != null && singleRate > 0 && !input.usbExclusiveActive) {
            outputRate = singleRate
            mask = SampleRatePolicy.ALL_RATES_MASK
            reasons += "Output runs only at ${rateLabel(singleRate)}: fixed to it, MadMax resamples"
        } else {
            outputRate = SampleRatePolicy.FOLLOW_TRACK
            mask = if (standard.isEmpty()) {
                SampleRatePolicy.ALL_RATES_MASK
            } else {
                SampleRatePolicy.maskOf(*standard.toIntArray())
            }
            reasons += if (standard.isEmpty()) {
                "Follow track rate (device reports no rate list)"
            } else {
                "Follow track rate, limited to ${standard.joinToString(", ") { rateLabel(it) }}"
            }
        }

        // Float (Hi-Res) output.
        val highResCapable = input.usbExclusiveActive || input.supportsHighResEncoding || maxRate > 48_000
        val hires = when (input.kind) {
            OutputKind.SPEAKER -> false
            OutputKind.WIRED, OutputKind.USB, OutputKind.BLUETOOTH, OutputKind.OTHER -> highResCapable
        }
        reasons += when {
            hires && input.kind == OutputKind.BLUETOOTH -> "Hi-Res output on: Bluetooth link reports more than 16-bit / 48 kHz"
            hires -> "Hi-Res output on: the output takes more than 16-bit / 48 kHz"
            input.kind == OutputKind.BLUETOOTH -> "Hi-Res output off: Bluetooth link reports standard 16-bit / 48 kHz"
            input.kind == OutputKind.SPEAKER -> "Hi-Res output off: no audible gain on the speaker"
            else -> "Hi-Res output off: the output reports no high-resolution format"
        }

        val dither = !hires
        if (dither) reasons += "Dither on for 16-bit output"

        // Bit-perfect.
        val bitPerfectPossible = input.supportsBitPerfect || input.usbExclusiveActive
        val bitPerfect = bitPerfectPossible && !input.dspInUse
        when {
            bitPerfect -> reasons += "Bit-perfect on: supported by this output and no EQ or effect is in use"
            bitPerfectPossible -> reasons += "Bit-perfect left off: it would bypass your equalizer and effects"
        }

        val rateSwitch = outputRate == SampleRatePolicy.FOLLOW_TRACK && input.kind != OutputKind.BLUETOOTH
        if (rateSwitch) reasons += "Output reopens at each track's rate between gapless tracks"

        return Result(
                Settings(
                        outputSampleRate = outputRate,
                        allowedRatesMask = mask,
                        preferBaseRate = true,
                        hiresOutput = hires,
                        dither = dither,
                        bitPerfect = bitPerfect,
                        gaplessRateSwitch = rateSwitch,
                        usbBitDepth = USB_BIT_DEPTH_AUTO
                ),
                reasons
        )
    }

    /** "44.1 kHz", "96 kHz" (same style as AudioCapabilityProbe.formatRate, without Android). */
    private fun rateLabel(rate: Int): String {
        val khz = rate / 1000.0
        return if (rate % 1000 == 0) "${rate / 1000} kHz" else "${"%.1f".format(java.util.Locale.US, khz)} kHz"
    }
}
