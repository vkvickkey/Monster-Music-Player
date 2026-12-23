package com.madmax.player.engine.dsd

/**
 * DSD remastering: turns PCM into 1-bit DSD with a 5th-order sigma-delta modulator and packs it
 * as DoP, so a DSD DAC on MadMax's USB driver plays any track in DSD.
 *
 * One PCM frame at rate R becomes 16 DSD bits per channel at 16 × R, which is exactly one DoP
 * frame at R. So the output has the same frame count and rate as the input (176.4 kHz PCM →
 * DSD64 as DoP at 176.4 kHz; 352.8 kHz → DSD128) and the timeline does not change.
 *
 * - Upsampling ×16 by linear interpolation. Its images sit above 150 kHz, among the modulator's
 *   own ultrasonic noise, which the DAC's analogue filter removes.
 * - Noise transfer function: five zeros spread over 0–20 kHz (DC, ±10.8 kHz, ±18.1 kHz at
 *   DSD64), Butterworth poles placed for a peak gain of 1.5, the usual rule for a stable 1-bit
 *   loop. Simulated: 120 dB SNR in 0–20 kHz for a half-scale 1 kHz tone at DSD64.
 * - Level: PCM full scale maps to 50 % modulation, the SACD 0 dB reference (−6 dB against PCM
 *   full scale), and the input is clamped there. The loop is stable up to 55 %; should it ever
 *   run away anyway, its state is reset ([resets] counts it).
 *
 * Error-feedback form: v = x + G(z)·e, y = sign(v), e = y − v, with G = NTF − 1, so the output
 * is the input plus the shaped quantisation error. No Android code, so it is unit-tested.
 */
class DsdRemaster(val channels: Int) {

    init {
        require(channels in 1..2) { "DSD remastering supports mono and stereo, not $channels channels" }
    }

    /** Per channel: last 5 errors and last 5 feedback outputs, newest first. */
    private val err = Array(channels) { DoubleArray(ORDER) }
    private val fb = Array(channels) { DoubleArray(ORDER) }
    private val previous = DoubleArray(channels)
    private val packer = DopPacker(channels)
    private val dsdBytes = ByteArray(2 * channels)
    private var dopFrame = IntArray(channels)

    /** Times a channel's loop ran away and was reset. 0 in normal use. */
    var resets = 0
        private set

    fun reset() {
        for (c in 0 until channels) {
            err[c].fill(0.0)
            fb[c].fill(0.0)
            previous[c] = 0.0
        }
        packer.reset()
    }

    /**
     * Converts [frames] interleaved PCM frames of [input] (floats, full scale ±1) into DoP frames
     * in [output] (24-bit values as `value / 2^23`). [output] may be [input].
     */
    fun process(input: FloatArray, frames: Int, output: FloatArray) {
        for (f in 0 until frames) {
            val base = f * channels
            for (c in 0 until channels) {
                val target = input[base + c].toDouble().coerceIn(-1.0, 1.0) * INPUT_GAIN
                val start = previous[c]
                val step = (target - start) / BITS
                var older = 0
                var newer = 0
                for (j in 0 until BITS) {
                    val bit = modulate(c, start + step * (j + 1))
                    if (j < 8) older = (older shl 1) or bit else newer = (newer shl 1) or bit
                }
                previous[c] = target
                dsdBytes[c] = older.toByte()
                dsdBytes[channels + c] = newer.toByte()
            }
            packer.pack(dsdBytes, 0, 1, dopFrame)
            for (c in 0 until channels) output[base + c] = dopFrame[c] / SCALE_24
        }
    }

    /** One modulator step for channel [c]; returns the output bit (1 = +, 0 = −). */
    private fun modulate(c: Int, x: Double): Int {
        val e = err[c]
        val u = fb[c]
        var g = 0.0
        for (k in 0 until ORDER) g += G[k] * e[k] - D[k] * u[k]
        val v = x + g
        val y = if (v >= 0.0) 1.0 else -1.0
        if (v > RUNAWAY || v < -RUNAWAY) {
            e.fill(0.0)
            u.fill(0.0)
            resets++
            return if (y > 0) 1 else 0
        }
        for (k in ORDER - 1 downTo 1) {
            e[k] = e[k - 1]
            u[k] = u[k - 1]
        }
        e[0] = y - v
        u[0] = g
        return if (y > 0) 1 else 0
    }

    companion object {
        private const val ORDER = 5

        /** DSD bits per channel in one DoP frame. */
        private const val BITS = DopPacker.DSD_BITS_PER_FRAME

        /** PCM full scale → 50 % modulation (SACD 0 dB). */
        const val INPUT_GAIN = 0.5

        /** |v| in normal use stays below about 1.5; far beyond means the loop ran away. */
        private const val RUNAWAY = 8.0

        private const val SCALE_24 = 8388608f

        /** G = NTF − 1 numerator, z^-1 … z^-5. */
        private val G = doubleArrayOf(
                -0.8066046536937268, 2.9111168626404718, -3.968085044549303,
                2.418947702778418, -0.5560444200667365)

        /** NTF denominator, z^-1 … z^-5. */
        private val D = doubleArrayOf(
                -4.191194619333727, 7.082281889925061, -6.025313708016229,
                2.5788515702490367, -0.44395557993326346)

        /** PCM rates that carry DSD64 / DSD128 / DSD256 as DoP. */
        val PCM_RATES = intArrayOf(176_400, 352_800, 705_600)
    }
}
