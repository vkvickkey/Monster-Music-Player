package com.madmax.player.preferences

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class OutputSinkSelectionTest {

    private fun source(): String {
        val rel = "src/main/java/com/madmax/player/preferences/AudioPreferences.kt"
        return listOf(File(rel), File("preferences/$rel")).first { it.isFile }
            .readText().replace("\r\n", "\n")
    }

    @Test
    fun getOutputSinkReadsSavedPreferenceWithOpenSlDefault() {
        val src = source()
        val body = src.substringAfter("fun getOutputSink(): Int {").substringBefore("\n    }")
        assertTrue(body, body.contains("getInt(OUTPUT_SINK, SINK_OPENSL)"))
        assertFalse(body, body.contains("return SINK_OPENSL"))
    }

    @Test
    fun setOutputSinkPersistsTheSelectedValue() {
        val src = source()
        val body = src.substringAfter("fun setOutputSink(sink: Int) {").substringBefore("\n    }")
        assertTrue(body, body.contains("putInt(OUTPUT_SINK, valid)"))
    }

    @Test
    fun outputHelpersDeriveFromTheSelectedSink() {
        val src = source()
        assertTrue(src, src.contains("fun isAaudioEnabled(): Boolean = getOutputSink() == SINK_AAUDIO"))
        assertTrue(src, src.contains("fun isOboeEnabled(): Boolean = getOutputSink() == SINK_OBOE"))
        assertTrue(src, src.contains("fun isOpenSlEnabled(): Boolean = getOutputSink() == SINK_OPENSL"))
        assertTrue(src, src.contains("fun isDirectOutputSelected(): Boolean = isAaudioEnabled() || isOboeEnabled() || isOpenSlEnabled()"))
    }
}
