package com.madmax.player.engine.audio

import kotlin.math.abs

/**
 * Moves between processed and unprocessed audio when the global DSP bypass is switched.
 *
 * The switch is never a jump: for [FADE_SECONDS] the output is a per-frame blend of the
 * unprocessed copy and the processed block, from one to the other. Once the bypass has fully
 * taken over, the DSP is not run at all; when it is switched off again, [begin] says so with
 * [Block.START], so the caller can clear the DSP's filter memory before the fade in.
 *
 * Only the audio thread calls [begin] and [blend]. Nothing here allocates.
 */
class DspBypassFade {

    /** What the current block should do. */
    enum class Block {
        /** Run the DSP; no blend. */
        PROCESS,

        /** Don't run the DSP at all. */
        SKIP,

        /** Run the DSP after clearing its memory, keep a dry copy, then [blend]. */
        START,

        /** Run the DSP, keep a dry copy, then [blend]. */
        FADE
    }

    /** How much of the processed signal is heard, 0 (bypassed) to 1 (processing). */
    var wet: Float = 1f
        private set

    private var target = 1f

    /**
     * Decides what to do with the next block. [bypass] is the user's switch. Call once per block.
     */
    fun begin(bypass: Boolean): Block {
        val wasSilent = wet <= 0f
        target = if (bypass) 0f else 1f
        return when {
            wet == target -> if (target == 0f) Block.SKIP else Block.PROCESS
            wasSilent -> Block.START
            else -> Block.FADE
        }
    }

    /**
     * Blends [dry] into [processed] for the first [length] samples of [channels]-channel audio,
     * moving [wet] toward the target by one step per frame, so the whole move takes
     * [FADE_SECONDS] at [sampleRate].
     */
    fun blend(dry: FloatArray, processed: FloatArray, length: Int, channels: Int, sampleRate: Int) {
        val ch = channels.coerceAtLeast(1)
        val frames = length / ch
        val step = 1f / (FADE_SECONDS * sampleRate.coerceAtLeast(1)).coerceAtLeast(1f)
        var w = wet
        var i = 0
        for (f in 0 until frames) {
            w = if (w < target) (w + step).coerceAtMost(target) else (w - step).coerceAtLeast(target)
            // Float steps don't add up exactly; land on the end instead of a hair short of it.
            if (abs(target - w) < 0.5f * step) w = target
            for (c in 0 until ch) {
                processed[i] = dry[i] + w * (processed[i] - dry[i])
                i++
            }
        }
        wet = w
    }

    companion object {
        /** Length of the move between processed and unprocessed audio. */
        const val FADE_SECONDS = 0.02f
    }
}
