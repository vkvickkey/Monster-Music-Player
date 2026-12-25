package com.madmax.player.engine.audio

/**
 * One block of audio that has already been through MadMax's post-mix chain, kept until the
 * output has taken all of it.
 *
 * An output may accept only part of a block (its buffer is full). The mixer then offers the
 * same block again. Without this the chain would run a second time on the rest, and every
 * filter, limiter and fade would step twice over the same audio, which is heard as a glitch.
 * The block is keyed by the mixer's presentation time, so a retry is recognised.
 */
class ProcessedBlock {

    /** The samples; valid from [start] to [end]. */
    var data: FloatArray = FloatArray(0)
        private set
    var start = 0
        private set
    var end = 0
        private set
    private var ptsUs = Long.MIN_VALUE

    val remaining: Int get() = end - start
    val isEmpty: Boolean get() = start >= end

    /** True when this still holds unwritten samples of the block presented at [ptsUs]. */
    fun isFor(ptsUs: Long): Boolean = !isEmpty && this.ptsUs == ptsUs

    /**
     * Stores [count] processed samples of [src] as the block for [ptsUs]. The array only grows,
     * so after the first few blocks no memory is allocated on the audio thread.
     */
    fun load(src: FloatArray, count: Int, ptsUs: Long) {
        val n = count.coerceIn(0, src.size)
        if (data.size < n) data = FloatArray(n)
        System.arraycopy(src, 0, data, 0, n)
        start = 0
        end = n
        this.ptsUs = ptsUs
    }

    /** The output took [n] more samples. */
    fun consume(n: Int) {
        start = (start + n.coerceAtLeast(0)).coerceAtMost(end)
    }

    /** Moves the unwritten samples to index 0, for outputs that always write from the start. */
    fun compact() {
        if (start == 0) return
        val n = remaining
        System.arraycopy(data, start, data, 0, n)
        start = 0
        end = n
    }

    fun clear() {
        start = 0
        end = 0
        ptsUs = Long.MIN_VALUE
    }
}
