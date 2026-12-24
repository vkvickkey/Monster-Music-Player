package com.madmax.player.core.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerBackdropTest {
    @Test
    fun strengthMapsToBlurRadiusAndBadValuesFallBack() {
        assertEquals(24, PlayerBackdrop.blurRadius(PlayerBackdrop.STRENGTH_LIGHT))
        assertEquals(64, PlayerBackdrop.blurRadius(PlayerBackdrop.STRENGTH_MEDIUM))
        assertEquals(110, PlayerBackdrop.blurRadius(PlayerBackdrop.STRENGTH_STRONG))
        assertEquals(64, PlayerBackdrop.blurRadius(42))
        assertEquals(PlayerBackdrop.STYLE_BLUR, PlayerBackdrop.styleOrDefault(9))
        assertEquals(PlayerBackdrop.STYLE_PLAIN, PlayerBackdrop.styleOrDefault(PlayerBackdrop.STYLE_PLAIN))
    }
}
