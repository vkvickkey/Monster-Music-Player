package com.madmax.player.engine.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FidelityScoreTest {

    private val clean = FidelityScore.Input(
            sourceFormat = "FLAC", sourceLossless = true, sourceBitDepth = 24, sourceRate = 96_000,
            decoderName = "FFmpeg", decodedFormat = "Float32",
            appOutputRate = 96_000, deviceRate = 96_000, outputBitDepth = 24,
            outputName = "USB DAC", bitPerfect = true)

    @Test
    fun bitPerfectLossless_isPerfect() {
        val r = FidelityScore.evaluate(clean)
        assertEquals(100, r.score)
        assertEquals("Excellent", r.grade)
        assertTrue(r.reasons.isEmpty())
        assertEquals("24-bit/96 kHz FLAC → FFmpeg (Float32) → USB DAC 24-bit/96 kHz ✓ Bit-perfect", r.chain)
    }

    @Test
    fun deductionsAddUp() {
        val r = FidelityScore.evaluate(clean.copy(
                sourceFormat = "MP3", sourceLossless = false, sourceBitDepth = 16, sourceRate = 44_100,
                appOutputRate = 48_000, deviceRate = 48_000, outputBitDepth = 16,
                dspEffects = listOf("EQ", "Limiter"), gainApplied = true, bitPerfect = false))
        // 100 − 20 (lossy) − 10 (resample) − 6 (2 effects) − 2 (gain)
        assertEquals(62, r.score)
        assertEquals("Fair", r.grade)
        assertEquals(4, r.reasons.size)
        assertEquals("16-bit/44.1 kHz MP3 → FFmpeg (Float32) → DSP: EQ, Limiter → Resampler 44.1 kHz→48 kHz → USB DAC 16-bit/48 kHz", r.chain)
    }

    @Test
    fun systemResampleAndTruncation() {
        val r = FidelityScore.evaluate(clean.copy(deviceRate = 48_000, outputBitDepth = 16, bitPerfect = false))
        assertEquals(80, r.score)
        assertTrue(r.chain.contains("System mixer 48 kHz"))
    }

    @Test
    fun dspPenaltyIsCapped_andBluetooth() {
        val many = List(10) { "FX$it" }
        val r = FidelityScore.evaluate(clean.copy(dspEffects = many, bluetoothLossy = true, bitPerfect = false))
        assertEquals(100 - 20 - 25, r.score)
    }

    @Test
    fun scoreNeverNegative() {
        val r = FidelityScore.evaluate(clean.copy(
                sourceLossless = false, sourceRate = 44_100, appOutputRate = 48_000, deviceRate = 96_000,
                outputBitDepth = 16, dspEffects = List(10) { "x" }, gainApplied = true,
                bluetoothLossy = true, bitPerfect = false))
        assertTrue(r.score in 0..100)
        assertEquals("Low", r.grade)
    }

    @Test
    fun khzFormatting() {
        assertEquals("44.1 kHz", FidelityScore.khz(44_100))
        assertEquals("192 kHz", FidelityScore.khz(192_000))
        assertEquals("352.8 kHz", FidelityScore.khz(352_800))
    }

    @Test
    fun dspAndOutputScoresSplitTheDeductions() {
        val r = FidelityScore.evaluate(FidelityScore.Input(
                sourceFormat = "MP3", sourceLossless = false, sourceBitDepth = 16, sourceRate = 44_100,
                appOutputRate = 48_000, deviceRate = 48_000, outputBitDepth = 16,
                dspEffects = listOf("EQ", "Reverb"), gainApplied = true, outputLatencyMs = 80))
        assertEquals(100 - 6 - 2, r.dspScore)
        assertEquals(100 - 20 - 10, r.outputScore)
        assertEquals(100 - 8 - 30, r.score)
        assertEquals("DSP 0 ms · output 80 ms", r.latency)
    }
}
