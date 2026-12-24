package com.madmax.player.engine.processors

import androidx.annotation.OptIn
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.madmax.player.core.dsp.Dynamics
import com.madmax.player.engine.utils.PcmUtils
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.pow

/**
 * An [AudioProcessor] that applies a stereo-linked dynamic range compressor tuned for
 * comfortable late-night listening.
 *
 * Algorithm overview:
 *  1. A stereo frame (L + R) is read together so both channels share one gain value.
 *  2. An envelope follower smooths the peak level (max of |L|, |R|) using fast attack /
 *     slow release coefficients. Deriving gain from the smoothed envelope — not from the
 *     raw sample — prevents the gain from oscillating at audio frequency across every
 *     zero crossing, which would produce near-zero net compression.
 *  3. Above the threshold the gain is reduced by the configured ratio (hard knee, in dB).
 *  4. A makeup gain is applied after compression so quiet passages come up to a
 *     comfortable audible level.
 *  5. A brick-wall clamp at ±1.0 guards against the brief overshoot that happens
 *     during the attack ramp before the envelope has caught up to a new loud transient.
 *     This behaves as a transparent mastering limiter — the transient is caught within
 *     the 7 ms attack window and is essentially inaudible.
 *
 * Settings (Settings > Audio > Compressor, [setParams]); defaults are the old fixed night mode:
 *  - threshold -20 dBFS, ratio 8:1, attack 7 ms, release 350 ms, makeup +9.5 dB
 *  - the ratio works in decibels: above the threshold the level rises 1/ratio dB per dB
 *    ([Dynamics.compressorGain]); attack/release coefficients come from the stream's own
 *    sample rate ([Dynamics.onePole]), not a fixed 48 kHz
 *  - with the defaults a 0 dBFS peak comes out at -20 + 20/8 + 9.5 = -8 dBFS
 *
 * Supports all four PCM encodings via [PcmUtils].
 *
 * @author Hamza417
 */
@OptIn(UnstableApi::class)
class NightModeProcessor : BaseAudioProcessor() {

    @Volatile
    private var isEnabled: Boolean = false

    /** Level above which compression begins, in dBFS (default -20). */
    @Volatile
    private var thresholdDb = Dynamics.DEFAULT_COMP_THRESHOLD_DB.toFloat()

    /** Compression ratio above the threshold (default 8:1). */
    @Volatile
    private var ratio = Dynamics.DEFAULT_COMP_RATIO_TENTHS / 10f

    /** Attack and release times in milliseconds (defaults 7 and 350). */
    @Volatile
    private var attackMs = Dynamics.DEFAULT_COMP_ATTACK_MS.toFloat()

    @Volatile
    private var releaseMs = Dynamics.DEFAULT_COMP_RELEASE_MS.toFloat()

    /** Linear gain applied after compression (default +9.5 dB). */
    @Volatile
    private var makeupGain = 10f.pow(Dynamics.DEFAULT_COMP_MAKEUP_TENTHS_DB / 200f)

    /** Per-sample envelope coefficients, worked out from the stream's sample rate. */
    private var attackCoef = Dynamics.onePole(attackMs, 48_000)
    private var releaseCoef = Dynamics.onePole(releaseMs, 48_000)
    private var coefRate = 0
    private var coefAttackMs = Float.NaN
    private var coefReleaseMs = Float.NaN

    /**
     * Running envelope level shared across calls.
     * Reset to 0 when the processor is re-enabled to avoid stale gain state.
     */
    private var envelope = 0f

    /**
     * Pre-allocated sample buffer for one audio frame.
     * Resized only on format changes, never inside the hot sample loop,
     * preventing GC pressure at 48 000 frames per second.
     */
    private var sampleBuffer = FloatArray(2)

    /**
     * How much of the compressed signal is heard: 0 = untouched, 1 = fully compressed. It
     * glides over [GLIDE_MS] when the switch changes, so turning the compressor on or off never
     * jumps the volume by the makeup gain or clicks. Audio thread only.
     */
    private var mix = 0f

    /** True until the first frame after switching on: the envelope then starts at that level. */
    private var seedEnvelope = true

    /**
     * Enables or disables the compressor. Switching fades in or out over 20 ms, and the level
     * follower starts from the music's current level rather than silence.
     *
     * @param enabled True to activate the compressor, false to bypass.
     */
    fun setNightModeEnabled(enabled: Boolean) {
        if (enabled && !this.isEnabled) seedEnvelope = true
        this.isEnabled = enabled
    }

    /** True while the compressor changes the sound (on, or still fading out). */
    private fun isRunning(): Boolean = isEnabled || mix > 0f

