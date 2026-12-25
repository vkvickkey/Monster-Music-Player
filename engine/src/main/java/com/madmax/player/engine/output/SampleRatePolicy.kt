package com.madmax.player.engine.output

/**
 * Decides which sample rate the hardware output should be opened at for a given track.
 *
 * This class is deliberately free of Android types so it can be covered by plain JVM unit tests.
 *
 * Rules, in order:
 *  1. A fixed rate chosen by the user ([FOLLOW_TRACK] not set) wins, as long as the device
 *     can play it. Otherwise it is treated like Follow Track.
 *  2. Follow Track: the track's own rate, if it is allowed and the device can play it.
 *  3. With base-rate scaling on: the lowest allowed integer multiple of the track rate that the
 *     device supports (44.1 kHz → 88.2 → 176.4 …, 48 kHz → 96 → 192 …). Upsampling by an
 *     integer factor keeps the original sample grid.
 *  4. The lowest allowed supported rate that is higher than the track rate, so nothing is lost.
 *  5. The highest allowed supported rate (only reached when everything is lower than the track).
 *  6. The track rate itself, so the caller never gets a rate of zero.
 *
 * An empty device rate list means the device accepts any rate (that is how Android reports
 * outputs that resample internally), in which case every candidate counts as supported.
 */
object SampleRatePolicy {

    /** Value of the fixed-rate preference that means "follow the track's sample rate". */
    const val FOLLOW_TRACK = 0

    /** Rates the user can allow or block, ordered from low to high. Index = bit in the mask. */
    val STANDARD_RATES = intArrayOf(
            44_100, 48_000,
            88_200, 96_000,
            176_400, 192_000,
            352_800, 384_000,
            705_600, 768_000
    )

    /**
     * The fixed-rate choices to show in settings for an output reporting [deviceRates]: Follow
     * Track, the rates it reports, and [current] so a rate chosen on another output stays visible.
     * An empty list means the output takes any rate, so every choice is kept.
     */
    fun offeredRates(choices: IntArray, deviceRates: IntArray, current: Int): IntArray =
        if (deviceRates.isEmpty()) choices
        else choices.filter { it == FOLLOW_TRACK || it == current || deviceRates.contains(it) }.toIntArray()

    /** Mask with every rate in [STANDARD_RATES] allowed. */
    val ALL_RATES_MASK: Int = (1 shl STANDARD_RATES.size) - 1

    /**
     * @param trackRate    Sample rate of the decoded track in Hz. Values <= 0 are returned as is.
     * @param deviceRates  Rates the output device reports, or an empty array for "any rate".
     * @param fixedRate    [FOLLOW_TRACK], or a rate in Hz the user forced for this output.
     * @param allowedMask  Bit mask over [STANDARD_RATES]. Rates outside that table (e.g. 32 kHz,
     *                     22.05 kHz) are never blocked by the mask, only by the device.
     * @param preferBaseRate Whether to prefer integer multiples of the track rate.
     * @return The rate in Hz the output should be opened at.
     */
    fun choose(
            trackRate: Int,
            deviceRates: IntArray,
            fixedRate: Int = FOLLOW_TRACK,
            allowedMask: Int = ALL_RATES_MASK,
            preferBaseRate: Boolean = true
    ): Int {
        if (trackRate <= 0) return trackRate

        val anyRate = deviceRates.isEmpty()
        fun supported(rate: Int) = rate > 0 && (anyRate || deviceRates.contains(rate))
        fun allowed(rate: Int): Boolean {
            val index = STANDARD_RATES.indexOf(rate)
            return index < 0 || (allowedMask and (1 shl index)) != 0
        }
        fun usable(rate: Int) = supported(rate) && allowed(rate)

        // 1. Fixed rate.
        if (fixedRate != FOLLOW_TRACK && supported(fixedRate)) return fixedRate

        // 2. Exact match.
        if (usable(trackRate)) return trackRate

        // Candidates: the allowed standard rates plus whatever odd rates the device reports.
        val candidates = (STANDARD_RATES.asSequence() + deviceRates.asSequence())
            .filter { usable(it) }
            .distinct()
            .sorted()
            .toList()
        if (candidates.isEmpty()) return trackRate

        // 3. Integer multiple of the track rate.
        if (preferBaseRate) {
            candidates.firstOrNull { it > trackRate && it % trackRate == 0 }?.let { return it }
        }

        // 4. Next higher rate, 5. otherwise the highest available.
        return candidates.firstOrNull { it > trackRate } ?: candidates.last()
    }

    /** True when [rate] belongs to the 44.1 kHz family (44.1, 88.2, 176.4 … kHz). */
    fun isBase44k(rate: Int): Boolean = rate > 0 && rate % 11_025 == 0

    /** Builds a mask over [STANDARD_RATES] from a list of rates in Hz. Unknown rates are ignored. */
    fun maskOf(vararg rates: Int): Int {
        var mask = 0
        for (rate in rates) {
            val index = STANDARD_RATES.indexOf(rate)
            if (index >= 0) mask = mask or (1 shl index)
        }
        return mask
    }
}
