package com.madmax.player.core.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GradientAccentCatalogTest {

    @Test
    fun contains68UniqueOpaqueGradientPresets() {
        assertEquals(68, GradientAccentCatalog.ALL.size)
        val names = GradientAccentCatalog.ALL.map { it.name }
        assertEquals(68, names.distinct().size)
        GradientAccentCatalog.ALL.forEach { preset ->
            assertTrue("blank name", preset.name.isNotBlank())
            assertEquals("primary must be opaque: ${preset.name}", 0xFF000000.toInt(), preset.primaryArgb and 0xFF000000.toInt())
            assertEquals("secondary must be opaque: ${preset.name}", 0xFF000000.toInt(), preset.secondaryArgb and 0xFF000000.toInt())
        }
    }

    @Test
    fun lookupFindsPresetByName() {
        val found = GradientAccentCatalog.findByName("Solar Flare")
        assertNotNull(found)
        assertEquals(0xFFFF512F.toInt(), found?.primaryArgb)
        assertNull(GradientAccentCatalog.findByName("Does Not Exist"))
    }
}
