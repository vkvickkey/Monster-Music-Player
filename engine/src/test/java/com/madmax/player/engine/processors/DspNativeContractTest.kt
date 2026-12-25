package com.madmax.player.engine.processors

import com.madmax.player.shared.models.ParsedBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The Kotlin side and dsp-engine.h share numbers (filter shapes, processing stages) across JNI.
 * Nothing checks them at build time, so these tests read the header and compare.
 */
class DspNativeContractTest {

    private val header: String by lazy {
        val candidates = listOf(
                File("src/main/jni/dsp/dsp-engine.h"),
                File("engine/src/main/jni/dsp/dsp-engine.h"))
        candidates.first { it.isFile }.readText()
    }

    private fun constant(name: String): Int {
        val m = Regex("""static constexpr int $name = (\d+)""").find(header)
                ?: throw AssertionError("$name not found in dsp-engine.h")
        return m.groupValues[1].toInt()
    }

    @Test
    fun `filter shapes match the native engine`() {
        assertEquals(constant("kPeqTypePeaking"), ParsedBand.TYPE_PEAKING)
        assertEquals(constant("kPeqTypeLowShelf"), ParsedBand.TYPE_LOW_SHELF)
        assertEquals(constant("kPeqTypeHighShelf"), ParsedBand.TYPE_HIGH_SHELF)
        assertEquals(constant("kPeqTypeLowPass"), ParsedBand.TYPE_LOW_PASS)
        assertEquals(constant("kPeqTypeHighPass"), ParsedBand.TYPE_HIGH_PASS)
        assertEquals(constant("kPeqTypeBandPass"), ParsedBand.TYPE_BAND_PASS)
        assertEquals(constant("kPeqTypeNotch"), ParsedBand.TYPE_NOTCH)
        assertEquals(constant("kPeqTypeAllPass"), ParsedBand.TYPE_ALL_PASS)
    }

    @Test
    fun `processing stages match the native engine`() {
        assertEquals(constant("kDspStageMain"), DspProcessor.STAGE_MAIN)
        assertEquals(constant("kDspStageFinish"), DspProcessor.STAGE_FINISH)
        assertEquals(DspProcessor.STAGE_MAIN or DspProcessor.STAGE_FINISH, DspProcessor.STAGE_ALL)
    }

    @Test
    fun `all-pass has no gain of its own, shelves and peaks do`() {
        assertTrue(ParsedBand.isGainless(ParsedBand.TYPE_ALL_PASS))
        assertTrue(ParsedBand.isGainless(ParsedBand.TYPE_NOTCH))
        assertTrue(ParsedBand.isGainless(ParsedBand.TYPE_LOW_PASS))
        assertFalse(ParsedBand.isGainless(ParsedBand.TYPE_PEAKING))
        assertFalse(ParsedBand.isGainless(ParsedBand.TYPE_LOW_SHELF))
        assertFalse(ParsedBand.isGainless(ParsedBand.TYPE_HIGH_SHELF))
    }

    @Test
    fun `all-pass survives packing with a channel`() {
        val packed = ParsedBand.packType(ParsedBand.TYPE_ALL_PASS, ParsedBand.CHANNEL_RIGHT)
        assertEquals(ParsedBand.TYPE_ALL_PASS, ParsedBand.shapeOf(packed))
        assertEquals(ParsedBand.CHANNEL_RIGHT, ParsedBand.channelOf(packed))
    }
}
