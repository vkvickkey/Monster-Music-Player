package com.madmax.player.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class UiScaleTest {

    @Test
    fun scalesTheDensity() {
        assertEquals(440, UiScale.scaledDpi(440, 100))
        assertEquals(528, UiScale.scaledDpi(440, 120))
        assertEquals(352, UiScale.scaledDpi(440, 80))
        assertEquals(418, UiScale.scaledDpi(440, 95))
    }

    @Test
    fun unknownPercentMeansDefault() {
        assertEquals(420, UiScale.scaledDpi(420, 37))
        assertEquals(0, UiScale.scaledDpi(0, 120))
    }
}
