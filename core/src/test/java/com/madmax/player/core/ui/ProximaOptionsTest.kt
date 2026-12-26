package com.madmax.player.core.ui

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximaOptionsTest {

    @Test
    fun unknownStoredValuesFallBackToDefaults() {
        assertEquals(ProximaOptions.LAYOUT_ZENITH, ProximaOptions.layoutOrDefault(99))
        assertEquals(ProximaOptions.LAYOUT_LYNX, ProximaOptions.layoutOrDefault(ProximaOptions.LAYOUT_LYNX))
        assertEquals(ProximaOptions.GRADIENT_MEDIUM, ProximaOptions.gradientStrengthOrDefault(9))
        assertEquals(ProximaOptions.DIRECTION_VERTICAL, ProximaOptions.gradientDirectionOrDefault(-1))
        assertEquals(ProximaOptions.CORNERS_MEDIUM, ProximaOptions.artCornersOrDefault(42))
        assertEquals(ProximaOptions.BUTTONS_PLAIN, ProximaOptions.buttonStyleOrDefault(7))
        assertEquals(ProximaOptions.SIZE_LARGE, ProximaOptions.buttonSizeOrDefault(3))
        assertEquals(ProximaOptions.SEEK_LINE, ProximaOptions.seekStyleOrDefault(2))
        assertEquals(ProximaOptions.NAV_FLOATING, ProximaOptions.navStyleOrDefault(5))
        assertEquals(ProximaOptions.ICONS_ROUNDED, ProximaOptions.libraryIconsOrDefault(4))
        // The mini player keeps the app's corners unless the user picks the pill.
        assertEquals(ProximaOptions.MINI_APP, ProximaOptions.miniPlayerOrDefault(3))
    }

    @Test
    fun gradientGetsStrongerStepByStep() {
        val soft = ProximaOptions.gradientMix(ProximaOptions.GRADIENT_SOFT)
        val medium = ProximaOptions.gradientMix(ProximaOptions.GRADIENT_MEDIUM)
        val strong = ProximaOptions.gradientMix(ProximaOptions.GRADIENT_STRONG)
        assertArrayEquals(floatArrayOf(0.62f, 0.28f), medium, 0f) // unchanged look of the first release
        assertTrue(soft[0] < medium[0] && medium[0] < strong[0])
        assertTrue(soft[1] < medium[1] && medium[1] < strong[1])
        assertTrue(strong[0] <= 0.9f) // never pure colour: text stays readable
    }

    @Test
    fun artworkCornersInDp() {
        assertEquals(0f, ProximaOptions.artCornerDp(ProximaOptions.CORNERS_SQUARE), 0f)
        assertEquals(24f, ProximaOptions.artCornerDp(ProximaOptions.CORNERS_MEDIUM), 0f) // matches rounded card spec
        assertTrue(ProximaOptions.artCornerDp(ProximaOptions.CORNERS_SMALL) < 24f)
        assertTrue(ProximaOptions.artCornerDp(ProximaOptions.CORNERS_LARGE) > 24f)
    }

    @Test
    fun buttonStylesDecideShapeAndWhichButtonsGetABackground() {
        assertEquals(1f, ProximaOptions.buttonCornerFactor(ProximaOptions.BUTTONS_CIRCLES), 0f)
        assertTrue(ProximaOptions.buttonCornerFactor(ProximaOptions.BUTTONS_ROUNDED_SQUARES) < 1f)
        assertTrue(ProximaOptions.buttonHasBackground(ProximaOptions.BUTTONS_CIRCLES, isPlay = false))
        assertTrue(ProximaOptions.buttonHasBackground(ProximaOptions.BUTTONS_PLAY_ONLY, isPlay = true))
        assertFalse(ProximaOptions.buttonHasBackground(ProximaOptions.BUTTONS_PLAY_ONLY, isPlay = false))
        assertFalse(ProximaOptions.buttonHasBackground(ProximaOptions.BUTTONS_PLAIN, isPlay = true))
    }

    @Test
    fun buttonSizesScaleDownFromFull() {
        assertEquals(1f, ProximaOptions.buttonScale(ProximaOptions.SIZE_LARGE), 0f) // first release
        assertTrue(ProximaOptions.buttonScale(ProximaOptions.SIZE_SMALL) < ProximaOptions.buttonScale(ProximaOptions.SIZE_MEDIUM))
        assertTrue(ProximaOptions.buttonScale(ProximaOptions.SIZE_MEDIUM) < 1f)
    }
}
