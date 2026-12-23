package com.madmax.player.core.library

import org.junit.Assert.assertEquals
import org.junit.Test

class MixSizeTest {

    @Test
    fun coerceKeepsKnownSizesAndDefaultsTheRest() {
        assertEquals(200, MixSize.coerce(7))
        assertEquals(50, MixSize.coerce(50))
        assertEquals(200, MixSize.DEFAULT)
    }
}
