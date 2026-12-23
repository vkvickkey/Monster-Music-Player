package com.madmax.player.engine.model

/**
 * A simple, transparent score of how much the playback chain changes the source, shown in
 * Audio Info next to a one-line view of the chain. It is a rule of thumb, not a measurement:
 * every deduction is listed in [Result.reasons] so the user can see why.
 *
 * Deductions (from 100):
 *  - lossy source format: 20
 *  - resampled inside the app: 10; resampled again by the system mixer: 10
 *  - output bit depth below the source bit depth: 10
 *  - each active DSP stage: 3 (at most 20); ReplayGain or software gain: 2
 *  - lossy Bluetooth link: 25
 *
 * The same deductions are also split into a DSP score (DSP stages and gain: what the user chose
 * to change) and an output score (source, resampling, bit depth, link: what the path costs).
 */
object FidelityScore {

    data class Input(
            val sourceFormat: String,
            val sourceLossless: Boolean,
            val sourceBitDepth: Int,
            val sourceRate: Int,
            val decoderName: String = "",
            val decodedFormat: String = "",
            /** Rate the app's mixer writes at. */
            val appOutputRate: Int,
            /** Rate the device actually runs at (after any system mixer). */
            val deviceRate: Int,
            val outputBitDepth: Int,
            val dspEffects: List<String> = emptyList(),
            val gainApplied: Boolean = false,
            val outputName: String = "",
            val bluetoothLossy: Boolean = false,
            val bitPerfect: Boolean = false,
            /** Estimated delay through the output buffers, ms; 0 = unknown. */
            val outputLatencyMs: Int = 0,
            /** Estimated delay added by DSP (limiter look-ahead, convolution...), ms. */
            val dspLatencyMs: Int = 0
    )

    data class Result(
            val score: Int,
            val grade: String,
            val reasons: List<String>,
            val chain: String,
            /** 100 minus the DSP and gain deductions. */
            val dspScore: Int = 100,
            /** 100 minus the source, resampling, bit-depth and link deductions. */
            val outputScore: Int = 100,
            /** e.g. "DSP 0 ms · output 85 ms"; empty when unknown. */
            val latency: String = ""
    )

    fun evaluate(input: Input): Result {
        var score = 100
        var dspDeduction = 0
        val reasons = ArrayList<String>()

        if (!input.sourceLossless) {
            score -= 20; reasons += "Lossy source (${input.sourceFormat}) −20"
        }
        val appResampled = input.sourceRate > 0 && input.appOutputRate > 0 && input.sourceRate != input.appOutputRate
        if (appResampled) {
            score -= 10; reasons += "Resampled ${khz(input.sourceRate)} → ${khz(input.appOutputRate)} −10"
        }
        val systemResampled = input.appOutputRate > 0 && input.deviceRate > 0 && input.appOutputRate != input.deviceRate
        if (systemResampled) {
            score -= 10; reasons += "System mixer resamples to ${khz(input.deviceRate)} −10"
        }
        if (input.sourceBitDepth > 0 && input.outputBitDepth > 0 && input.outputBitDepth < input.sourceBitDepth) {
            score -= 10; reasons += "Output ${input.outputBitDepth}-bit < source ${input.sourceBitDepth}-bit −10"
        }
        if (input.dspEffects.isNotEmpty()) {
            val d = minOf(20, 3 * input.dspEffects.size)
            score -= d; dspDeduction += d; reasons += "DSP: ${input.dspEffects.joinToString()} −$d"
        }
        if (input.gainApplied && !input.bitPerfect) {
            score -= 2; dspDeduction += 2; reasons += "Gain change −2"
        }
        if (input.bluetoothLossy) {
            score -= 25; reasons += "Lossy Bluetooth link −25"
        }

        val outputDeduction = 100 - score - dspDeduction
        score = score.coerceIn(0, 100)
        val latency = if (input.outputLatencyMs > 0 || input.dspLatencyMs > 0) {
            "DSP ${input.dspLatencyMs} ms · output ${input.outputLatencyMs} ms"
        } else {
            ""
        }
        return Result(score, gradeOf(score), reasons, chain(input, appResampled, systemResampled),
                dspScore = (100 - dspDeduction).coerceIn(0, 100),
                outputScore = (100 - outputDeduction).coerceIn(0, 100),
                latency = latency)
    }

    fun gradeOf(score: Int): String = when {
        score >= 90 -> "Excellent"
        score >= 75 -> "Good"
        score >= 50 -> "Fair"
        else -> "Low"
    }

    /** e.g. "24-bit/96 kHz FLAC → FFmpeg (Float32) → DSP: EQ → Resampler 96 kHz→48 kHz → USB DAC 24-bit/48 kHz ✓ Bit-perfect". */
    private fun chain(input: Input, appResampled: Boolean, systemResampled: Boolean): String {
        val parts = ArrayList<String>()
        parts += listOf(depthRate(input.sourceBitDepth, input.sourceRate), input.sourceFormat)
            .filter { it.isNotBlank() }.joinToString(" ")
        if (input.decoderName.isNotBlank()) {
            parts += if (input.decodedFormat.isNotBlank()) "${input.decoderName} (${input.decodedFormat})" else input.decoderName
        }
        if (input.dspEffects.isNotEmpty()) parts += "DSP: ${input.dspEffects.joinToString()}"
        if (appResampled) parts += "Resampler ${khz(input.sourceRate)}→${khz(input.appOutputRate)}"
        if (systemResampled) parts += "System mixer ${khz(input.deviceRate)}"
        val out = listOf(input.outputName, depthRate(input.outputBitDepth, input.deviceRate))
            .filter { it.isNotBlank() }.joinToString(" ")
        if (out.isNotBlank()) parts += if (input.bitPerfect) "$out ✓ Bit-perfect" else out
        return parts.joinToString(" → ")
    }

    private fun depthRate(bits: Int, rate: Int): String = when {
        bits > 0 && rate > 0 -> "$bits-bit/${khz(rate)}"
        rate > 0 -> khz(rate)
        else -> ""
    }

    internal fun khz(rate: Int): String {
        val k = rate / 1000.0
        return if (rate % 1000 == 0) "${rate / 1000} kHz" else String.format(java.util.Locale.ROOT, "%.1f kHz", k)
    }
}
