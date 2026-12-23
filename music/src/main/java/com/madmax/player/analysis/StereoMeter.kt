package com.madmax.player.analysis

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Stereo image and silence statistics from interleaved PCM:
 *  - L/R correlation (+1 = mono, 0 = unrelated, −1 = one channel inverted)
 *  - side-to-mid energy ratio in dB
 *  - identical channels (dual mono) and reversed polarity
 *  - leading and trailing silence, measured on 10 ms blocks below [silenceThresholdDb]
 *
 * Only the first two channels are used for the stereo values; silence uses all channels.
 */
class StereoMeter(
        private val sampleRate: Int,
        private val channels: Int,
        private val silenceThresholdDb: Double = -60.0
) {
    private var sumLR = 0.0
    private var sumLL = 0.0
    private var sumRR = 0.0
    private var sumMid = 0.0
    private var sumSide = 0.0

    private val blockFrames = max(1, sampleRate / 100)
    private val silenceThreshold = Math.pow(10.0, silenceThresholdDb / 20.0)
    private var blockPeak = 0.0
    private var blockCount = 0
    private var blocks = 0L
    private var firstLoudBlock = -1L
    private var lastLoudBlock = -1L
    private var totalFrames = 0L

    fun process(samples: FloatArray, offset: Int = 0, frames: Int = (samples.size - offset) / channels) {
        var i = offset
        repeat(frames) {
            if (channels >= 2) {
                val l = samples[i].toDouble()
                val r = samples[i + 1].toDouble()
                sumLR += l * r
                sumLL += l * l
                sumRR += r * r
                val m = (l + r) * 0.5
                val s = (l - r) * 0.5
                sumMid += m * m
                sumSide += s * s
            }
            for (c in 0 until channels) blockPeak = max(blockPeak, abs(samples[i + c].toDouble()))
            i += channels
            totalFrames++
            if (++blockCount == blockFrames) finishBlock()
        }
    }

    private fun finishBlock() {
        if (blockPeak > silenceThreshold) {
            if (firstLoudBlock < 0) firstLoudBlock = blocks
            lastLoudBlock = blocks
        }
        blocks++
        blockPeak = 0.0
        blockCount = 0
    }

    /** Pearson correlation of L and R, or null for mono / silent input. */
    val correlation: Double?
        get() {
            if (channels < 2 || sumLL <= 0.0 || sumRR <= 0.0) return null
            return sumLR / sqrt(sumLL * sumRR)
        }

    /** Side energy relative to mid energy in dB; −∞ for identical channels. */
    val sideToMidDb: Double?
        get() {
            if (channels < 2 || sumMid <= 0.0) return null
            return if (sumSide <= 0.0) Double.NEGATIVE_INFINITY else 10.0 * log10(sumSide / sumMid)
        }

    /** True when both channels carry the same signal (side at least 90 dB below mid). */
    val identicalChannels: Boolean
        get() = channels >= 2 && sumMid > 0.0 && sumSide <= sumMid * 1e-9

    /** True when one channel looks like the polarity-inverted copy of the other. */
    val reversedPolarity: Boolean
        get() = (correlation ?: 0.0) < -0.9

    /** Silence before the first non-silent 10 ms block, in milliseconds. */
    val leadingSilenceMs: Long
        get() = if (firstLoudBlock < 0) durationMs else firstLoudBlock * blockFrames * 1000L / sampleRate

    /** Silence after the last non-silent 10 ms block, in milliseconds. */
    val trailingSilenceMs: Long
        get() {
            if (lastLoudBlock < 0) return durationMs
            val endOfLoud = (lastLoudBlock + 1) * blockFrames
            return max(0L, (totalFrames - endOfLoud) * 1000L / sampleRate)
        }

    private val durationMs: Long get() = totalFrames * 1000L / sampleRate
}
