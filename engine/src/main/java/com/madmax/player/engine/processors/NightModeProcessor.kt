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
     * Enables or disables the compressor.
     * Resets the envelope follower state so compression starts cleanly
     * each time the mode is switched on.
     *
     * @param enabled True to activate the compressor, false to bypass.
     */
    fun setNightModeEnabled(enabled: Boolean) {
        if (enabled && !this.isEnabled) {
            envelope = 0f
        }
        this.isEnabled = enabled
    }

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

        if (!isEnabled) {
            buffer.put(inputBuffer)
            buffer.flip()
            return
        }

        val encoding = inputAudioFormat.encoding
        val channelCount = inputAudioFormat.channelCount
        updateCoefficients(inputAudioFormat.sampleRate)
        val threshold = thresholdDb
        val ratio = ratio
        val makeupGain = makeupGain
        val frameSize = PcmUtils.bytesPerSample(encoding) * channelCount

        while (inputBuffer.remaining() >= frameSize) {
            // Read the full frame into the pre-allocated buffer (no allocation per frame).
            for (i in 0 until channelCount) {
                sampleBuffer[i] = PcmUtils.readFloat(inputBuffer, encoding)
            }

            // Stereo-linked peak detection: use the loudest channel so both channels
            // always receive the same gain and the stereo image is not shifted.
            var inputLevel = 0f
            for (i in 0 until channelCount) {
                val a = abs(sampleBuffer[i])
                if (a > inputLevel) inputLevel = a
            }

            // Envelope follower — fast attack, slow release.
            envelope = if (inputLevel > envelope) {
                envelope + attackCoef * (inputLevel - envelope)
            } else {
                envelope + releaseCoef * (inputLevel - envelope)
            }

            // Gain from the smoothed envelope, not the raw sample.
            val gain = Dynamics.compressorGain(envelope, threshold, ratio)

            val totalGain = gain * makeupGain

            // Write every channel with the same gain.
            // coerceIn(-1f, 1f) acts as a brick-wall limiter for the brief
            // transient overshoot that occurs during the initial attack ramp.
            for (i in 0 until channelCount) {
                PcmUtils.writeFloat(buffer, (sampleBuffer[i] * totalGain).coerceIn(-1f, 1f), encoding)
            }
        }

        buffer.flip()
    }
}