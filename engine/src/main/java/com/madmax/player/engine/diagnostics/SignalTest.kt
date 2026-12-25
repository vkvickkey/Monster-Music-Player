package com.madmax.player.engine.diagnostics

import com.madmax.player.core.audioinfo.AudioInfoLabels
import com.madmax.player.core.dsp.BalanceLaw
import com.madmax.player.core.dsp.Dither
import com.madmax.player.core.signal.SignalAnalysis
import com.madmax.player.core.signal.ShelfReference
import com.madmax.player.core.signal.SignalGen
import com.madmax.player.engine.audio.NativeResampler
import com.madmax.player.engine.processors.DspProcessor
import com.madmax.player.engine.processors.VisualizerProcessor
import com.madmax.player.preferences.AudioPreferences
import java.util.Locale
import kotlin.math.abs

/**
 * MadMax's signal test: runs test signals (sine, sweep, noise, impulse) through separate instances
 * of the real native resampler and DSP on this phone, and measures the result: THD+N, alias
 * rejection, passband, bit-exactness, latency, EQ accuracy, limiter ceiling and dither noise.
 * Nothing goes to the speakers and playback is not touched. It measures MadMax's processing; what
 * Android, the DAC and the headphones do after it needs a measurement microphone or an ADC.
 *
 * Slow (a few seconds): call it off the main thread.
 */
object SignalTest {

    /** [pass]: true or false against the limit in [detail], or null for a reading with no limit. */
    data class Result(val name: String, val value: String, val pass: Boolean?, val detail: String) {
        fun label(): String {
            val mark = when (pass) {
                true -> "PASS"
                false -> "FAIL"
                null -> "INFO"
            }
            return "$mark · $name: $value" + if (detail.isBlank()) "" else " ($detail)"
        }
    }

    private const val N = 16_384
    private const val MINUS_1_DBFS = 0.891250938

    private fun f1(v: Double) = String.format(Locale.US, "%.1f", v)
    private fun f2(v: Double) = String.format(Locale.US, "%.2f", v)

    fun runAll(): List<Result> {
        val out = mutableListOf<Result>()
        out += resamplerTests()
        out += dspTests()
        return out
    }

    // ---- Resampler, with the user's settings ----

    private class Resampled(val samples: DoubleArray, val engine: Int)

    private fun resample(src: Int, dst: Int, input: DoubleArray): Resampled? {
        val r = NativeResampler(src, dst, 1, AudioPreferences.getResamplerQuality(), AudioPreferences.getResamplerCutoff(),
                AudioPreferences.getResamplerType(), AudioPreferences.getResamplerPhase())
        try {
            if (r.engine < 0) return null
            val block = 4096
            val inBuf = FloatArray(block)
            val outBuf = FloatArray(maxOf(r.maxOutputFrames(block), r.maxDrainFrames()) + 16)
            val result = ArrayList<Double>(input.size * dst / src + 4096)
            var pos = 0
            while (pos < input.size) {
                val n = minOf(block, input.size - pos)
                for (i in 0 until n) inBuf[i] = input[pos + i].toFloat()
                val got = r.process(inBuf, n, outBuf, 0, outBuf.size, 1f)
                for (i in 0 until got) result += outBuf[i].toDouble()
                pos += n
            }
            return Resampled(result.toDoubleArray(), r.engine)
        } finally {
            r.release()
        }
    }

    /** [N] samples from the settled middle of [x] (past the filter's start, before its end). */
    private fun settled(x: DoubleArray): DoubleArray? {
        if (x.size < N + 4096) return null
        return x.copyOfRange(x.size - N - 2048, x.size - 2048)
    }

    private fun inputFrames(src: Int, dst: Int) = ((N + 8192).toLong() * src / dst).toInt() + 4096

