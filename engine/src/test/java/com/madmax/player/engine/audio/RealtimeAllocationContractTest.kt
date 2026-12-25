package com.madmax.player.engine.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Roadmap R2: nothing on the mixer thread allocates per block. A JVM test can't watch the phone's
 * heap, so these read the sources and fail if a removed per-block allocation comes back.
 */
class RealtimeAllocationContractTest {

    private fun source(path: String): String =
        listOf(File(path), File("engine/$path")).first { it.isFile }.readText().replace("\r\n", "\n")

    /**
     * The body of [fn]: from its name to its closing brace, which is a `}` alone at column 0 in
     * C++ and at column 4 for a Kotlin class member.
     */
    private fun body(src: String, fn: String, kotlinMember: Boolean = false): String {
        val at = src.indexOf(fn)
        assertTrue("$fn not found", at >= 0)
        val end = src.indexOf(if (kotlinMember) "\n    }\n" else "\n}\n", at)
        return withoutComments(src.substring(at, if (end < 0) src.length else end))
    }

    /** Code only: the comments name the calls that were removed. */
    private fun withoutComments(code: String): String =
        code.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "").replace(Regex("""//[^\n]*"""), "")

    @Test
    fun nativeWritesAndTheVisualizerNeverCopyJavaArrays() {
        // GetFloatArrayElements copies a movable array into newly allocated memory on ART.
        for ((path, fn) in listOf(
                "src/main/jni/aaudio/aaudio-player.cpp" to "_nativeAaudioWrite(",
                "src/main/jni/oboe/oboe-player.cpp" to "_nativeOboeWrite(",
                "src/main/jni/usb_driver/madmax_usb_dac.cpp" to "_nativePushPcm(",
                "src/main/jni/dsp/visualizer-fft.cpp" to "_nativeProcessInto(")) {
            val b = body(source(path), fn)
            assertFalse("$fn copies the Java array again", b.contains("ArrayElements"))
        }
    }

    @Test
    fun bufferInfoFillsTheCallersArray() {
        for (path in listOf("src/main/jni/aaudio/aaudio-player.cpp", "src/main/jni/oboe/oboe-player.cpp")) {
            val b = body(source(path), "ReadBufferInfo(")
            assertFalse("$path allocates a new array for buffer info", b.contains("NewIntArray"))
        }
    }

    @Test
    fun theChainInputIsReadWithoutViewsAndOnlyGrows() {
        val b = body(source("src/main/java/com/madmax/player/engine/audio/MadMaxAudioSink.kt"), "private fun toChainInput(", kotlinMember = true)
        assertFalse(b.contains(".slice()"))
        assertFalse(b.contains("asFloatBuffer()"))
        assertTrue("chainInput must be grow-only", b.contains("chainInput.size < totalSamples"))
    }

    @Test
    fun theSpeedStageMakesNoViewPerCall() {
        val b = body(source("src/main/java/com/madmax/player/engine/audio/SpeedStage.kt"), "fun process(", kotlinMember = true)
        // A view is made only when the buffer grows (inputFloats); never one per call.
        assertFalse(b.contains("asFloatBuffer().put(") || b.contains("asFloatBuffer().get("))
        assertTrue(b.contains("inputFloats.put("))
    }

    @Test
    fun resamplerVectorsAreReservedWhenMade() {
        val h = source("src/main/jni/resampler/buffered_resampler.h")
        assertTrue(h.contains("scratch.reserve(") && h.contains("pending.reserve("))
        for (path in listOf("src/main/jni/resampler/soxr_resampler.cpp", "src/main/jni/resampler/swr_resampler.cpp")) {
            assertTrue("$path must reserve tmp", source(path).contains("tmp.reserve("))
        }
    }

    @Test
    fun theUsbFormatIsCachedForThePerBlockDopCheck() {
        val src = source("src/main/java/com/madmax/player/engine/usb/UsbDacDriver.kt")
        // Every native call that changes the reported format must invalidate the cache.
        for (call in listOf("nativeInitUsb(fd", "nativeNegotiateFormat(sampleRate", "nativeIdle()\n", "nativeReleaseUsb()\n")) {
            val at = src.indexOf(call)
            assertTrue("$call not found", at >= 0)
            val next = src.substring(at, minOf(src.length, at + 200))
            assertTrue("$call must be followed by formatGeneration.incrementAndGet()",
                    next.contains("formatGeneration.incrementAndGet()"))
        }
    }
}
