package com.madmax.player.core.eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FxSoundImportTest {

    @Test
    fun utf16AndBomFilesDecodeToTheSameText() {
        val text = FxSoundPreset.SIXTY_RS_FAC
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + text.toByteArray(Charsets.UTF_16LE)
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + text.toByteArray(Charsets.UTF_16BE)
        val noBomLe = text.toByteArray(Charsets.UTF_16LE)
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + text.toByteArray()
        for (bytes in listOf(le, be, noBomLe, utf8Bom, text.toByteArray())) {
            val decoded = TextDecode.decode(bytes)
            assertEquals(text, decoded)
            assertNotNull(FxSoundPreset.parse(decoded))
        }
    }

    @Test
    fun defaultOnlyOnAFreshInstallWithNoEffectSettings() {
        assertTrue(FxSoundPreset.shouldApplyDefault(false, true, listOf("theme", "eq_band_0")))
        assertFalse(FxSoundPreset.shouldApplyDefault(true, true, emptyList()))      // already done
        assertFalse(FxSoundPreset.shouldApplyDefault(false, false, emptyList()))    // app update
        assertFalse(FxSoundPreset.shouldApplyDefault(false, true, listOf("effects_loudness_enabled")))
        assertFalse(FxSoundPreset.shouldApplyDefault(false, true, listOf("eq_reverb_decay")))
    }

    @Test
    fun decimalCommaAndPlusSignAreRead() {
        val text = FxSoundPreset.SIXTY_RS_FAC.replace("62.5: CF", "62,5: CF").replace("Band 2\r\n121.5: CF\r\n0: Boost/Cut", "Band 2\r\n121.5: CF\r\n+3: Boost/Cut")
        val p = FxSoundPreset.parse(text)!!
        assertEquals(62.5f, p.bands[0].first, 0.001f)
        assertEquals(3f, p.bands[1].second, 0.001f)
        assertEquals(10, p.bands.size)
    }

    @Test
    fun nameIsFoundAfterLeadingBlankLines() {
        assertEquals("60 RS", FxSoundPreset.parse("\r\n\r\n" + FxSoundPreset.SIXTY_RS_FAC)!!.name)
    }
}
