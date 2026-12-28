package com.madmax.player.engine.processors

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Roadmap R4: the native DSP context is only used by the audio thread. The processor needs the
 * native library, so these read the sources and fail if a UI-facing setter calls native code
 * again, or if a settings group stops being sent.
 */
class DspThreadContractTest {

    private fun source(path: String): String =
        listOf(File(path), File("engine/$path")).first { it.isFile }.readText().replace("\r\n", "\n")

    private val processor by lazy { source("src/main/java/com/madmax/player/engine/processors/NativeDspAudioProcessor.kt") }

    /**
     * A class member's body without comments: from its name to the `}` at column 4 (column 8
     * for a property, whose setter block closes there).
     */
    private fun member(name: String): String {
        val at = processor.indexOf(name)
        assertTrue("$name not found", at >= 0)
        val end = processor.indexOf(if (name.startsWith("var ")) "\n        }\n" else "\n    }\n", at)
        return processor.substring(at, if (end < 0) processor.length else end)
                .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("""//[^\n]*"""), "")
    }

    @Test
    fun uiFacingSettersNeverTouchTheNativeContext() {
        val setters = listOf("fun setEqBands(", "fun setBandGain(", "fun resetEqBands(", "fun setBassDb(",
                "fun setTrebleDb(", "fun setPeqBands(", "fun setToneFrequencies(", "fun setToneQ(",
                "fun setStereoWidth(", "fun setBalance(", "fun setSaturation(", "fun setReverb(",
                "fun setOutputLatency(", "fun setFloat64(", "fun setBassEnhance(", "fun setLoudness(",
                "fun setClarity(", "fun setSpatial(", "fun setLeveler(", "fun setMusicalBalance(", "fun setMonoOutput(",
                "fun setChannelSwap(", "fun setCrossfeed(", "fun setLimiter(", "fun readMeters(",
                "var eqEnabled")
        for (s in setters) {
            assertFalse("$s calls the native DSP from the UI thread", member(s).contains("dspProcessor"))
        }
    }

    @Test
    fun everySettingsGroupIsMarkedAndSent() {
        val groups = Regex("""const val (DIRTY_[A-Z0-9_]+) =""").findAll(processor).map { it.groupValues[1] }.toList()
        assertTrue("no DIRTY_ groups found", groups.size >= 12)
        val sync = member("private fun syncUserParams(")
        for (g in groups) {
            assertTrue("$g is never marked", processor.contains("markDirty($g)"))
            assertTrue("$g is never sent in syncUserParams", sync.contains("and $g != 0"))
        }
        // Both audio-thread entry points send the pending settings before processing.
        assertTrue(member("override fun queueInput(").contains("syncUserParams(dsp)"))
        assertTrue(member("fun processInPlace(\n").contains("syncUserParams(dsp)"))
    }

    @Test
    fun theDspDoesNotKeepTheVisualizersFftContext() {
        val cpp = source("src/main/jni/dsp/dsp-engine.cpp")
        val create = cpp.substring(cpp.indexOf("_nativeDspCreate("), cpp.indexOf("\n}\n", cpp.indexOf("_nativeDspCreate(")))
        assertFalse("the visualizer frees it on resize/reset", create.contains("ctx->fftCtx = fft;"))
        assertTrue(create.contains("ctx->fftCtx = nullptr;"))
    }

    @Test
    fun theHandleIsVolatile() {
        val dsp = source("src/main/java/com/madmax/player/engine/processors/DspProcessor.kt")
        assertTrue(dsp.contains("@Volatile\n    private var nativeHandle"))
    }
}
