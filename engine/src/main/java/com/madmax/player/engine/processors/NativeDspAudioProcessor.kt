package com.madmax.player.engine.processors

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import com.madmax.player.core.audioinfo.LiveLevels
import com.madmax.player.core.dsp.Dither
import com.madmax.player.core.dsp.DirtyBits
import com.madmax.player.core.dsp.Dynamics
import com.madmax.player.core.dsp.MusicalBalance
import com.madmax.player.engine.audio.DspBypassFade
import com.madmax.player.engine.utils.PcmUtils
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow

/**
 * A unified [AudioProcessor] that delegates the entire DSP chain — 10-band peaking EQ,
 * bass low-shelf, treble high-shelf, stereo widening (M/S), balance, and
 * tape-style saturation — to the native [DspProcessor] via a single JNI hot-path call.
 *
 * This processor consolidates six formerly separate Kotlin AudioProcessor slots (10-band EQ,
 * bass shelf, treble shelf, stereo widening, balance, and tape saturation) into a single
 * chain executed entirely inside the ARM NEON C++ engine — removing all per-effect
 * ByteBuffer allocation and JNI round-trip overhead from the audio hot path.
 *
 * The native engine also accumulates a per-frame mono downmix and, once the ring buffer
 * fills, applies the pre-computed Hann window, runs the PFFFT forward transform, and
 * stores per-band RMS magnitudes in the shared [FFTContext] so that the downstream
 * [VisualizerProcessor] always reflects the fully processed signal.
 *
 * Pre-amplification is applied on the Kotlin side before the native call as a simple
 * linear multiply, keeping the JNI interface lean. All other DSP parameters are stored
 * as Kotlin-side fields so that setter calls made before the first [configure] invocation
 * are remembered and applied atomically when the native context is (re)created.
 *
 * Hot-path allocation strategy: a single [workBuf] [FloatArray] is pre-allocated once
 * per audio format change and reused on every subsequent [queueInput] call. The only
 * reallocation is triggered when the chunk size changes — which is rare in practice.
 *
 * Supported encodings: PCM_16BIT, PCM_24BIT, PCM_32BIT, PCM_FLOAT.
 *
 * @param visualizerProcessor The [VisualizerProcessor] whose native [FFTContext] handle
 *                            is shared with the underlying [DspProcessor] so that the
 *                            spectrum display reflects the post-EQ, post-effects signal.
 *
 * @author Hamza417
 */
