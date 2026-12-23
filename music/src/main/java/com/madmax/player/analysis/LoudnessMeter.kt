package com.madmax.player.analysis

import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.tan

/**
 * Loudness meter following ITU-R BS.1770-4 and EBU R128 (Tech 3341 / 3342), written from the
 * published specifications.
 *
 * Measures integrated loudness (gated), loudness range (LRA), maximum momentary (400 ms) and
 * maximum short-term (3 s) loudness. Feed interleaved float PCM with [process]; read the values
 * after the last block. Not thread-safe; one instance per analysis.
 *
 * @param sampleRate Sample rate in Hz.
 * @param channels   Interleaved channel count. Channel weights follow BS.1770: for 5.1 input
 *                   (L, R, C, LFE, Ls, Rs) the LFE is ignored and the surrounds get +1.5 dB.
 */
class LoudnessMeter(private val sampleRate: Int, private val channels: Int) {

    private val weights: DoubleArray = channelWeights(channels)
    private val filters = Array(channels) { KWeightingFilter(sampleRate) }

    /** Frames in one 100 ms sub-block. Blocks and short-term windows are built from these. */
    private val subBlockFrames = max(1, (sampleRate / 10.0).roundToInt())

    private var subBlockSum = 0.0
    private var subBlockCount = 0

    /** Weighted energy sum and frame count of every finished 100 ms sub-block. */
    private val subSums = ArrayList<Double>()
    private val subCounts = ArrayList<Int>()

    /** Mean-square energy of every 400 ms gating block (75 % overlap, 100 ms hop). */
    private val blockEnergies = ArrayList<Double>()

    /** Mean-square energy of every 3 s short-term window (100 ms hop). */
    private val shortTermEnergies = ArrayList<Double>()

    /** Adds [frames] frames of interleaved samples starting at [offset]. */
    fun process(samples: FloatArray, offset: Int = 0, frames: Int = (samples.size - offset) / channels) {
        var i = offset
        repeat(frames) {
            var sum = 0.0
            for (c in 0 until channels) {
                val w = weights[c]
                val y = filters[c].process(samples[i + c].toDouble())
                if (w != 0.0) sum += w * y * y
            }
            i += channels
            subBlockSum += sum
            if (++subBlockCount == subBlockFrames) finishSubBlock()
        }
    }

    private fun finishSubBlock() {
        subSums.add(subBlockSum)
        subCounts.add(subBlockCount)
        subBlockSum = 0.0
        subBlockCount = 0
        windowEnergy(BLOCK_SUBS)?.let { blockEnergies.add(it) }
        windowEnergy(SHORT_TERM_SUBS)?.let { shortTermEnergies.add(it) }
    }

    /** Mean-square energy of the last [subs] sub-blocks, or null if there aren't enough yet. */
    private fun windowEnergy(subs: Int): Double? {
        val n = subSums.size
        if (n < subs) return null
        var sum = 0.0
        var count = 0
        for (k in n - subs until n) {
            sum += subSums[k]
            count += subCounts[k]
        }
        return sum / count
    }

    /** Gated integrated loudness in LUFS, or [Double.NEGATIVE_INFINITY] for silence / too short. */
    val integratedLufs: Double
        get() {
            val absGated = blockEnergies.filter { loudness(it) > ABSOLUTE_GATE_LUFS }
            if (absGated.isEmpty()) return Double.NEGATIVE_INFINITY
            val relativeGate = loudness(absGated.average()) + RELATIVE_GATE_LU
            val gated = absGated.filter { loudness(it) > relativeGate }
            if (gated.isEmpty()) return Double.NEGATIVE_INFINITY
            return loudness(gated.average())
        }

    /** Loudness range in LU (EBU Tech 3342), or 0 when there is not enough material. */
    val loudnessRangeLu: Double
        get() {
            val absGated = shortTermEnergies.filter { loudness(it) > ABSOLUTE_GATE_LUFS }
            if (absGated.isEmpty()) return 0.0
            val relativeGate = loudness(absGated.average()) + LRA_RELATIVE_GATE_LU
            val values = absGated.map { loudness(it) }.filter { it > relativeGate }.sorted()
            if (values.size < 2) return 0.0
            return percentile(values, 0.95) - percentile(values, 0.10)
        }

    /** Highest 400 ms momentary loudness in LUFS. */
    val maxMomentaryLufs: Double
        get() = blockEnergies.maxOrNull()?.let { loudness(it) } ?: Double.NEGATIVE_INFINITY

