package com.madmax.player.engine.audio

import kotlin.math.abs
import kotlin.math.min

/**
 * Applies one source's ReplayGain in the mixer, on the audio thread.
 *
 * - The first audio after a flush plays at its gain straight away.
 * - Any later change (the next gapless track, or a gain that was looked up late) ramps over
 *   [RAMP_MS] instead of jumping, so it never clicks.
 * - Clip guard: when a track is boosted and has no peak tag ([TrackGain.clipGuard]), a block
 *   that would pass full scale lowers the gain for the rest of that track, so that peak lands just
 *   under full scale. The peak is measured before the gain, so the cut is exact; the first block
 *   of a track starts at the safe gain, a later one ramps there within [CLIP_RAMP_MS].
 *
 * No allocation; not thread-safe.
 */
class ReplayGainRamp {

    private var current = 1f
    private var target = 1f
    private var step = 0f
    private var remaining = 0
    private var snap = true

    private var track = Int.MIN_VALUE
    private var cap = Float.MAX_VALUE
    private var lastGain = 1f
    private var lastClipGuard = false

    /** Gain applied to the last frame, for tests and Audio Info. */
    val currentGain: Float get() = current

    /** The next block plays at its gain at once (after a flush or a bypass). */
    fun reset() {
        snap = true
        remaining = 0
    }

    /**
     * Multiplies [frames] frames of [buf], starting at sample [offset], by the gain of track
     * [trackId], which is [gain] unless the clip guard lowered it.
     */
    fun process(buf: FloatArray, offset: Int, frames: Int, channels: Int, rate: Int,
                gain: Float, clipGuard: Boolean, trackId: Int) {
        if (trackId != track) {
            track = trackId
            cap = Float.MAX_VALUE
        }
        lastGain = gain
        lastClipGuard = clipGuard
        var rampMs = RAMP_MS
        if (clipGuard && gain > 1f && frames > 0) {
            val peakIn = peakOf(buf, offset, frames, channels)
            if (peakIn * min(gain, cap) > 1f) {
                cap = CLIP_MARGIN / peakIn
                rampMs = CLIP_RAMP_MS
            }
        }
        retarget(min(gain, cap), rate, rampMs)
        apply(buf, offset, frames, channels)
    }

    /** Same as [process] with the gain of the last block: for audio that belongs to it (a resampler tail). */
    fun processHeld(buf: FloatArray, offset: Int, frames: Int, channels: Int, rate: Int) =
        process(buf, offset, frames, channels, rate, lastGain, lastClipGuard, track)

    private fun retarget(desired: Float, rate: Int, ms: Int) {
        if (snap) {
            snap = false
            current = desired
            target = desired
            remaining = 0
            return
        }
        if (desired == target) return
        target = desired
        val n = (rate.toLong() * ms / 1000).toInt().coerceAtLeast(1)
        remaining = n
        step = (target - current) / n
    }

    private fun apply(buf: FloatArray, offset: Int, frames: Int, channels: Int) {
        var i = offset
        var f = 0
        if (remaining == 0 && current == 1f) return
        while (f < frames && remaining > 0) {
            current += step
            if (--remaining == 0) current = target
            for (c in 0 until channels) buf[i + c] *= current
            i += channels
            f++
        }
        if (f < frames) {
            val g = current
            val end = offset + frames * channels
            if (g != 1f) while (i < end) buf[i++] *= g
        }
    }

    private fun peakOf(buf: FloatArray, offset: Int, frames: Int, channels: Int): Float {
        var peak = 0f
        for (i in offset until offset + frames * channels) {
            val a = abs(buf[i])
            if (a > peak) peak = a
        }
        return peak
    }

    companion object {
        const val RAMP_MS = 20
        const val CLIP_RAMP_MS = 5
        private const val CLIP_MARGIN = 0.999f
    }
}