    /**
     * Sets the compressor: [thresholdDb] in dBFS, [ratio] (e.g. 8 for 8:1), [attackMs] and
     * [releaseMs] for the level follower, [makeupDb] added after compression.
     */
    fun setParams(thresholdDb: Float, ratio: Float, attackMs: Float, releaseMs: Float, makeupDb: Float) {
        this.thresholdDb = thresholdDb.coerceIn(-60f, 0f)
        this.ratio = ratio.coerceIn(1f, 50f)
        this.attackMs = attackMs.coerceIn(0.1f, 500f)
        this.releaseMs = releaseMs.coerceIn(1f, 5000f)
        this.makeupGain = 10f.pow(makeupDb.coerceIn(0f, 24f) / 20f)
    }

    /** Recomputes the envelope coefficients when the rate or the times changed. */
    private fun updateCoefficients(rate: Int) {
        val a = attackMs
        val r = releaseMs
        if (rate == coefRate && a == coefAttackMs && r == coefReleaseMs) return
        attackCoef = Dynamics.onePole(a, rate)
        releaseCoef = Dynamics.onePole(r, rate)
        coefRate = rate
        coefAttackMs = a
        coefReleaseMs = r
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // Resize the pre-allocated buffer to match the actual channel count.
        if (sampleBuffer.size != inputAudioFormat.channelCount) {
            sampleBuffer = FloatArray(inputAudioFormat.channelCount)
        }
        return if (PcmUtils.isEncodingSupported(inputAudioFormat.encoding)) {
            inputAudioFormat
        } else {
            AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return

        val buffer = replaceOutputBuffer(remaining)

        if (!isRunning()) {
            buffer.put(inputBuffer)
            buffer.flip()
            return
        }

        val encoding = inputAudioFormat.encoding
        val channelCount = inputAudioFormat.channelCount
        val frameSize = PcmUtils.bytesPerSample(encoding) * channelCount
        beginBlock(inputAudioFormat.sampleRate)

        while (inputBuffer.remaining() >= frameSize) {
            // Read the full frame into the pre-allocated buffer (no allocation per frame).
            for (i in 0 until channelCount) {
                sampleBuffer[i] = PcmUtils.readFloat(inputBuffer, encoding)
            }
            val g = frameGain(sampleBuffer, 0, channelCount)
            for (i in 0 until channelCount) {
                PcmUtils.writeFloat(buffer, (sampleBuffer[i] * g).coerceIn(-1f, 1f), encoding)
            }
        }

        buffer.flip()
    }

    /**
     * The same compressor for the direct outputs (AAudio, Oboe, OpenSL ES, USB DAC), which
     * take interleaved float samples and never pass through [queueInput].
     */
    fun processFloatInPlace(samples: FloatArray, length: Int, channels: Int, sampleRate: Int) {
        if (!isRunning() || channels <= 0 || sampleRate <= 0) return
        beginBlock(sampleRate)
        var i = 0
        val end = minOf(length, samples.size)
        while (i + channels <= end) {
            val g = frameGain(samples, i, channels)
            for (c in i until i + channels) samples[c] = (samples[c] * g).coerceIn(-1f, 1f)
            i += channels
        }
    }

    // Per-block copies of the settings, so one block never mixes old and new values.
    private var blockThreshold = 0f
    private var blockRatio = 1f
    private var blockMakeup = 1f
    private var blockTarget = 0f
    private var mixStep = 1f

    private fun beginBlock(rate: Int) {
        updateCoefficients(rate)
        blockThreshold = thresholdDb
        blockRatio = ratio
        blockMakeup = makeupGain
        blockTarget = if (isEnabled) 1f else 0f
        mixStep = 1f / (rate * GLIDE_MS / 1000f).coerceAtLeast(1f)
    }

    /** Gain for one frame starting at [offset]: compression and makeup, faded by [mix]. */
    private fun frameGain(frame: FloatArray, offset: Int, channels: Int): Float {
        // Stereo-linked peak detection: the loudest channel sets one gain for all channels,
        // so the stereo image does not shift.
        var level = 0f
        for (c in offset until offset + channels) {
            val a = abs(frame[c])
            if (a > level) level = a
        }
        if (seedEnvelope) {
            envelope = level
            seedEnvelope = false
        }
        // Envelope follower — attack when rising, release when falling. The gain comes from
        // the smoothed envelope, not the raw sample, so it doesn't wobble at audio frequency.
        envelope += (if (level > envelope) attackCoef else releaseCoef) * (level - envelope)
        mix = if (mix < blockTarget) minOf(blockTarget, mix + mixStep) else maxOf(blockTarget, mix - mixStep)
        val full = Dynamics.compressorGain(envelope, blockThreshold, blockRatio) * blockMakeup
        return 1f + (full - 1f) * mix
    }

    private companion object {
        const val GLIDE_MS = 20f
    }
}
