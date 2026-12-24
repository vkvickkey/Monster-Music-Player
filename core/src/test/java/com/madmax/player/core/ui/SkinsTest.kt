package com.madmax.player.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkinsTest {

    @Test
    fun proximaSkinUsesItsOwnPlayerAndPowerampKeepsTheChosenOne() {
        assertEquals(Skins.PLAYER_PROXIMA, Skins.playerStyle(Skins.SKIN_PROXIMA, chosenStyle = 3))
        assertEquals(3, Skins.playerStyle(Skins.SKIN_POWERAMP, chosenStyle = 3))
        assertEquals(4, Skins.playerStyle(99, chosenStyle = 4))   // unknown skin: Poweramp-style
        assertEquals(Skins.SKIN_POWERAMP, Skins.skinOrDefault(7))
    }

    @Test
    fun switchingSkinMovesTheBackgroundBetweenBlurAndGradientButKeepsPlain() {
        assertEquals(PlayerBackdrop.STYLE_GRADIENT, Skins.backdropAfterSwitch(Skins.SKIN_PROXIMA, PlayerBackdrop.STYLE_BLUR))
        assertEquals(PlayerBackdrop.STYLE_BLUR, Skins.backdropAfterSwitch(Skins.SKIN_POWERAMP, PlayerBackdrop.STYLE_GRADIENT))
        assertEquals(PlayerBackdrop.STYLE_PLAIN, Skins.backdropAfterSwitch(Skins.SKIN_PROXIMA, PlayerBackdrop.STYLE_PLAIN))
    }

    @Test
    fun artColourPicksTheVividColourNotTheGreyBackground() {
        val grey = 0xFF808080.toInt()
        val red = 0xFFE53935.toInt()
        val pixels = IntArray(100) { if (it < 70) grey else red }
        assertEquals(red, ArtColor.pick(pixels, fallback = 0))
    }

    @Test
    fun allGreyOrEmptyArtFallsBackOrUsesTheAverage() {
        assertEquals(123, ArtColor.pick(IntArray(0), fallback = 123))
        val c = ArtColor.pick(IntArray(10) { 0xFF404040.toInt() }, fallback = 0)
        assertEquals(0xFF404040.toInt(), c)
        assertTrue(ArtColor.pick(IntArray(10) { 0 }, fallback = 5) == 5)   // fully transparent
    }
}