@OptIn(UnstableApi::class)
class NativeDspAudioProcessor(
        private val visualizerProcessor: VisualizerProcessor
) : AudioProcessor {

    private var inputFormat: AudioProcessor.AudioFormat = AudioProcessor.AudioFormat.NOT_SET
    private var active = false
    private var inputEnded = false
    private var outputBuffer: ByteBuffer = AudioProcessor.EMPTY_BUFFER

    private var dspProcessor: DspProcessor? = null

    /**
     * Reusable float work buffer for converting PCM to/from the [FloatArray] expected by
     * [DspProcessor.processAudio]. Only reallocated when the audio chunk size changes.
     */
    private var workBuf = FloatArray(0)

    /**
     * Linear pre-amplifier gain applied to every sample before the native DSP chain.
     * Default 1.0 = unity (0 dB). Updated by [setPreamp].
     */
    @Volatile
    private var preampLinearGain: Float = 1f

    /**
     * When set to `true`, [queueInput] becomes a transparent passthrough — the buffer is
     * returned from [getOutput] unchanged and no DSP is applied. This lets [MadMaxAudioSink]
     * own the DSP execution when USB or AAudio is the active output, while still keeping this
     * processor in [DefaultAudioSink]'s chain so the AudioTrack fallback path is unaffected.
     *
     * [MadMaxAudioSink] sets this flag at the top of each [handleBuffer] call based on
     * which output is currently live, so the correct path is always used for every buffer
     * without any race conditions.
     */
    @Volatile
    var isBypassedForDirectOutput: Boolean = false

    /**
     * Set by the output policy while a bit-perfect stream is open. The whole DSP chain
     * (EQ, tone, effects, pre-amp) becomes a passthrough on every path, because any change
     * to the samples would break bit-perfect playback.
     */
    @Volatile
    var isBypassedForBitPerfect: Boolean = false

    /**
     * The user's global DSP bypass: preamp, EQ, tone, every effect, Night Mode, karaoke and the
     * limiter all stop, with a 20 ms blend either way. Volume, fades, ReplayGain, resampling,
     * speed and the final clip guard keep working. Unlike [isBypassedForBitPerfect] this does
     * not ask for a bit-perfect stream.
     */
    @Volatile
    var isGlobalBypass: Boolean = false

    private val bypassFade = DspBypassFade()
    private var dryBuf = FloatArray(MIN_DRY_SAMPLES)
    private var blockActive = false
    private var blockBegun = false
    private var blockBlends = false

    @Volatile
    var eqEnabled: Boolean = true
        set(value) {
            field = value
            markDirty(DIRTY_EQ)
        }

    /**
     * Per-band gain snapshot in dB, used to re-apply settings when the native context is
     * recreated after an audio-format change.
     */
    private var bandGains: FloatArray = FloatArray(BAND_COUNT)

    /** Bass low-shelf gain in dB, mirrored to the native engine on each update. */
    @Volatile
    private var bassDb: Float = 0f

    /** Treble high-shelf gain in dB, mirrored to the native engine on each update. */
    @Volatile
    private var trebleDb: Float = 0f

    /** Bass shelf corner frequency in Hz (90 Hz Poweramp-style unless the user picked another). */
    @Volatile
    private var bassFreqHz: Float = 90f
    private var bassQ: Float = 0.7071f
    private var trebleQ: Float = 0.7071f

    /** Treble shelf corner frequency in Hz (10 kHz Poweramp-style unless the user picked another). */
    @Volatile
    private var trebleFreqHz: Float = 10000f

    /** Stereo width value in [0.0, 2.0], mirrored to the native engine on each update. */
    @Volatile
    private var stereoWidth: Float = 1f

    /** Pan value in [-1.0, 1.0], mirrored to the native engine on each update. */
    @Volatile
    private var pan: Float = 0f

    /** Saturation drive in [0.0, 4.0], mirrored to the native engine on each update. */
    @Volatile
    private var saturationDrive: Float = 0f

    /** Reverb wet/dry mix in [0.0, 1.0]; 0 = bypassed. */
    @Volatile
    private var reverbMix: Float = 0f

    /** Reverb decay time parameter in [0.0, 1.0]; 0 = very short, 1 = very long. */
    @Volatile
    private var reverbDecay: Float = 0.5f

    /**
     * High-frequency damping for the reverb tail, independent of [reverbDecay].
     * 0.0 = brightest tail (minimal absorption); 1.0 = darkest tail (heavy damping).
     */
    @Volatile
    private var reverbDamp: Float = 0.3f

    /** Room size parameter in [0.0, 1.0]; 0 = small room, 1 = large hall. */
    @Volatile
    private var reverbSize: Float = 0.5f

    /**
     * The parametric EQ bands (gains, centre frequencies in Hz, Q, filter types), kept to re-push
     * after the native context is recreated. One object swapped as a whole: the audio thread
     * reads it while the UI thread may replace it, and four separate arrays could be seen half
     * old and half new (different lengths). Empty in graphic EQ mode.
     */
    private class PeqSet(val gains: FloatArray, val freqs: FloatArray, val qValues: FloatArray, val types: IntArray) {
        val isEmpty get() = gains.isEmpty()

        companion object {
            val EMPTY = PeqSet(FloatArray(0), FloatArray(0), FloatArray(0), IntArray(0))
        }
    }

    @Volatile
    private var peq: PeqSet = PeqSet.EMPTY

    /**
     * Settings changed by the UI thread and not yet sent to the native engine (DIRTY_* bits).
     * Native setters run only on the audio thread ([syncUserParams]), so the native context is
     * never written from two threads and never used by the UI thread after the audio thread
     * has released it on a format change (roadmap R4).
     */
    private val dirtyParams = DirtyBits()

    /** Sets [bit] after the fields it covers were written; the audio thread picks it up next block. */
    private fun markDirty(bit: Int) = dirtyParams.mark(bit)

    /** The UI asked for meter values; the audio thread reads them after its next block. */
    @Volatile
    private var meterRequested = false

    /** Two meter buffers the audio thread fills in turn; [meterSnapshot] is the last one filled. */
    private val meterBuffers = arrayOf(FloatArray(5), FloatArray(5))
    private var meterNext = 0

    @Volatile
    private var meterSnapshot: FloatArray? = null

    /**
     * Hardware audio output latency in milliseconds last reported by the service layer.
     *
     * Stored here so that [pushAllParameters] can re-apply the correct delay when a new
     * native [DspProcessor] context is created after a sample-rate change. The conversion
     * from milliseconds to samples is done inside [DspProcessor.setOutputLatency] using
     * the current sample rate, so this field only needs to store the raw millisecond value.
     *
     * Default 0 = no pre-delay (immediate visualizer response).
     */
    @Volatile
    private var outputLatencyMs: Int = 0

    /** Headphone crossfeed switch and strength in [0, 1]. */
    @Volatile
    private var crossfeedEnabled: Boolean = false

    @Volatile
    private var crossfeedLevel: Float = 0.6f

    /** When true, stereo audio is summed to mono at the end of the chain. */
    @Volatile
    private var monoOutput: Boolean = false

    /** When true, the output peak limiter runs so boosts never clip. */
    @Volatile
    private var limiterEnabled: Boolean = false

    /** Limiter ceiling in dBFS. */
    @Volatile
    private var limiterCeilingDb: Float = -0.3f

    /** Limiter release in milliseconds. */
    @Volatile
    private var limiterReleaseMs: Float = Dynamics.DEFAULT_LIMITER_RELEASE_MS.toFloat()

    /** When true, left and right are swapped. */
    @Volatile
    private var channelSwap: Boolean = false

    /**
     * When true, TPDF dither is added before the audio is converted to 16-bit or 24-bit
     * integer PCM. It has no effect on float output, which keeps full precision.
     */
    @Volatile
    private var ditherEnabled: Boolean = false

    /** Dither type, one of `Dither.TYPE_*`; see [setDitherType]. */
    @Volatile
    private var ditherType: Int = Dither.DEFAULT_TYPE

    /** Dither type last sent to the native engine; -1 forces the next call through. */
    private var appliedDitherType: Int = -1

    /**
     * Crossfeed, mono and limiter values last sent to the native engine. The setters only
     * store the new values; [syncOutputStages] sends them at the start of the next block on
     * the audio thread, so a change never lands in the middle of one.
     */
    private var appliedCrossfeedEnabled = false
    private var appliedCrossfeedLevel = Float.NaN
    private var appliedMonoOutput = false
    private var appliedChannelSwap = false
    private var appliedLimiterReleaseMs = Float.NaN
    private var appliedLimiterEnabled = false
    private var appliedLimiterCeilingDb = Float.NaN

    /** Sound effects (see [setBassEnhance], [setLoudness], [setClarity], [setSpatial], [setLeveler]). */
    @Volatile
    private var bassEnhanceEnabled: Boolean = false

    @Volatile
    private var bassEnhanceAmount: Float = 0.5f

    @Volatile
    private var bassEnhanceCutoffHz: Float = 100f

    @Volatile
    private var loudnessEnabled: Boolean = false

    @Volatile
    private var loudnessLevel: Float = 60f

    @Volatile
    private var clarityEnabled: Boolean = false

    @Volatile
    private var clarityAmount: Float = 0.4f

    @Volatile
    private var spatialEnabled: Boolean = false

    @Volatile
    private var spatialAmount: Float = 0.5f

    @Volatile
    private var spatialRoomSize: Float = 0.4f

    @Volatile
    private var mbBeatDb: Float = 0f

    @Volatile
    private var mbBassDb: Float = 0f

    @Volatile
    private var mbHarmonyDb: Float = 0f

    @Volatile
    private var mbMelodyDb: Float = 0f

    @Volatile
    private var levelerEnabled: Boolean = false

    @Volatile
    private var levelerAmount: Float = 0.5f

    @Volatile
    private var levelerTargetDb: Float = -18f

    /** Dither bit depth last sent to the native engine; -1 forces the next call to resend it. */
    @Volatile
    private var appliedDitherBits: Int = -1

    /**
     * Returns the [AudioProcessor.AudioFormat] that this processor is currently configured for.
     *
     * Returns [AudioProcessor.AudioFormat.NOT_SET] when the processor has not yet received a
     * valid audio format (i.e., before [configure] is called or after [reset]).
     * Used by [AudioPipelineManager] to populate the DSP section of [AudioPipelineSnapshot].
     */
    val currentInputFormat: AudioProcessor.AudioFormat
        get() = inputFormat

    /**
     * Returns the current stereo width value in the range [0.0, 2.0].
     *
     * 0.0 = full mono, 1.0 = natural stereo passthrough, 2.0 = maximum widening.
     * Exposed so [AudioPipelineManager] can convert it to a percentage for the snapshot.
     */
    val currentStereoWidth: Float
        get() = stereoWidth

    /**
     * Configures the processor for [inputAudioFormat]. A new [DspProcessor] native context
     * is created (or reconfigured) on every format change; all stored parameters are
     * re-applied atomically so effect settings survive decoder switches and Hi-Res toggles.
     *
     * Activation requires one of the four PCM encodings supported by [PcmUtils].
     * Any other format (e.g., compressed audio) returns [AudioProcessor.AudioFormat.NOT_SET]
     * to signal Media3 to bypass this processor entirely.
     *
     * @param inputAudioFormat The audio format provided by the upstream pipeline.
     * @return The (unchanged) output format when active; [AudioProcessor.AudioFormat.NOT_SET] otherwise.
     */
    override fun configure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        active = PcmUtils.isEncodingSupported(inputAudioFormat.encoding)

        if (!active) {
            inputFormat = AudioProcessor.AudioFormat.NOT_SET
            releaseNativeContext()
            return AudioProcessor.AudioFormat.NOT_SET
        }

        val formatChanged = inputAudioFormat.sampleRate != inputFormat.sampleRate ||
                inputAudioFormat.channelCount != inputFormat.channelCount

        inputFormat = inputAudioFormat

        val createdEngine = dspProcessor == null || formatChanged
        if (createdEngine) {
            releaseNativeContext()
            val newDsp = DspProcessor(
                    visualizerProcessor,
                    inputAudioFormat.sampleRate,
                    inputAudioFormat.channelCount
            )
            dspProcessor = if (newDsp.isReady) newDsp else null
        } else {
            /**
             * The native engine reconfigures its biquad filter delay states during this call,
             * which can silently wipe the gain coefficients back to flat defaults depending on
             * the native implementation. We always re-push all parameters afterwards so the
             * user's saved settings survive any pipeline reconfiguration without requiring them
             * to touch a knob to "reload" the effects.
             */
            dspProcessor?.configure(inputAudioFormat.sampleRate, inputAudioFormat.channelCount)
        }

        /**
         * Always push all stored parameters to the native engine after any configure path.
         * This covers three cases:
         *  1. Fresh DspProcessor created — native context starts at flat defaults.
         *  2. Same-format reconfigure (else branch) — nativeDspConfigure may reset coefficients.
         *  3. Multiple renderers sharing this processor (e.g., FFmpeg + native codec with
         *     EXTENSION_RENDERER_MODE_PREFER) — the second renderer's configure() used to
         *     leave the DSP in an un-initialized state until the user adjusted a control.
         */
        pushAllParameters()
        // A new engine starts crossfeed, mono and swap off; without this they would fade in
        // over the first 20 ms after every sample-rate change. (A same-format reconfigure
        // already starts them at their targets in nativeDspConfigure.)
        if (createdEngine) dspProcessor?.snapOutputStages()

        return inputAudioFormat
    }

    override fun isActive(): Boolean = active

    /**
     * Converts the incoming PCM chunk to a [FloatArray], optionally applies pre-amp, runs the
     * full native DSP chain in-place via [DspProcessor.processAudio], then re-encodes back to the
     * original PCM format.
     *
     * Float32 guarantee — every encoding is widened to 32-bit float BEFORE entering [workBuf]
     * and the native DSP chain. No 16-bit (or any integer) arithmetic is performed inside the
     * processing loop:
     *  - [C.ENCODING_PCM_16BIT]: [PcmUtils.readFloat] widens Short → Float via `/ 32768f` before
     *    the value lands in [workBuf]; the Short is never written back until [PcmUtils.writeFloat]
     *    at the very end.
     *  - [C.ENCODING_PCM_24BIT]: three raw bytes are assembled into an Int then divided by
     *    `8388608f` (Float) — the intermediate Int is only used for bit-shifting, not DSP.
     *  - [C.ENCODING_PCM_32BIT]: raw Int → Float via `/ 2.1474836E9f`; same pattern.
     *  - [C.ENCODING_PCM_FLOAT]: samples are bulk-copied as Float32 with no conversion.
     * All NEON SIMD stages inside [DspProcessor] operate on `float32x2_t` / `float32x4_t`
     * vectors — confirmed by inspection of [dsp-engine.cpp].
     *
     * For [C.ENCODING_PCM_FLOAT] with unity preamp, the [ByteBuffer] is read as a [FloatBuffer]
     * view directly into [workBuf] — the fastest possible path with zero per-sample overhead.
     *
     * @param inputBuffer Raw PCM data from the upstream processor; position is advanced by
     *                    exactly [ByteBuffer.remaining] bytes on return.
     */
    override fun queueInput(inputBuffer: ByteBuffer) {
        /**
         * When [MadMaxAudioSink] is driving a USB DAC or AAudio stream, it processes
         * the audio itself via [processInPlace] and only uses [DefaultAudioSink] as a
         * silent timekeeper. In that scenario we turn this into a transparent passthrough
         * so [DefaultAudioSink]'s chain doesn't process (and waste CPU on) the same
         * audio that the intercept branch already processed.
         */
        if (!active || isBypassedForDirectOutput || isBypassedForBitPerfect ||
                (isGlobalBypass && bypassFade.wet <= 0f)) {
            outputBuffer = inputBuffer
            return
        }

        val dsp = dspProcessor
        if (dsp == null || !dsp.isReady) {
            outputBuffer = inputBuffer
            return
        }

        val encoding = inputFormat.encoding
        val bps = PcmUtils.bytesPerSample(encoding)
        val remaining = inputBuffer.remaining()
        val numSamples = remaining / bps

        if (numSamples == 0) {
            outputBuffer = inputBuffer
            return
        }

        /** Resize the work buffer only when the chunk size changes (rare outside of warmup). */
        if (workBuf.size != numSamples) {
            workBuf = FloatArray(numSamples)
        }

        val preamp = preampLinearGain

        /**
         * Input stage: all PCM encodings are converted to 32-bit float here.
         * After this block [workBuf] contains only Float32 values in the range
         * approximately [-1.0, 1.0] (float PCM may legally exceed this range with headroom).
         * No integer arithmetic crosses into the DSP path below.
         *
         * Fast path: for float PCM + unity gain (the common Hi-Res / DSP bypass case),
         * the [ByteBuffer] is bulk-read via [asFloatBuffer] — no per-sample loop needed.
         * The `preamp == 1f` check is exact because [preampLinearGain] is set to
         * `10f.pow(0f / 20f)` = `1.0f` exactly under IEEE 754 when the dB value is 0.
         */
        if (encoding == C.ENCODING_PCM_FLOAT) {
            inputBuffer.asFloatBuffer().get(workBuf)
            inputBuffer.position(inputBuffer.limit())
        } else {
            /**
             * General path: [PcmUtils.readFloat] always returns a 32-bit float.
             * The incoming Short / Int is widened to Float inside [readFloat] before
             * any arithmetic — it is never stored back as an integer.
             */
            for (i in 0 until numSamples) {
                workBuf[i] = PcmUtils.readFloat(inputBuffer, encoding)
            }
        }
        // Global DSP bypass: decide the block and keep a dry copy if it is fading.
        val processBlock = beginBlock(dsp, workBuf, numSamples)
        if (processBlock && preamp != 1f) {
            for (i in 0 until numSamples) workBuf[i] *= preamp
        }

        /**
         * DSP stage: entirely float32 — [workBuf] (FloatArray) is processed in-place by
         * the NEON-accelerated native engine. All biquad states, gain coefficients, and
         * intermediate SIMD vectors are 32-bit throughout (see [dsp-engine.cpp]).
         */
        syncUserParams(dsp)
        syncOutputStages(dsp, force = false)
        if (appliedDitherType != ditherType) {
            dsp.setDitherType(ditherType)
            appliedDitherType = ditherType
        }
        applyDitherBits(dsp, if (ditherEnabled) ditherBitsFor(encoding) else 0)
        if (processBlock) {
            dsp.processAudio(workBuf, numSamples, DspProcessor.STAGE_ALL)
            serviceMeters(dsp)
            if (blockBlends) {
                bypassFade.blend(dryBuf, workBuf, numSamples, inputFormat.channelCount.coerceAtLeast(1),
                        if (inputFormat.sampleRate > 0) inputFormat.sampleRate else DEFAULT_RATE)
            }
            blockActive = false
        }
        blockBegun = false
        publishLevels(workBuf, inputFormat.channelCount, workBuf.size)

        /**
         * Output stage: float32 values in [workBuf] are scaled and packed back into the
         * target integer encoding only here — integers never appear earlier in the chain.
         */
        val buf = acquireOutputBuffer(remaining)

        if (encoding == C.ENCODING_PCM_FLOAT) {
            buf.asFloatBuffer().put(workBuf)
            buf.position(remaining)
        } else {
            for (i in 0 until numSamples) {
                PcmUtils.writeFloat(buf, workBuf[i], encoding)
            }
        }

        buf.flip()
        outputBuffer = buf
    }

    override fun queueEndOfStream() {
        inputEnded = true
    }

    override fun getOutput(): ByteBuffer {
        val out = outputBuffer
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        return out
    }

    override fun isEnded(): Boolean = inputEnded && outputBuffer === AudioProcessor.EMPTY_BUFFER

    @Suppress("OVERRIDE_DEPRECATION")
    override fun flush() {
        outputBuffer = AudioProcessor.EMPTY_BUFFER
        inputEnded = false

        /**
         * Re-push all DSP parameters on every flush. ExoPlayer calls flush() after configure()
         * and also on seeks and pipeline restarts — in all of those cases the native biquad
         * delay lines are cleared, and depending on the native implementation the gain
         * coefficients can drift back to flat defaults as well. Pushing here guarantees the
         * user's saved EQ, bass, treble, and all other effects are always live from the very
         * first audio frame after any pipeline event, not just after a manual knob touch.
         *
         * If DspProcessor creation failed during configure() (e.g., because VisualizerProcessor
         * was not yet configured when the chain fired in order), we also retry creation here.
         * flush() is always called AFTER configure() on the full chain, so by this point the
         * visualizer has finished its own configure() pass and its FFT handle is valid.
         */
        if (active && inputFormat != AudioProcessor.AudioFormat.NOT_SET) {
            if (dspProcessor == null) {
                val retryDsp = DspProcessor(
                        visualizerProcessor,
                        inputFormat.sampleRate,
                        inputFormat.channelCount
                )
                if (retryDsp.isReady) {
                    dspProcessor = retryDsp
                }
            }
            pushAllParameters()
        }
    }

    override fun reset() {
        @Suppress("DEPRECATION")
        flush()
        active = false
        inputFormat = AudioProcessor.AudioFormat.NOT_SET
        workBuf = FloatArray(0)
        releaseNativeContext()
    }

    /**
     * Processes a float array in-place using the full native DSP chain (EQ, bass, treble,
     * stereo widening, balance, saturation, reverb) plus pre-amplification.
     *
     * This is the direct-output hot path called by [MadMaxAudioSink] when USB or AAudio
     * is active. Because [isBypassedForDirectOutput] makes [queueInput] a passthrough in
     * that mode, the same [DspProcessor] context is used exclusively by this call — there
     * is no risk of processing the same audio twice.
     *
     * The native engine also updates the shared [FFTContext] on every call, so the
     * spectrum visualizer keeps working even when [DefaultAudioSink]'s chain is bypassed.
     *
     * @param samples Interleaved stereo (or mono) float PCM samples, modified in-place.
     *                The array must contain exactly the frame count × channel count samples.
     */
    fun processInPlace(samples: FloatArray) {
        processInPlace(samples, samples.size)
    }

    /**
     * Same as [processInPlace] but only treats the first [length] elements of [samples] as audio.
     * The native engine works on the caller's array directly (no copy, no allocation), whatever
     * its size. [stages] is [DspProcessor.STAGE_ALL], or [DspProcessor.STAGE_MAIN] and then
     * [DspProcessor.STAGE_FINISH] with the Night Mode compressor in between, so the compressor
     * runs before the limiter. While the global DSP bypass is on nothing is processed; switching
     * it blends between the two over 20 ms (see [DspBypassFade]).
     *
     * @param samples  Buffer that holds the audio data (may be larger than [length]).
     * @param length   Number of valid samples at the start of [samples].
     */
    fun processInPlace(
            samples: FloatArray,
            length: Int,
            channels: Int = inputFormat.channelCount,
            stages: Int = DspProcessor.STAGE_ALL,
            sampleRate: Int = inputFormat.sampleRate
    ) {
        if (stages and DspProcessor.STAGE_MAIN != 0) {
            if (!blockBegun && !startBlock(samples, length, channels)) return
            val dsp = dspProcessor
            if (dsp != null) {
                val preamp = preampLinearGain
                syncUserParams(dsp)
                syncOutputStages(dsp, force = false)
                // Every output route takes float samples (the AudioTrack one included), so dither
                // at a fixed 16 or 24 bits would only add noise here.
                applyDitherBits(dsp, 0)
                if (preamp != 1f) {
                    for (i in 0 until length) samples[i] *= preamp
                }
                dsp.processAudio(samples, length, DspProcessor.STAGE_MAIN)
            }
        }
        if (stages and DspProcessor.STAGE_FINISH != 0) {
            if (!blockActive) {
                blockBegun = false
                return
            }
            dspProcessor?.let {
                it.processAudio(samples, length, DspProcessor.STAGE_FINISH)
                serviceMeters(it)
            }
            if (blockBlends) {
                bypassFade.blend(dryBuf, samples, length, channels.coerceAtLeast(1),
                        if (sampleRate > 0) sampleRate else DEFAULT_RATE)
            }
            publishLevels(samples, channels, length)
            blockActive = false
            blockBegun = false
        }
    }

    /**
     * Starts a block on the direct outputs: decides whether the user's processing applies to it
     * (false while bit-perfect, or once the global DSP bypass has fully taken over) and, while
     * the bypass is fading, keeps the dry copy the fade blends with. The sink calls it before
     * karaoke, so karaoke and Night Mode fade with the DSP. [processInPlace] calls it itself
     * when the sink didn't.
     */
    fun startBlock(samples: FloatArray, length: Int, channels: Int = inputFormat.channelCount): Boolean {
        blockBegun = false
        blockActive = false
        if (isBypassedForBitPerfect || length <= 0) return false
        if (!beginBlock(dspProcessor, samples, length)) {
            // Bypassed: the live meter still shows what goes out.
            publishLevels(samples, channels, length)
            return false
        }
        blockBegun = true
        return true
    }

    /** Decides the block's bypass state; keeps a dry copy while fading. False: skip the DSP. */
    private fun beginBlock(dsp: DspProcessor?, samples: FloatArray, length: Int): Boolean {
        when (bypassFade.begin(isGlobalBypass)) {
            DspBypassFade.Block.SKIP -> {
                blockActive = false
                return false
            }
            DspBypassFade.Block.PROCESS -> blockBlends = false
            DspBypassFade.Block.START -> {
                dsp?.resetState()
                keepDry(samples, length)
                blockBlends = true
            }
            DspBypassFade.Block.FADE -> {
                keepDry(samples, length)
                blockBlends = true
            }
        }
        blockActive = true
        return true
    }

    private fun keepDry(samples: FloatArray, length: Int) {
        // Grows only when a bigger block than any before arrives; steady state allocates nothing.
        if (dryBuf.size < length) dryBuf = FloatArray(maxOf(length, MIN_DRY_SAMPLES))
        System.arraycopy(samples, 0, dryBuf, 0, length)
    }

    /**
     * Sets the pre-amplifier gain and recomputes the internal linear scale factor.
     *
     * @param db Gain in dB, clamped to [-15, +15]. 0 dB = unity (no change).
     */
    fun setPreamp(db: Float) {
        val clamped = db.coerceIn(-15f, 15f)
        preampLinearGain = 10f.pow(clamped / 20f)
    }

    /**
     * Sets all 10 EQ band gains together with the bass and treble shelf gains, then
     * pushes the combined update to the native engine in a single JNI call.
     *
     * @param gains   10-element [FloatArray] of dB gains, one per ISO band.
     * @param bassDb  Bass low-shelf gain in dB.
     * @param trebleDb Treble high-shelf gain in dB.
     */
    fun setEqBands(gains: FloatArray, bassDb: Float = this.bassDb, trebleDb: Float = this.trebleDb) {
        clearPeqBands()
        bandGains = gains.copyOf()
        this.bassDb = bassDb
        this.trebleDb = trebleDb
        markDirty(DIRTY_EQ)
    }

    /**
     * Updates a single EQ band gain and pushes the full band state to the native engine.
     * Bass and treble gains are preserved from their last-set values.
     *
     * @param band   Zero-based band index in [0, 9] (31 Hz → 16 kHz).
     * @param gainDb Gain in dB clamped to [-15, +15].
     */
    fun setBandGain(band: Int, gainDb: Float) {
        if (band !in 0 until BAND_COUNT) return
        clearPeqBands()
        bandGains[band] = gainDb.coerceIn(-15f, 15f)
        markDirty(DIRTY_EQ)
    }

    /**
     * Returns the current gain for [band] in dB.
     *
     * @param band Zero-based band index in [0, 9].
     */
    fun getBandGain(band: Int): Float = if (band in 0 until BAND_COUNT) bandGains[band] else 0f

    /** Returns a copy of all 10 band gains in dB. */
    fun getAllBandGains(): FloatArray = bandGains.copyOf()

    /**
     * Resets all 10 EQ bands to 0 dB without touching the bass or treble shelf gains.
     */
    fun resetEqBands() {
        clearPeqBands()
        bandGains = FloatArray(BAND_COUNT)
        markDirty(DIRTY_EQ)
    }

    /**
     * Sets the bass low-shelf gain. Internally passes the full band state so the
     * native engine always has a consistent coefficient set.
     *
     * @param db Gain in dB, clamped to [-12, +12].
     */
    fun setBassDb(db: Float) {
        bassDb = db.coerceIn(-12f, 12f)
        markDirty(DIRTY_EQ)
    }

    /**
     * Pushes a parametric EQ configuration to the native engine, overriding the current
     * fixed-frequency 10-band state. Each band can have its own center frequency and Q,
     * giving the user full control over the filter shape — ideal for surgical corrections
     * that the fixed graphic bands can't target precisely.
     *
     * Calling this while in graphic mode is safe but won't take audible effect until
     * [eqEnabled] is true and the DSP engine applies the bands.
     *
     * @param gains    Per-band gain in dB.
     * @param freqs    Per-band center frequency in Hz.
     * @param qValues  Per-band Q factor.
     */
    fun setPeqBands(gains: FloatArray, freqs: FloatArray, qValues: FloatArray, types: IntArray) {
        peq = PeqSet(gains.copyOf(), freqs.copyOf(), qValues.copyOf(), types.copyOf())
        markDirty(DIRTY_EQ)
    }

    private fun clearPeqBands() {
        if (!peq.isEmpty) peq = PeqSet.EMPTY
    }

    /** Sets the treble high-shelf gain. Internally passes the full band state so the
     * native engine always has a consistent coefficient set.
     *
     * @param db Gain in dB, clamped to [-12, +12].
     */
    fun setTrebleDb(db: Float) {
        trebleDb = db.coerceIn(-12f, 12f)
        markDirty(DIRTY_EQ)
    }

    /**
     * Moves the bass and treble shelves to new corner frequencies and recomputes them with
     * the current gains.
     */
    fun setToneFrequencies(bassHz: Float, trebleHz: Float) {
        bassFreqHz = bassHz
        trebleFreqHz = trebleHz
        markDirty(DIRTY_EQ)
    }

    /** Changes the Q of the bass and treble shelves and recomputes them with the current gains. */
    fun setToneQ(bassQ: Float, trebleQ: Float) {
        this.bassQ = bassQ
        this.trebleQ = trebleQ
        markDirty(DIRTY_EQ)
    }

    /**
     * Applies stereo widening via the M/S matrix. See [DspProcessor.setStereoWidth].
     *
     * @param width Stereo width in [0.0, 2.0].
     */
    fun setStereoWidth(width: Float) {
        stereoWidth = width.coerceIn(0f, 2f)
        markDirty(DIRTY_WIDTH)
    }

    /**
     * Applies the left/right balance (unity at centre). See [DspProcessor.setBalance].
     *
     * @param pan Pan value in [-1.0, 1.0]. 0.0 = center.
     */
    fun setBalance(pan: Float) {
        this.pan = pan.coerceIn(-1f, 1f)
        markDirty(DIRTY_BALANCE)
    }

    /**
     * Sets the tape saturation drive. See [DspProcessor.setSaturation].
     *
     * @param drive Drive in [0.0, 4.0]. 0.0 = bypass.
     */
    fun setSaturation(drive: Float) {
        saturationDrive = drive.coerceIn(0f, 4f)
        markDirty(DIRTY_SATURATION)
    }

    /**
     * Sets the reverb wet/dry mix, decay time, high-frequency damping, and room size,
     * applying them immediately to the native DSP engine.
     *
     * The reverb is positioned after all EQ and saturation in the chain so it contributes
     * only spatial depth, not tonal coloring. All four parameters are applied with no
     * buffer clearing, making this safe to call continuously during live knob dragging.
     *
     * @param mix   Wet/dry mix in [0.0, 1.0]. 0 = dry only (bypass).
     * @param decay Decay time in [0.0, 1.0]. 0 = very short; 1 = very long hall.
     * @param damp  High-frequency damping in [0.0, 1.0]. 0 = bright tail; 1 = dark tail.
     * @param size  Room size in [0.0, 1.0]. 0 = small; 1 = large hall.
     */
    fun setReverb(mix: Float, decay: Float, damp: Float, size: Float) {
        reverbMix = mix.coerceIn(0f, 1f)
        reverbDecay = decay.coerceIn(0f, 1f)
        reverbDamp = damp.coerceIn(0f, 1f)
        reverbSize = size.coerceIn(0f, 1f)
        markDirty(DIRTY_REVERB)
    }

    /**
     * Updates the hardware output latency used to pre-delay the FFT visualizer input.
     *
     * Storing the value here (in addition to forwarding it to [DspProcessor]) ensures that
     * the correct delay is automatically re-applied via [pushAllParameters] whenever a new
     * native context is created after a sample-rate or channel-count change. The native
     * engine converts the millisecond value to a sample count at the current sample rate
     * so the temporal alignment remains correct across format transitions.
     *
     * @param latencyMs Total audio output latency in milliseconds (>= 0). 0 = disable pre-delay.
     */
    fun setOutputLatency(latencyMs: Int) {
        outputLatencyMs = latencyMs.coerceAtLeast(0)
        markDirty(DIRTY_LATENCY)
    }

    /**
     * Turns headphone crossfeed on or off.
     *
     * @param level Strength in [0, 1].
     */
    fun setCrossfeed(enabled: Boolean, level: Float = crossfeedLevel) {
        crossfeedEnabled = enabled
        crossfeedLevel = level.coerceIn(0f, 1f)
    }

    /**
     * Reads and resets the engine's signal meters. Returns null when no audio has been
     * configured yet. See [DspProcessor.readMeters] for the layout.
     */
    fun readMeters(): FloatArray? {
        // Any thread. The native read (which also resets the peaks) now runs on the audio
        // thread when asked ([serviceMeters]); this returns its latest copy, so the values lag
        // one call behind. The UI thread used to read and reset the native context directly,
        // racing the audio thread and a context released on a format change.
        // Copied before asking: the audio thread only refills this buffer on the request after next.
        val copy = meterSnapshot?.copyOf()
        meterRequested = true
        return copy
    }

    /** Audio thread, after the limiter stage: answers a pending [readMeters] request. */
    private fun serviceMeters(dsp: DspProcessor) {
        if (!meterRequested) return
        meterRequested = false
        val buf = meterBuffers[meterNext]
        if (dsp.readMeters(buf)) {
            meterSnapshot = buf
            meterNext = 1 - meterNext
        }
    }

    /**
     * Audio thread: sends the settings the UI changed since the last block to the native
     * engine. Each group is sent at most once per block however often its slider moved.
     */
    private fun syncUserParams(dsp: DspProcessor) {
        val d = dirtyParams.take()
        if (d == 0) return
        if (d and DIRTY_EQ != 0) pushEq(dsp)
        if (d and DIRTY_FLOAT64 != 0) dsp.setFloat64(float64Enabled)
        if (d and DIRTY_WIDTH != 0) dsp.setStereoWidth(stereoWidth)
        if (d and DIRTY_BALANCE != 0) dsp.setBalance(pan)
        if (d and DIRTY_SATURATION != 0) dsp.setSaturation(saturationDrive)
        if (d and DIRTY_REVERB != 0) dsp.setReverb(reverbMix, reverbDecay, reverbDamp, reverbSize)
        if (d and DIRTY_BASS_ENHANCE != 0) dsp.setBassEnhance(bassEnhanceEnabled, bassEnhanceAmount, bassEnhanceCutoffHz)
        if (d and DIRTY_LOUDNESS != 0) dsp.setLoudness(loudnessEnabled, loudnessLevel)
        if (d and DIRTY_CLARITY != 0) dsp.setClarity(clarityEnabled, clarityAmount)
        if (d and DIRTY_SPATIAL != 0) dsp.setSpatial(spatialEnabled, spatialAmount, spatialRoomSize)
        if (d and DIRTY_LEVELER != 0) dsp.setLeveler(levelerEnabled, levelerAmount, levelerTargetDb)
        if (d and DIRTY_MUSICAL_BALANCE != 0) dsp.setMusicalBalance(mbBeatDb, mbBassDb, mbHarmonyDb, mbMelodyDb)
        if (d and DIRTY_LATENCY != 0) dsp.setOutputLatency(outputLatencyMs)
    }

    /** EQ, tone shelves and the EQ switch, in the order the native engine needs them. */
    private fun pushEq(dsp: DspProcessor) {
        // Frequencies first: the EQ/tone calls below compute the shelves from them.
        dsp.setToneFrequencies(bassFreqHz, trebleFreqHz)
        dsp.setToneQ(bassQ, trebleQ)
        // Re-apply the appropriate EQ state: if PEQ bands are loaded, push them; otherwise
        // push the standard 10-band graphic EQ so the two modes don't step on each other.
        val p = peq
        if (!p.isEmpty) {
            dsp.setPeqBands(p.gains, p.freqs, p.qValues, p.types)
            dsp.setBassAndTreble(bassDb, trebleDb)
        } else {
            dsp.setEqBands(bandGains, bassDb, trebleDb)
        }
        dsp.setEqEnabled(eqEnabled)
    }

    /** Turns mono output on or off. */
    fun setFloat64(enabled: Boolean) {
        float64Enabled = enabled
        markDirty(DIRTY_FLOAT64)
    }

    /** Float64 mode for the EQ and tone cascade (see [DspProcessor.setFloat64]). */
    @Volatile
    var float64Enabled: Boolean = true
        private set

    fun setMonoOutput(enabled: Boolean) {
        monoOutput = enabled
    }

    /**
     * Turns the output peak limiter on or off.
     *
     * @param ceilingDb Highest allowed output peak in dBFS, clamped to [-12, 0].
     */
    fun setLimiter(enabled: Boolean, ceilingDb: Float = limiterCeilingDb,
                   releaseMs: Float = limiterReleaseMs) {
        limiterEnabled = enabled
        limiterCeilingDb = ceilingDb.coerceIn(-12f, 0f)
        limiterReleaseMs = releaseMs.coerceIn(5f, 2000f)
    }

    /**
     * Night Mode or karaoke is on. They run outside this class (between the DSP's stages), and
     * Night Mode's makeup gain can raise peaks, so they count for the limiter's auto mode.
     */
    @Volatile
    var externalStagesActive: Boolean = false

    /**
     * Whether the limiter really runs: it is switched on and something in the chain can push
     * peaks up (preamp boost, EQ or tone, width, saturation, reverb, crossfeed, mono sum, an
     * effect, Night Mode or karaoke). With nothing in the chain, untouched audio is never
     * limited, so a master that peaks at 0 dBFS plays exactly as it is. No allocation: it runs
     * every block.
     */
    fun isLimiterEngaged(): Boolean = limiterEnabled && chainCanRaisePeaks()

    private fun chainCanRaisePeaks(): Boolean {
        if (externalStagesActive || preampLinearGain > 1f) return true
        if (eqEnabled) {
            val g = bandGains
            for (i in g.indices) if (g[i] != 0f) return true
            if (!peq.isEmpty) return true
        }
        return bassDb != 0f || trebleDb != 0f || stereoWidth != 1f || pan != 0f ||
                saturationDrive > 0f || reverbMix > 0f || crossfeedEnabled || monoOutput ||
                bassEnhanceEnabled || loudnessEnabled || clarityEnabled || spatialEnabled ||
                levelerEnabled ||
                MusicalBalance.isActive(mbBeatDb, mbBassDb, mbHarmonyDb, mbMelodyDb)
    }

    /** Swaps left and right (headphones worn the other way round). */
    fun setChannelSwap(enabled: Boolean) {
        channelSwap = enabled
    }

    /**
     * Bass Enhance: psychoacoustic bass harmonics plus a gentle low shelf.
     *
     * @param amount   Strength in [0, 1].
     * @param cutoffHz Bass isolation cutoff in Hz, [60, 150].
     */
    fun setBassEnhance(enabled: Boolean, amount: Float = bassEnhanceAmount, cutoffHz: Float = bassEnhanceCutoffHz) {
        bassEnhanceEnabled = enabled
        bassEnhanceAmount = amount.coerceIn(0f, 1f)
        bassEnhanceCutoffHz = cutoffHz.coerceIn(60f, 150f)
        markDirty(DIRTY_BASS_ENHANCE)
    }

    /**
     * Loudness compensation.
     *
     * @param level Listening level in [0, 100]; lower adds more bass/treble compensation.
     */
    fun setLoudness(enabled: Boolean, level: Float = loudnessLevel) {
        loudnessEnabled = enabled
        loudnessLevel = level.coerceIn(0f, 100f)
        markDirty(DIRTY_LOUDNESS)
    }

    /**
     * Clarity: high-band exciter with dynamic presence.
     *
     * @param amount Strength in [0, 1].
     */
    fun setClarity(enabled: Boolean, amount: Float = clarityAmount) {
        clarityEnabled = enabled
        clarityAmount = amount.coerceIn(0f, 1f)
        markDirty(DIRTY_CLARITY)
    }

    /**
     * Spatial Audio: headphone speaker virtualization (stereo only).
     *
     * @param amount   Strength in [0, 1].
     * @param roomSize Room size in [0, 1].
     */
    fun setSpatial(enabled: Boolean, amount: Float = spatialAmount, roomSize: Float = spatialRoomSize) {
        spatialEnabled = enabled
        spatialAmount = amount.coerceIn(0f, 1f)
        spatialRoomSize = roomSize.coerceIn(0f, 1f)
        markDirty(DIRTY_SPATIAL)
    }

    /**
     * Volume Leveler: slow RMS automatic gain control.
     *
     * @param amount   Strength in [0, 1].
     * @param targetDb Target RMS level in dBFS, [-30, -10].
     */
    fun setLeveler(enabled: Boolean, amount: Float = levelerAmount, targetDb: Float = levelerTargetDb) {
        levelerEnabled = enabled
        levelerAmount = amount.coerceIn(0f, 1f)
        levelerTargetDb = targetDb.coerceIn(-30f, -10f)
        markDirty(DIRTY_LEVELER)
    }

    /** Audio thread: the gain applied before the DSP this block (see [DspProcessor.setLevelerInputGain]). */
    fun setLevelerInputGain(gain: Double) {
        dspProcessor?.setLevelerInputGain(gain.toFloat())
    }

    /**
     * 4-band Musical Balance (Beat/percussion, Bass, Harmonic filler, Melody/lead), each in dB
     * clamped to [-12, +12]. All zero = exact bypass.
     */
    fun setMusicalBalance(beatDb: Float, bassDb: Float, harmonyDb: Float, melodyDb: Float) {
        mbBeatDb = MusicalBalance.clampDb(beatDb)
        mbBassDb = MusicalBalance.clampDb(bassDb)
        mbHarmonyDb = MusicalBalance.clampDb(harmonyDb)
        mbMelodyDb = MusicalBalance.clampDb(melodyDb)
        markDirty(DIRTY_MUSICAL_BALANCE)
    }

    /** Turns dither on or off. The bit depth is picked from the output encoding. */
    fun setDitherEnabled(enabled: Boolean) {
        ditherEnabled = enabled
    }

    /** Sets the dither type (`Dither.TYPE_*`); takes effect on the next audio buffer. */
    fun setDitherType(type: Int) {
        ditherType = if (Dither.isValidType(type)) type else Dither.DEFAULT_TYPE
    }

    /**
     * Sends crossfeed, mono and limiter values that changed since the last block (all of them
     * when [force]). Runs on the audio thread; the native engine fades each change in.
     */
    private fun syncOutputStages(dsp: DspProcessor, force: Boolean) {
        val cfEnabled = crossfeedEnabled
        val cfLevel = crossfeedLevel
        if (force || cfEnabled != appliedCrossfeedEnabled || cfLevel != appliedCrossfeedLevel) {
            dsp.setCrossfeed(cfEnabled, cfLevel)
            appliedCrossfeedEnabled = cfEnabled
            appliedCrossfeedLevel = cfLevel
        }
        val swap = channelSwap
        if (force || swap != appliedChannelSwap) {
            dsp.setChannelSwap(swap)
            appliedChannelSwap = swap
        }
        val release = limiterReleaseMs
        if (force || release != appliedLimiterReleaseMs) {
            dsp.setLimiterRelease(release)
            appliedLimiterReleaseMs = release
        }
        val mono = monoOutput
        if (force || mono != appliedMonoOutput) {
            dsp.setMonoOutput(mono)
            appliedMonoOutput = mono
        }
        val limOn = isLimiterEngaged()
        val limDb = limiterCeilingDb
        if (force || limOn != appliedLimiterEnabled || limDb != appliedLimiterCeilingDb) {
            dsp.setLimiter(limOn, limDb)
            appliedLimiterEnabled = limOn
            appliedLimiterCeilingDb = limDb
        }
    }

    /** Publishes this block's output peaks (left, right) for the live meter in Audio Info. */
    private fun publishLevels(buf: FloatArray, channels: Int, length: Int) {
        if (channels <= 0) return
        val end = minOf(length, buf.size)
        var l = 0f
        var r = 0f
        var i = 0
        if (channels == 1) {
            while (i < end) { val a = abs(buf[i]); if (a > l) l = a; i++ }
            r = l
        } else {
            while (i + 1 < end) {
                val a = abs(buf[i]); if (a > l) l = a
                val b = abs(buf[i + 1]); if (b > r) r = b
                i += channels
            }
        }
        LiveLevels.publish(l, r)
    }

    /** Sends [bits] to the native engine only when it differs from the last value sent. */
    private fun applyDitherBits(dsp: DspProcessor, bits: Int) {
        if (appliedDitherBits != bits) {
            dsp.setDither(bits)
            appliedDitherBits = bits
        }
    }

    /** Returns the dither word length for a PCM [encoding], or 0 when dither does not apply. */
    private fun ditherBitsFor(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 16
        C.ENCODING_PCM_24BIT -> 24
        else -> 0
    }

    /** Pushes all stored parameter fields to the native [DspProcessor] after (re)creation. */
    private fun pushAllParameters() {
        val dsp = dspProcessor ?: return
        // Everything goes now, so nothing the UI marked before this point is still pending.
        // A change marked while this runs sets its bit again and is sent next block.
        dirtyParams.clear()
        pushEq(dsp)
        dsp.setFloat64(float64Enabled)
        dsp.setStereoWidth(stereoWidth)
        dsp.setBalance(pan)
        dsp.setSaturation(saturationDrive)
        dsp.setReverb(reverbMix, reverbDecay, reverbDamp, reverbSize)
        syncOutputStages(dsp, force = true)
        dsp.setBassEnhance(bassEnhanceEnabled, bassEnhanceAmount, bassEnhanceCutoffHz)
        dsp.setLoudness(loudnessEnabled, loudnessLevel)
        dsp.setClarity(clarityEnabled, clarityAmount)
        dsp.setSpatial(spatialEnabled, spatialAmount, spatialRoomSize)
        dsp.setLeveler(levelerEnabled, levelerAmount, levelerTargetDb)
        dsp.setMusicalBalance(mbBeatDb, mbBassDb, mbHarmonyDb, mbMelodyDb)
        appliedDitherBits = -1
        appliedDitherType = -1
        // Re-apply the output latency so the pre-delay ring buffer is seeded at the correct
        // sample count for the new audio format. Must be last so it uses the final sample rate.
        dsp.setOutputLatency(outputLatencyMs)
    }

    private fun releaseNativeContext() {
        dspProcessor?.release()
        dspProcessor = null
    }

    /**
     * Returns a [ByteBuffer] of at least [capacity] bytes (native byte order).
     * Reuses the existing [outputBuffer] when it is large enough to avoid allocation.
     *
     * @param capacity Minimum required size in bytes.
     */
    private fun acquireOutputBuffer(capacity: Int): ByteBuffer {
        return if (outputBuffer === AudioProcessor.EMPTY_BUFFER || outputBuffer.capacity() < capacity) {
            ByteBuffer.allocateDirect(capacity).order(ByteOrder.nativeOrder())
        } else {
            outputBuffer.clear()
            outputBuffer.limit(capacity)
            outputBuffer
        }
    }

    /**
     * Names of the processing stages that currently change the signal, for Audio Info's chain
     * view and the scores. Empty while bypassed for bit-perfect or by the global DSP bypass: on the direct outputs
     * (USB DAC, AAudio, Oboe/OpenSL) the same chain runs through [processInPlace]. Mirrors
     * the native engine: the band EQ follows [eqEnabled]; tone and effects run independently.
     */
    fun activeEffectNames(): List<String> {
        if (isBypassedForBitPerfect || isGlobalBypass) return emptyList()
        return buildList {
            if (preampLinearGain != 1f) add("Preamp")
            if (eqEnabled && (bandGains.any { it != 0f } || peq.gains.any { it != 0f })) add("EQ")
            if (bassDb != 0f || trebleDb != 0f) add("Tone")
            if (float64Enabled && (contains("EQ") || contains("Tone"))) add("Float64 EQ")
            if (stereoWidth != 1f) add("Width")
            if (pan != 0f) add("Balance")
            if (saturationDrive > 0f) add("Saturation")
            if (reverbMix > 0f) add("Reverb")
            if (crossfeedEnabled) add("Crossfeed")
            if (bassEnhanceEnabled) add("Bass")
            if (loudnessEnabled) add("Loudness")
            if (clarityEnabled) add("Clarity")
            if (spatialEnabled) add("Spatial")
            if (levelerEnabled) add("Leveler")
            if (MusicalBalance.isActive(mbBeatDb, mbBassDb, mbHarmonyDb, mbMelodyDb)) add("Musical Balance")
            if (channelSwap) add("L/R swapped")
            if (monoOutput) add("Mono")
            if (isLimiterEngaged()) add("Limiter")
            // Not listed: every route now runs processInPlace, which turns dither off because
            // every route takes float. Dither at the real output depth is a later step.
        }
    }

    companion object {
        /** Number of ISO 10-band EQ bands managed by this processor. */
        const val BAND_COUNT = 10

        // Groups of user settings, sent to the native engine on the audio thread (dirtyParams).
        private const val DIRTY_EQ = 1
        private const val DIRTY_FLOAT64 = 1 shl 1
        private const val DIRTY_WIDTH = 1 shl 2
        private const val DIRTY_BALANCE = 1 shl 3
        private const val DIRTY_SATURATION = 1 shl 4
        private const val DIRTY_REVERB = 1 shl 5
        private const val DIRTY_LATENCY = 1 shl 6
        private const val DIRTY_BASS_ENHANCE = 1 shl 7
        private const val DIRTY_LOUDNESS = 1 shl 8
        private const val DIRTY_CLARITY = 1 shl 9
        private const val DIRTY_SPATIAL = 1 shl 10
        private const val DIRTY_LEVELER = 1 shl 11
        private const val DIRTY_MUSICAL_BALANCE = 1 shl 12

        /** First size of the dry copy kept while the bypass fades (grows if a block is bigger). */
        private const val MIN_DRY_SAMPLES = 16384

        private const val DEFAULT_RATE = 48000
    }
}