    private fun resamplerTests(): List<Result> {
        val results = mutableListOf<Result>()
        val engineName = { e: Int -> AudioInfoLabels.resampler(AudioPreferences.getResamplerQuality(), e, AudioPreferences.getResamplerPhase()) }
        var engineLabel = ""

        for ((src, dst) in listOf(44_100 to 48_000, 48_000 to 44_100, 96_000 to 44_100)) {
            val f = SignalAnalysis.coherent(1000.0, dst, N)
            val r = resample(src, dst, SignalGen.sine(src, f, inputFrames(src, dst), MINUS_1_DBFS))
            val x = r?.let { settled(it.samples) }
            val name = "Resampler THD+N ${AudioInfoLabels.khz(src)} → ${AudioInfoLabels.khz(dst)}"
            if (r == null || x == null) {
                results += Result(name, "could not run", false, "the resampler did not start")
                continue
            }
            engineLabel = engineName(r.engine)
            val t = SignalAnalysis.thdN(x, dst, f)
            results += Result(name, "${f1(t.thdnDb)} dB", t.thdnDb <= -90.0,
                    "1 kHz at −1 dBFS, 20 Hz–20 kHz; limit −90 dB")
        }

        results += aliasRejection()

        // Passband: 10 kHz must come through at its level; 20 kHz is shown as read.
        for ((freq, limit) in listOf(10_000.0 to 0.1, 20_000.0 to null)) {
            val f = SignalAnalysis.coherent(freq, 48_000, N)
            val x = resample(44_100, 48_000, SignalGen.sine(44_100, f, inputFrames(44_100, 48_000), MINUS_1_DBFS))
                    ?.let { settled(it.samples) }
            val name = "Resampler response at ${(freq / 1000).toInt()} kHz"
            if (x == null) results += Result(name, "could not run", false, "")
            else {
                val gain = SignalAnalysis.toneDb(x, 48_000, f) + 1.0
                results += Result(name, "${f2(gain)} dB", limit?.let { abs(gain) <= it },
                        if (limit != null) "44.1 → 48 kHz; limit ±$limit dB"
                        else "44.1 → 48 kHz; depends on the cutoff setting (${(AudioPreferences.getResamplerCutoff() * 100).toInt()}%)")
            }
        }
        if (engineLabel.isNotBlank()) results.add(0, Result("Resampler", engineLabel, null, "your settings"))
        return results
    }

    /** 23.5 kHz into 48 → 44.1 kHz would fold to 20.6 kHz; the filter must remove it. */
    private fun aliasRejection(): Result {
        val alias = SignalAnalysis.coherent(20_600.0, 44_100, N)
        val ultra = 44_100 - alias
        val x = resample(48_000, 44_100, SignalGen.sine(48_000, ultra, inputFrames(48_000, 44_100), MINUS_1_DBFS))
                ?.let { settled(it.samples) }
        val name = "Alias rejection 48 → 44.1 kHz"
        if (x == null) return Result(name, "could not run", false, "")
        val rejection = -1.0 - SignalAnalysis.toneDb(x, 44_100, alias)
        return Result(name, "${f1(rejection)} dB", rejection >= 90.0,
                "${f1(ultra / 1000)} kHz folding to ${f1(alias / 1000)} kHz; limit 90 dB")
    }

    // ---- DSP chain ----

    private const val RATE = 48_000
    private const val CH = 2

    private fun process(dsp: DspProcessor, input: FloatArray): FloatArray {
        val buf = input.copyOf()
        val block = 4096 * CH
        val tmp = FloatArray(block)
        var pos = 0
        while (pos < buf.size) {
            val n = minOf(block, buf.size - pos)
            buf.copyInto(tmp, 0, pos, pos + n)
            dsp.processAudio(tmp, n, DspProcessor.STAGE_ALL)
            tmp.copyInto(buf, pos, 0, n)
            pos += n
        }
        return buf
    }

    private fun flat(dsp: DspProcessor) {
        dsp.resetToDefaults()
        dsp.setEqEnabled(false)
        dsp.setFloat64(false)
        dsp.setMonoOutput(false)
        dsp.setChannelSwap(false)
        dsp.setCrossfeed(false, 0f)
        dsp.setLimiter(false, 0f)
        dsp.setDither(0)
        dsp.setBassEnhance(false, 0f, 100f)
        dsp.setLoudness(false, 0f)
        dsp.setClarity(false, 0f)
        dsp.setSpatial(false, 0f, 0f)
        dsp.setLeveler(false, 0f, -14f)
        dsp.resetState()
    }

