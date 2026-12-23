package com.madmax.player.core.eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeadphoneProfileMatcherTest {

    private val profiles = listOf("Apple AirPods Max", "Apple AirPods Pro", "Sony WH-1000XM4", "AKG K712 Pro")

    @Test
    fun matchesTheModelInsideTheDeviceName() {
        assertEquals("Sony WH-1000XM4", HeadphoneProfileMatcher.bestMatch("WH-1000XM4", profiles))
        assertEquals("Apple AirPods Max", HeadphoneProfileMatcher.bestMatch("Jane's AirPods Max", profiles))
        assertEquals("Apple AirPods Pro", HeadphoneProfileMatcher.bestMatch("AirPods Pro", profiles))
    }

    @Test
    fun noMatchForOtherModelsOrEmptyNames() {
        assertNull(HeadphoneProfileMatcher.bestMatch("AirPods", profiles))
        assertNull(HeadphoneProfileMatcher.bestMatch("WH-1000XM5", profiles))
        assertNull(HeadphoneProfileMatcher.bestMatch("", profiles))
        assertNull(HeadphoneProfileMatcher.bestMatch(null, profiles))
    }
}
