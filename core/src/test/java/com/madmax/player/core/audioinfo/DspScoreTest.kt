package com.madmax.player.core.audioinfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DspScoreTest {

    private val none = DspScore.Input(
            eqActive = false, eqMaxAbsDb = 0f, toneMaxAbsDb = 0f, preampDb = 0f, stereoWidthPercent = 100,
            balance = 0f, limiter = false, resampling = false, replayGainDb = 0f, dvcActive = false,
            systemEffects = false)

    @Test
    fun soundEffectsRaiseTheScore() {
        val one = DspScore.evaluate(none.copy(effects = listOf("Clarity")))
        val four = DspScore.evaluate(none.copy(effects = listOf("Clarity", "Spatial", "Leveler", "Bass")))
        assertTrue(one > 0)
        assertTrue(four > one)
        // Stages counted elsewhere (EQ, limiter, dither ...) are not counted twice.
        assertEquals(0, DspScore.evaluate(none.copy(effects = listOf("EQ", "Dither"))))
    }

    @Test
    fun noProcessingScoresZero() {
        assertEquals(0, DspScore.evaluate(none))
    }

    @Test
    fun aFlatButEnabledEqualizerStillCounts() {
        assertTrue(DspScore.evaluate(none.copy(eqActive = true)) > 0)
    }

    @Test
    fun heavyProcessingScoresOverHalf() {
        val heavy = none.copy(eqActive = true, eqMaxAbsDb = 12f, resampling = true, toneMaxAbsDb = 6f, stereoWidthPercent = 150)
        assertTrue(DspScore.evaluate(heavy) > 50)
    }

    @Test
    fun everythingAtOnceIsCappedAtOneHundred() {
        val all = DspScore.Input(true, 30f, 30f, 12f, 300, 1f, true, true, -12f, true, true)
        assertEquals(100, DspScore.evaluate(all))
    }

    @Test
    fun moreEqGainNeverLowersTheScore() {
        val low = DspScore.evaluate(none.copy(eqActive = true, eqMaxAbsDb = 2f))
        val high = DspScore.evaluate(none.copy(eqActive = true, eqMaxAbsDb = 9f))
        assertTrue(high >= low)
    }
}
