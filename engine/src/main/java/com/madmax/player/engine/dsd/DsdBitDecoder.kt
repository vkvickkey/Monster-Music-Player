package com.madmax.player.engine.dsd

/**
 * MadMax's own DSD to PCM converter: 1-bit DSD at [dsdRate] in, float PCM at [outputRate] out.
 *
 * Stage 1 filters the bits and divides the rate by 8 in one step. A DSD bit is +1 or -1, so the
 * filter's sum over each byte of history is looked up in a table (256 entries per 8 taps)
 * instead of multiplied: one lookup per byte per 8 taps. It keeps the band up to the output's
 * Nyquist frequency free of aliases with [DsdFilterDesign.STOPBAND_DB] of rejection. The
 * halving stages of [DsdPcmDecimator] take it the rest of the way, the last one flat to
 * [DsdFilterDesign.PASSBAND] × the output rate and closed at its Nyquist frequency.
 *
 * Input: byte-interleaved frames, one byte per channel per frame, most significant bit first (the
 * oldest), as DSDIFF stores them and [DsdFormat.interleaveDsfBlocks] makes of DSF. Full DSD
 * modulation (+1 / -1) is full scale; the level matches FFmpeg's DSD decoder. Streaming.
 */
class DsdBitDecoder(val channels: Int, val dsdRate: Int, val outputRate: Int) {

    /** DSD bits per output frame. */
    val factor: Int = dsdRate / outputRate

    init {
        require(channels in 1..8) { "Unsupported channel count $channels" }
        require(dsdRate % outputRate == 0 && factor >= 16 && factor and (factor - 1) == 0) {
            "Can't convert DSD at $dsdRate Hz to $outputRate Hz"
        }
    }

    /** Stage 1 taps (a multiple of 8) and its lookup table, [tables] × 256 entries. */
    val stage1Taps: Int
    private val tables: Int
    private val lut: FloatArray

    /** Stage 1 filter, zero-padded to [stage1Taps] (for tests). */
    internal val stage1Coeffs: DoubleArray

    init {
        // Stage 1 output rate R1 = dsdRate / 8; keep [0, Fo/2] free: stop from R1 - Fo/2.
        val r1 = dsdRate / 8.0
        val transition = (r1 - outputRate) / dsdRate
        val h = DsdFilterDesign.lowPass(DsdFilterDesign.tapsFor(transition), r1 / 2 / dsdRate)
        tables = (h.size + 7) / 8
        stage1Taps = tables * 8
        val padded = h.copyOf(stage1Taps)
        stage1Coeffs = padded
        lut = FloatArray(tables * 256)
        // y (at the end of byte n) = sum over t of table t [byte n - t], where table t holds
        // sum over i of h[8t + 7 - i] * (bit i from the top of the byte ? +1 : -1).
        for (t in 0 until tables) {
            for (b in 0 until 256) {
                var acc = 0.0
                for (i in 0 until 8) {
                    val bit = (b shr (7 - i)) and 1
                    acc += padded[8 * t + 7 - i] * (if (bit == 1) 1.0 else -1.0)
                }
                lut[t * 256 + b] = acc.toFloat()
            }
        }
    }

    private val rest = DsdPcmDecimator(channels, factor / 8)

    /** Per channel byte history, doubled so a window can be read without wrapping. */
    private val history = Array(channels) { IntArray(tables * 2) }
    private var writePos = 0
    private var stage1Out = FloatArray(0)

    fun reset() {
        for (h in history) h.fill(IDLE)
        writePos = 0
        rest.reset()
    }

    init {
        reset()
    }

    /** Output frames that [frames] input byte frames can produce at most. */
    fun maxOutputFrames(frames: Int): Int = frames * 8 / factor + 1

    /**
     * Converts [frames] byte frames of [src] (from [offset]) and writes interleaved float frames
     * to [out]. Returns how many.
     */
    fun process(src: ByteArray, offset: Int, frames: Int, out: FloatArray): Int {
        val n = frames * channels
        if (stage1Out.size < n) stage1Out = FloatArray(n)
        stage1(src, offset, frames, stage1Out)
        return rest.process(stage1Out, frames, out)
    }

    /** Stage 1 alone: one float frame per byte frame, at dsdRate / 8. */
    internal fun stage1(src: ByteArray, offset: Int, frames: Int, out: FloatArray) {
        val t = tables
        for (f in 0 until frames) {
            val base = offset + f * channels
            val ob = f * channels
            for (c in 0 until channels) {
                val h = history[c]
                val v = src[base + c].toInt() and 0xFF
                h[writePos] = v
                h[writePos + t] = v
            }
            writePos++
            if (writePos == t) writePos = 0
            // Newest byte at writePos + t - 1, byte n - k at writePos + t - 1 - k.
            val newest = writePos + t - 1
            for (c in 0 until channels) {
                val h = history[c]
                var acc = 0f
                var k = 0
                var at = newest
                while (k < t) {
                    acc += lut[(k shl 8) + h[at]]
                    k++
                    at--
                }
                out[ob + c] = acc
            }
        }
    }

    companion object {
        /** DSD silence (four ones, four zeros), so a fresh start or seek doesn't click. */
        const val IDLE = 0x69

        /**
         * Output rate for [dsdRate] near [targetRate]: the lowest power-of-two division of the DSD
         * rate at or above it, and at least 16 DSD bits per frame (88.2 kHz and 176.4 kHz for
         * the 44.1 kHz family, 96 kHz and 192 kHz for the 48 kHz family).
         */
        fun outputRateFor(dsdRate: Int, targetRate: Int): Int {
            val factor = maxOf(16, DsdPcmDecimator.factorFor(dsdRate, targetRate))
            return dsdRate / factor
        }
    }
}