    private fun dspTests(): List<Result> {
        val results = mutableListOf<Result>()
        val viz = VisualizerProcessor()
        val dsp = DspProcessor(viz, RATE, CH)
        try {
            if (!dsp.isReady) return listOf(Result("DSP", "could not start", false, ""))

            // Latency: where an impulse comes out.
            flat(dsp)
            val imp = process(dsp, SignalGen.interleave(SignalGen.impulse(8192, 0, 0.5), CH))
            val at = SignalAnalysis.peakIndex(SignalGen.channel(imp, CH, 0, 0, 8192))
            results += Result("DSP latency", "$at samples (${f2(at * 1000.0 / RATE)} ms)", null, "impulse")

            // Bit-exact: with everything flat, noise must come out unchanged, only delayed by
            // the latency just measured.
            flat(dsp)
            val noise = SignalGen.interleave(SignalGen.whiteNoise(N * 2, 0.5), CH)
            val passed = process(dsp, noise)
            val exact = SignalAnalysis.bitExact(noise, passed.copyOfRange(at * CH, passed.size), 0)
            results += Result("DSP bit-exact (everything flat)",
                    if (exact.exact) "exact" else "${exact.mismatches} of ${exact.compared} samples changed",
                    exact.exact, "white noise, every sample compared after the $at-sample delay")

            // EQ: +6 dB on the 1 kHz band, measured against 100 Hz with two sines, then a sweep.
            flat(dsp)
            dsp.setEqEnabled(true)
            dsp.setEqBands(FloatArray(10).also { it[5] = 6f })
            // EQ changes glide over about 10 blocks; take them at once for the measurement.
            dsp.resetState()
            val f1k = SignalAnalysis.coherent(1000.0, RATE, N)
            val f100 = SignalAnalysis.coherent(100.0, RATE, N)
            val a = SignalGen.sine(RATE, f1k, N + 8192, 0.2)
            val b = SignalGen.sine(RATE, f100, N + 8192, 0.2)
            val eqOut = SignalGen.channel(process(dsp, SignalGen.interleave(DoubleArray(N + 8192) { a[it] + b[it] }, CH)), CH, 0, 8192, N)
            val sineGain = SignalAnalysis.toneDb(eqOut, RATE, f1k) - SignalAnalysis.toneDb(eqOut, RATE, f100)
            results += Result("EQ accuracy (sine)", "+${f2(sineGain)} dB", abs(sineGain - 6.0) <= 0.3,
                    "1 kHz band at +6 dB, against 100 Hz; limit ±0.3 dB")
            dsp.resetState()
            val sweep = SignalGen.logSweep(RATE, 20.0, 20_000.0, 1 shl 16, 0.25)
            val swOut = SignalGen.channel(process(dsp, SignalGen.interleave(sweep + DoubleArray(4096), CH)), CH, 0, 0, sweep.size + 4096)
            val resp = SignalAnalysis.response(sweep, swOut, RATE, doubleArrayOf(100.0, 1000.0, 10_000.0))
            val sweepGain = resp[1] - resp[0]
            results += Result("EQ accuracy (sweep)", "+${f2(sweepGain)} dB at 1 kHz, ${f2(resp[2] - resp[0])} dB at 10 kHz",
                    abs(sweepGain - sineGain) <= 0.3 && abs(resp[2] - resp[0]) <= 0.5,
                    "against 100 Hz; must agree with the sine within 0.3 dB, 10 kHz untouched within 0.5 dB")

            // Limiter: the same +6 dB boost on a −1 dBFS sine must stay under a −1 dBFS ceiling.
            dsp.setLimiter(true, -1f)
            dsp.resetState()
            val loud = process(dsp, SignalGen.interleave(SignalGen.sine(RATE, f1k, N + 8192, MINUS_1_DBFS), CH))
            val peak = SignalAnalysis.peakDb(SignalGen.channel(loud, CH, 0, 8192, N))
            results += Result("Limiter ceiling", "${f2(peak)} dBFS", peak <= -0.95,
                    "−1 dBFS sine boosted 6 dB, ceiling −1 dBFS")

            // Bass and treble: the real shelves against the textbook RBJ shelf, at half, at and at
            // twice the corner, with the classic Q and a sharp one. Checks frequency and Q.
            run {
                var worst = 0.0
                var where = ""
                for (q in listOf(0.707f, 2f)) {
                    for (low in listOf(true, false)) {
                        val corner = if (low) 200.0 else 4000.0
                        flat(dsp)
                        dsp.setToneFrequencies(200f, 4000f)
                        dsp.setToneQ(q, q)
                        dsp.setBassAndTreble(if (low) 6f else 0f, if (low) 0f else 6f)
                        dsp.resetState()
                        for (mult in listOf(0.5, 1.0, 2.0)) {
                            val f = SignalAnalysis.coherent(corner * mult, RATE, N)
                            val x = SignalGen.sine(RATE, f, N + 8192, 0.1)
                            val y = SignalGen.channel(process(dsp, SignalGen.interleave(x, CH)), CH, 0, 8192, N)
                            val measured = SignalAnalysis.toneDb(y, RATE, f) - SignalAnalysis.toneDb(x.copyOfRange(8192, 8192 + N), RATE, f)
                            val expected = ShelfReference.gainDb(low, corner, 6.0, q.toDouble(), RATE.toDouble(), f)
                            val err = abs(measured - expected)
                            if (err >= worst) {
                                worst = err
                                where = "${if (low) "bass" else "treble"} Q ${q} at ${f.toInt()} Hz: ${f2(measured)} dB, expected ${f2(expected)}"
                            }
                        }
                    }
                }
                // Back to the default corners and the classic shelf for the tests after this one.
                dsp.setToneFrequencies(250f, 4000f)
                dsp.setToneQ(0.70710678f, 0.70710678f)
                dsp.setBassAndTreble(0f, 0f)
                results += Result("Bass and treble accuracy", "worst ${f2(worst)} dB off", worst <= 0.1,
                        "+6 dB shelves at 200 Hz and 4 kHz, Q 0.707 and 2, against the RBJ shelf; limit 0.1 dB; worst: $where")
            }

            // Noise-shaped dither (Shibata) at 16 bits: on the grid, and less noise where the ear
            // is most sensitive (2–5 kHz) than near the top of the band (17–20 kHz).
            run {
                flat(dsp)
                dsp.setDitherType(Dither.TYPE_SHAPED_SHIBATA)
                dsp.setDither(16)
                val d = process(dsp, FloatArray(N * CH))
                val p = SignalAnalysis.powerSpectrum(SignalGen.channel(d, CH, 0, 0, N), SignalAnalysis.Window.RECTANGULAR)
                val bin = RATE.toDouble() / N
                fun band(lo: Double, hi: Double): Double {
                    val a = (lo / bin).toInt()
                    val b = (hi / bin).toInt()
                    return (a until b).sumOf { p[it] } / (b - a)
                }
                val shaped = 10 * kotlin.math.log10(band(17_000.0, 20_000.0) / band(2_000.0, 5_000.0))
                val onGrid = SignalAnalysis.onGrid(d, 16)
                results += Result("Noise-shaped dither 16-bit", "${f1(shaped)} dB more noise at 17–20 kHz than at 2–5 kHz" +
                        if (onGrid) ", on the grid" else ", OFF the grid", onGrid && shaped >= 10.0, "Shibata; limit 10 dB")
                dsp.setDither(0)
            }

            // Volume Leveler and the volume control: the same music 20 dB quieter because the
            // volume was turned down must come out 20 dB quieter (the leveler must not undo it).
            run {
                flat(dsp)
                dsp.setLeveler(true, 1f, -18f)
                val music = SignalGen.sine(RATE, f1k, RATE * 6, 0.1) // −23 dBFS rms, 5 dB under the target
                fun levelAfter(volume: Double): Double {
                    dsp.resetState()
                    dsp.setLevelerInputGain(volume.toFloat())
                    val outLev = process(dsp, SignalGen.interleave(DoubleArray(music.size) { music[it] * volume }, CH))
                    return SignalAnalysis.rmsDb(SignalGen.channel(outLev, CH, 0, music.size - N, N))
                }
                val drop = levelAfter(1.0) - levelAfter(0.1)
                results += Result("Volume Leveler keeps the volume", "volume −20 dB → output −${f2(drop)} dB",
                        abs(drop - 20.0) <= 0.5, "1 kHz music 5 dB under the leveler target, leveler at 100%; limit ±0.5 dB")
                dsp.setLeveler(false, 0f, -18f)
                dsp.setLevelerInputGain(1f)
            }

            // Balance: centre must leave both channels unchanged, and moving off centre lowers only
            // the far channel (BalanceLaw). Until 2026-12-25 centre was −3 dB on both channels.
            run {
                val amp = 0.5
                val input = SignalGen.interleave(SignalGen.sine(RATE, f1k, N * 2, amp), CH)
                val inDb = SignalAnalysis.rmsDb(SignalGen.channel(input, CH, 0, N, N))
                var worst = 0.0
                var centre = ""
                for (pan in floatArrayOf(0f, 0.5f, -0.5f, 1f, -1f)) {
                    flat(dsp)
                    dsp.setBalance(pan)
                    dsp.resetState()
                    val out = process(dsp, input)
                    val got = DoubleArray(CH) { c -> SignalAnalysis.rmsDb(SignalGen.channel(out, CH, c, N, N)) - inDb }
                    if (pan == 0f) centre = "${f2(got[0])} / ${f2(got[1])} dB at centre"
                    for (c in 0 until CH) {
                        val want = (if (c == 0) BalanceLaw.leftGain(pan) else BalanceLaw.rightGain(pan)).toDouble()
                        val err = if (want == 0.0) (if (got[c] <= -120.0) 0.0 else 999.0)
                        else abs(got[c] - SignalAnalysis.db(want))
                        worst = maxOf(worst, err)
                    }
                }
                results += Result("Balance", centre + if (worst > 0.01) ", worst ${f2(worst)} dB off" else "",
                        worst <= 0.01, "1 kHz on both channels; centre and ±0.5 within 0.01 dB, ±1 silent on the far side")

                // Moving the knob glides (20 ms) instead of jumping: from hard right back to centre,
                // the left channel must start near silence and be at full level after 25 ms.
                flat(dsp)
                dsp.setBalance(1f)
                dsp.resetState()
                dsp.setBalance(0f)
                val left = SignalGen.channel(process(dsp, input), CH, 0, 0, RATE / 20)
                val startDb = SignalAnalysis.peakDb(left.copyOfRange(0, RATE / 1000)) - SignalAnalysis.db(amp)
                val endDb = SignalAnalysis.peakDb(left.copyOfRange(RATE * 25 / 1000, RATE / 20)) - SignalAnalysis.db(amp)
                results += Result("Balance change glides", "first 1 ms ${f1(startDb)} dB, after 25 ms ${f2(endDb)} dB",
                        startDb < -20.0 && abs(endDb) <= 0.1, "hard right → centre; no jump, full level within 25 ms")
                dsp.setBalance(0f)
            }

            // Dither: silence quantized with TPDF lands on the grid at half an LSB rms.
            for ((bits, expected) in listOf(16 to -96.33, 24 to -144.49)) {
                flat(dsp)
                dsp.setDitherType(Dither.TYPE_TRIANGULAR)
                dsp.setDither(bits)
                val d = process(dsp, FloatArray(N * CH))
                val onGrid = SignalAnalysis.onGrid(d, bits)
                val rms = SignalAnalysis.rmsDb(SignalGen.channel(d, CH, 0, 0, N))
                results += Result("Dither $bits-bit TPDF", "${f1(rms)} dBFS rms" + if (onGrid) ", on the $bits-bit grid" else ", OFF the grid",
                        onGrid && abs(rms - expected) <= 0.5, "expected ${f1(expected)} dBFS")
            }
        } finally {
            dsp.release()
            viz.reset()
        }
        return results
    }

    /** All results as text, for copying. */
    fun toText(results: List<Result>): String = buildString {
        append("MadMax signal test\n")
        results.forEach { append(it.label()).append('\n') }
        val failed = results.count { it.pass == false }
        append(if (failed == 0) "All checks passed." else "$failed check(s) failed.")
    }
}