    /** Highest 3 s short-term loudness in LUFS. */
    val maxShortTermLufs: Double
        get() = shortTermEnergies.maxOrNull()?.let { loudness(it) } ?: Double.NEGATIVE_INFINITY

    /**
     * Second-order IIR in transposed direct form II, for the two K-weighting stages:
     * a high-shelf "head" filter followed by the RLB high-pass. Coefficients are derived for
     * any sample rate from the BS.1770 analog prototype; at 48 kHz they equal the spec's table.
     */
    internal class KWeightingFilter(sampleRate: Int) {
        val shelf = Biquad.highShelf(sampleRate)
        val highPass = Biquad.highPass(sampleRate)
        fun process(x: Double): Double = highPass.process(shelf.process(x))
    }

    internal class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
        private var z1 = 0.0
        private var z2 = 0.0

        fun process(x: Double): Double {
            val y = b0 * x + z1
            z1 = b1 * x - a1 * y + z2
            z2 = b2 * x - a2 * y
            return y
        }

        companion object {
            private const val SHELF_F0 = 1681.974450955533
            private const val SHELF_GAIN_DB = 3.999843853973347
            private const val SHELF_Q = 0.7071752369554196
            private const val HP_F0 = 38.13547087602444
            private const val HP_Q = 0.5003270373238773

            fun highShelf(sampleRate: Int): Biquad {
                val k = tan(PI * SHELF_F0 / sampleRate)
                val vh = 10.0.pow(SHELF_GAIN_DB / 20.0)
                val vb = vh.pow(0.4996667741545416)
                val a0 = 1.0 + k / SHELF_Q + k * k
                return Biquad(
                        b0 = (vh + vb * k / SHELF_Q + k * k) / a0,
                        b1 = 2.0 * (k * k - vh) / a0,
                        b2 = (vh - vb * k / SHELF_Q + k * k) / a0,
                        a1 = 2.0 * (k * k - 1.0) / a0,
                        a2 = (1.0 - k / SHELF_Q + k * k) / a0)
            }

            fun highPass(sampleRate: Int): Biquad {
                val k = tan(PI * HP_F0 / sampleRate)
                val a0 = 1.0 + k / HP_Q + k * k
                return Biquad(
                        b0 = 1.0, b1 = -2.0, b2 = 1.0,
                        a1 = 2.0 * (k * k - 1.0) / a0,
                        a2 = (1.0 - k / HP_Q + k * k) / a0)
            }
        }
    }

    companion object {
        const val ABSOLUTE_GATE_LUFS = -70.0
        const val RELATIVE_GATE_LU = -10.0
        const val LRA_RELATIVE_GATE_LU = -20.0

        /** ReplayGain 2 reference loudness. */
        const val REPLAY_GAIN_REFERENCE_LUFS = -18.0

        private const val BLOCK_SUBS = 4        // 400 ms
        private const val SHORT_TERM_SUBS = 30  // 3 s

        fun loudness(meanSquare: Double): Double =
            if (meanSquare <= 0.0) Double.NEGATIVE_INFINITY else -0.691 + 10.0 * log10(meanSquare)

        fun channelWeights(channels: Int): DoubleArray = when (channels) {
            // L, R, C, LFE, Ls, Rs
            6 -> doubleArrayOf(1.0, 1.0, 1.0, 0.0, 1.41, 1.41)
            // 5.0: L, R, C, Ls, Rs
            5 -> doubleArrayOf(1.0, 1.0, 1.0, 1.41, 1.41)
            else -> DoubleArray(channels) { 1.0 }
        }

        /** Nearest-rank percentile on an ascending list. */
        internal fun percentile(sorted: List<Double>, p: Double): Double {
            val index = ((sorted.size - 1) * p).roundToInt().coerceIn(0, sorted.size - 1)
            return sorted[index]
        }

        /**
         * ReplayGain 2 style gain (to −18 LUFS) that also keeps the true peak at or below
         * [ceilingDbtp]. Returns null when loudness is not measurable.
         */
        fun suggestedGainDb(integratedLufs: Double, truePeakDbtp: Double, ceilingDbtp: Double = -1.0): Double? {
            if (!integratedLufs.isFinite()) return null
            val gain = REPLAY_GAIN_REFERENCE_LUFS - integratedLufs
            return if (truePeakDbtp.isFinite()) minOf(gain, ceilingDbtp - truePeakDbtp) else gain
        }
    }
}
