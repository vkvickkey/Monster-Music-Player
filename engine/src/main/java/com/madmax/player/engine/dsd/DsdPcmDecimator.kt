package com.madmax.player.engine.dsd

/**
 * Brings high-rate PCM from DSD down to the DSD-to-PCM rate by a power-of-two [factor]. It is used
 * after MadMax's own DSD bit decoder ([DsdBitDecoder]), and after FFmpeg's DSD decoder (DSD rate /
 * 8) for files MadMax can't read itself (DST-compressed DSDIFF).
 *
 * A chain of halving stages, each a Kaiser-windowed linear-phase FIR built for
 * [DsdFilterDesign.STOPBAND_DB] of rejection:
 *  - every stage but the last only keeps the band up to the output's Nyquist frequency free of
 *    aliases, which makes it a half-band filter (every other tap zero, skipped);
 *  - the last stage is flat to [DsdFilterDesign.PASSBAND] × the output rate and fully stops at the
 *    output's Nyquist frequency, so nothing folds back and DSD's ultrasonic noise is removed.
 *
 * Streaming: state carries over between [process] calls, so a stream cut into any pieces gives
 * the same output. Each stage runs only at its output instants.
 */
class DsdPcmDecimator(val channels: Int, val factor: Int) {

    init {
        require(channels in 1..8) { "Unsupported channel count $channels" }
        require(factor >= 1 && factor and (factor - 1) == 0) { "Factor $factor is not a power of two" }
    }

    private val stages: Array<HalvingStage> = run {
        val count = Integer.numberOfTrailingZeros(factor)
        Array(count) { i ->
            val last = i == count - 1
            if (last) {
                // Input rate = 2 × output: pass to PASSBAND/2, stop at 0.25 (the output's Nyquist).
                val pass = DsdFilterDesign.PASSBAND / 2
                val taps = DsdFilterDesign.tapsFor(0.25 - pass)
                HalvingStage(channels, DsdFilterDesign.lowPass(taps, (pass + 0.25) / 2))
            } else {
                // Input rate R = 2^(count - i) × output Fo: keep [0, Fo/2] free of aliases.
                val ratio = 1.0 / (1 shl (count - i))      // Fo / R
                val taps = DsdFilterDesign.tapsFor(0.5 - ratio)
                HalvingStage(channels, DsdFilterDesign.lowPass(taps, 0.25))
            }
        }
    }

    /** Taps of each stage, first to last (for tests and logs). */
    val stageTaps: IntArray get() = IntArray(stages.size) { stages[it].taps }

    private var scratch = FloatArray(0)

    fun reset() {
        for (s in stages) s.reset()
    }

    /** Output frames that [frames] input frames can produce at most. */
    fun maxOutputFrames(frames: Int): Int = frames / factor + 1

    /**
     * Filters and decimates [frames] interleaved frames of [input]. Writes interleaved frames to
     * [output] and returns how many. [input] is left unchanged.
     */
    fun process(input: FloatArray, frames: Int, output: FloatArray): Int {
        if (factor == 1) {
            System.arraycopy(input, 0, output, 0, frames * channels)
            return frames
        }
        // First stage reads [input]; the rest work in place in a scratch buffer (each stage writes
        // output frame k only after reading input frame 2k + 1, so in place is safe).
        val needed = (frames / 2 + 1) * channels
        if (scratch.size < needed) scratch = FloatArray(needed)
        var n = stages[0].process(input, frames, if (stages.size == 1) output else scratch)
        for (i in 1 until stages.size) {
            val dst = if (i == stages.size - 1) output else scratch
            n = stages[i].process(scratch, n, dst)
        }
        return n
    }

    /** One ÷2 FIR stage over interleaved frames. Zero taps are skipped. */
    private class HalvingStage(private val channels: Int, coeffs: DoubleArray) {
        val taps = coeffs.size
        private val index: IntArray
        private val weight: DoubleArray

        init {
            val nz = coeffs.indices.filter { coeffs[it] != 0.0 }
            index = nz.toIntArray()
            weight = DoubleArray(nz.size) { coeffs[nz[it]] }
        }

        /** Per channel, doubled so a window can always be read without wrapping. */
        private val history = Array(channels) { FloatArray(taps * 2) }
        private var writePos = 0
        private var phase = 0

        fun reset() {
            for (h in history) h.fill(0f)
            writePos = 0
            phase = 0
        }

        fun process(input: FloatArray, frames: Int, output: FloatArray): Int {
            var out = 0
            for (f in 0 until frames) {
                val base = f * channels
                for (c in 0 until channels) {
                    val v = input[base + c]
                    val h = history[c]
                    h[writePos] = v
                    h[writePos + taps] = v
                }
                writePos++
                if (writePos == taps) writePos = 0
                phase = phase xor 1
                if (phase == 0) {
                    // Oldest sample of the window sits at writePos, the newest at writePos + taps - 1.
                    val ob = out * channels
                    for (c in 0 until channels) {
                        val h = history[c]
                        var acc = 0.0
                        for (k in index.indices) acc += weight[k] * h[writePos + index[k]]
                        output[ob + c] = acc.toFloat()
                    }
                    out++
                }
            }
            return out
        }
    }

    companion object {
        /** Output rates offered for DSD decoded to PCM. */
        val TARGET_RATES = intArrayOf(88_200, 176_400)
        const val DEFAULT_TARGET_RATE = 176_400

        /**
         * The power-of-two factor that brings [decodedRate] down to the lowest rate that is still
         * at or above [targetRate] (1 when it already is at or below it).
         */
        fun factorFor(decodedRate: Int, targetRate: Int): Int {
            var factor = 1
            while (decodedRate / (factor * 2) >= targetRate && decodedRate % (factor * 2) == 0) factor *= 2
            return factor
        }
    }
}
