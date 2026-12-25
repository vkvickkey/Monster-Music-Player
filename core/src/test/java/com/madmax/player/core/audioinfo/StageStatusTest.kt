package com.madmax.player.core.audioinfo

import com.madmax.player.core.audioinfo.StageStatus.Input
import com.madmax.player.core.audioinfo.StageStatus.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StageStatusTest {

    private fun state(i: Input, stage: String) = StageStatus.items(i).first { it.stage == stage }

    private val busy = Input(replayGainMode = "track", replayGainDb = -6.2f, preampDb = -3f, eqEnabled = true,
            eqDetail = "graphic, up to 4.0 dB", toneMaxAbsDb = 2f, effects = listOf("Width"), resampleFrom = 44_100,
            resampleTo = 48_000, resamplerName = "SoX (libsoxr)", dvcEnabled = true, dvcActive = true,
            limiterEnabled = true, limiterEngaged = true, ditherEnabled = true, outputBits = 24,
            ditherName = "triangular (TPDF)")

    @Test
    fun everythingOnIsActiveWithWhatItDoes() {
        val items = StageStatus.items(busy)
        assertTrue(items.all { it.state == State.ACTIVE })
        assertEquals("ReplayGain: active · track mode, -6.2 dB", items[0].label())
        assertEquals("Resampler: active · SoX (libsoxr), 44.1 kHz → 48 kHz", items[1].label())
        assertEquals("Dither: active · triangular (TPDF) at 24 bit", items.last().label())
        assertEquals("Equalizer: active · graphic, up to 4.0 dB", items.first { it.stage == "Equalizer" }.label())
    }

    @Test
    fun dopMakesEveryStageImpossibleExceptSettingsThatAreOff() {
        val items = StageStatus.items(busy.copy(dop = true))
        assertTrue(items.all { it.state == State.UNSUPPORTED })
        assertTrue(items.all { it.reason == "DoP must reach the DAC bit for bit" })
    }

    @Test
    fun bitPerfectBypassesProcessingButKeepsTheReason() {
        val i = busy.copy(bitPerfect = true, dvcActive = false, resampleTo = 44_100)
        assertEquals(State.BYPASSED, state(i, "Equalizer").state)
        assertEquals("bit-perfect output", state(i, "Equalizer").reason)
        assertEquals("bit-perfect output: 0 dB", state(i, "ReplayGain").reason)
        assertEquals(State.BYPASSED, state(i, "Digital volume").state)
        assertEquals(State.OFF, state(i, "Resampler").state)
        assertEquals(State.BYPASSED, state(i, "Dither").state)
    }

    @Test
    fun theGlobalBypassSkipsDspButNotVolumeOrReplayGain() {
        val i = busy.copy(dspBypass = true)
        for (s in listOf("Preamp", "Equalizer", "Tone", "Effects", "Limiter")) {
            assertEquals(s, State.BYPASSED, state(i, s).state)
            assertEquals("Bypass all DSP is on", state(i, s).reason)
        }
        assertEquals(State.ACTIVE, state(i, "ReplayGain").state)
        assertEquals(State.ACTIVE, state(i, "Digital volume").state)
        assertEquals(State.ACTIVE, state(i, "Resampler").state)
    }

    @Test
    fun offAndIdleStagesSayWhy() {
        val i = Input(eqEnabled = true, limiterEnabled = true, ditherEnabled = true, outputBits = 0,
                resampleFrom = 48_000, resampleTo = 48_000)
        assertEquals("ReplayGain: off · off in settings", state(i, "ReplayGain").label())
        assertEquals("Resampler: off · track already at 48 kHz", state(i, "Resampler").label())
        assertEquals("Equalizer: active · on, every band at 0 dB (changes nothing)", state(i, "Equalizer").label())
        assertEquals("Limiter: bypassed · nothing in the chain can raise peaks", state(i, "Limiter").label())
        assertEquals("Dither: bypassed · float output: Android converts it", state(i, "Dither").label())
        assertEquals("Digital volume: off · Android's volume is used", state(i, "Digital volume").label())
    }

    @Test
    fun unknownsAreNotDressedUpAsFacts() {
        val i = Input(ditherEnabled = true)
        assertEquals(State.UNKNOWN, state(i, "Dither").state)
        assertEquals(State.UNKNOWN, state(i, "Resampler").state)
        assertEquals(State.BYPASSED, state(i.copy(dvcEnabled = true), "Digital volume").state)
    }
}
