package com.madmax.player.engine.output

import com.madmax.player.engine.output.AudioAutoConfig.OutputKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioAutoConfigTest {

    private fun input(
            kind: OutputKind,
            rates: IntArray = IntArray(0),
            highRes: Boolean = false,
            bitPerfect: Boolean = false,
            usb: Boolean = false,
            dsp: Boolean = false,
            mixer: Int = 0
    ) = AudioAutoConfig.Input(kind, rates, highRes, bitPerfect, usb, dsp, mixerRate = mixer)

    @Test
    fun bluetoothIsFixedToThePhoneMixerRateSoMadMaxResamples() {
        val r = AudioAutoConfig.recommend(
                input(OutputKind.BLUETOOTH, intArrayOf(44_100, 48_000), mixer = 48_000))
        assertEquals(48_000, r.settings.outputSampleRate)
        assertEquals(false, r.settings.gaplessRateSwitch)
        assertTrue(r.reasons.any { it.contains("SoX") })
    }

    @Test
    fun speakerWithNoRateListUsesTheMixerRate() {
        val s = AudioAutoConfig.recommend(input(OutputKind.SPEAKER, mixer = 48_000)).settings
        assertEquals(48_000, s.outputSampleRate)
    }

    @Test
    fun wiredAndUsbStillFollowTheTrackWhateverTheMixerRate() {
        val rates = intArrayOf(44_100, 48_000, 96_000)
        assertEquals(SampleRatePolicy.FOLLOW_TRACK,
                AudioAutoConfig.recommend(input(OutputKind.WIRED, rates, mixer = 48_000)).settings.outputSampleRate)
        assertEquals(SampleRatePolicy.FOLLOW_TRACK,
                AudioAutoConfig.recommend(input(OutputKind.USB, rates, highRes = true, mixer = 48_000)).settings.outputSampleRate)
    }

    @Test
    fun speakerWithOneRateIsFixedTo16BitWithDither() {
        val s = AudioAutoConfig.recommend(input(OutputKind.SPEAKER, intArrayOf(48_000))).settings
        assertEquals(48_000, s.outputSampleRate)
        assertEquals(false, s.hiresOutput)
        assertEquals(true, s.dither)
        assertEquals(false, s.bitPerfect)
        assertEquals(false, s.gaplessRateSwitch)
    }

    @Test
    fun hiResBluetoothGetsHiResWithoutRateSwitching() {
        val s = AudioAutoConfig.recommend(
                input(OutputKind.BLUETOOTH, intArrayOf(44_100, 48_000, 96_000), highRes = true)).settings
        assertEquals(SampleRatePolicy.FOLLOW_TRACK, s.outputSampleRate)
        assertEquals(true, s.hiresOutput)
        assertEquals(false, s.dither)
        assertEquals(false, s.gaplessRateSwitch)
        assertEquals(SampleRatePolicy.maskOf(44_100, 48_000, 96_000), s.allowedRatesMask)
    }

    @Test
    fun standardBluetoothStays16BitWithDither() {
        val s = AudioAutoConfig.recommend(
                input(OutputKind.BLUETOOTH, intArrayOf(44_100, 48_000), highRes = false, mixer = 48_000)).settings
        assertEquals(48_000, s.outputSampleRate)
        assertEquals(false, s.hiresOutput)
        assertEquals(true, s.dither)
        assertEquals(false, s.gaplessRateSwitch)
    }

    @Test
    fun usbDacWithManyRatesFollowsTrackInHiResAndBitPerfect() {
        val rates = intArrayOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 32_000)
        val r = AudioAutoConfig.recommend(input(OutputKind.USB, rates, highRes = true, bitPerfect = true))
        val s = r.settings
        assertEquals(SampleRatePolicy.FOLLOW_TRACK, s.outputSampleRate)
        // 32 kHz is not a standard rate, so it is not part of the mask.
        assertEquals(SampleRatePolicy.maskOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000), s.allowedRatesMask)
        assertEquals(true, s.hiresOutput)
        assertEquals(false, s.dither)
        assertEquals(true, s.bitPerfect)
        assertEquals(true, s.gaplessRateSwitch)
        assertEquals(true, s.preferBaseRate)
        assertEquals(AudioAutoConfig.USB_BIT_DEPTH_AUTO, s.usbBitDepth)
        assertTrue(r.reasons.any { it.startsWith("Bit-perfect on") })
    }

    @Test
    fun bitPerfectStaysOffWhenEqualizerOrEffectsAreOn() {
        val r = AudioAutoConfig.recommend(
                input(OutputKind.USB, intArrayOf(44_100, 96_000), highRes = true, bitPerfect = true, dsp = true))
        assertEquals(false, r.settings.bitPerfect)
        assertTrue(r.reasons.any { it.contains("bypass your equalizer") })
    }

    @Test
    fun usbExclusiveDriverFollowsTrackEvenIfOneRateIsReported() {
        val s = AudioAutoConfig.recommend(input(OutputKind.USB, intArrayOf(48_000), usb = true)).settings
        assertEquals(SampleRatePolicy.FOLLOW_TRACK, s.outputSampleRate)
        assertEquals(true, s.hiresOutput)
        assertEquals(true, s.bitPerfect)
    }

    @Test
    fun wiredWithoutRateListFollowsTrackOverAllRates() {
        val s = AudioAutoConfig.recommend(input(OutputKind.WIRED)).settings
        assertEquals(SampleRatePolicy.FOLLOW_TRACK, s.outputSampleRate)
        assertEquals(SampleRatePolicy.ALL_RATES_MASK, s.allowedRatesMask)
        assertEquals(false, s.hiresOutput)
        assertEquals(true, s.dither)
        assertEquals(true, s.gaplessRateSwitch)
    }

    @Test
    fun wiredReportingHighRatesGetsHiRes() {
        val s = AudioAutoConfig.recommend(input(OutputKind.WIRED, intArrayOf(48_000, 96_000, 192_000))).settings
        assertEquals(true, s.hiresOutput)
        assertEquals(false, s.dither)
    }

    @Test
    fun everyDecisionHasAReason() {
        val r = AudioAutoConfig.recommend(input(OutputKind.SPEAKER, intArrayOf(44_100)))
        assertTrue(r.reasons.first().contains("44.1 kHz"))
        assertTrue(r.reasons.size >= 3)
    }
}
