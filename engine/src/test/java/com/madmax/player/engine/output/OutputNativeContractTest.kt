package com.madmax.player.engine.output

import com.madmax.player.core.dsp.Dither
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Dither types and the output JNI functions cross into C++ by name and number, which nothing
 * checks at build time (a missing JNI function only fails when the phone calls it). These tests
 * read the sources and compare.
 */
class OutputNativeContractTest {

    private fun source(path: String): String {
        val f = listOf(File(path), File("engine/$path")).first { it.isFile }
        return f.readText()
    }

    private val ditherHeader by lazy { source("src/main/jni/output/dither.h") }

    private fun constant(name: String): Int {
        val m = Regex("""constexpr int $name = (\d+)""").find(ditherHeader)
                ?: throw AssertionError("$name not found in dither.h")
        return m.groupValues[1].toInt()
    }

    @Test
    fun `dither types match the native engine`() {
        assertEquals(constant("kDitherRectangular"), Dither.TYPE_RECTANGULAR)
        assertEquals(constant("kDitherTriangular"), Dither.TYPE_TRIANGULAR)
        assertEquals(constant("kDitherTriangularHighPass"), Dither.TYPE_TRIANGULAR_HIGH_PASS)
        assertEquals(constant("kDitherShapedLipshitz"), Dither.TYPE_SHAPED_LIPSHITZ)
        assertEquals(constant("kDitherShapedFWeighted"), Dither.TYPE_SHAPED_F_WEIGHTED)
        assertEquals(constant("kDitherShapedEWeighted"), Dither.TYPE_SHAPED_E_WEIGHTED)
        assertEquals(constant("kDitherShapedShibata"), Dither.TYPE_SHAPED_SHIBATA)
        assertEquals(constant("kDitherShapedShibataLow"), Dither.TYPE_SHAPED_SHIBATA_LOW)
        assertEquals(constant("kDitherShapedShibataHigh"), Dither.TYPE_SHAPED_SHIBATA_HIGH)
    }

    /** Every `external fun` of [kotlinPath] has a JNI function in one of [nativePaths]. */
    private fun assertJniComplete(kotlinPath: String, jniClass: String, vararg nativePaths: String) {
        val kotlin = source(kotlinPath)
        val native = nativePaths.joinToString("\n") { source(it) }
        val names = Regex("""external fun (\w+)\(""").findAll(kotlin).map { it.groupValues[1] }.toList()
        assertTrue("no externals found in $kotlinPath", names.isNotEmpty())
        for (name in names) {
            assertTrue("$name has no JNI function Java_${jniClass}_$name",
                    native.contains("Java_${jniClass}_$name("))
        }
    }

    @Test
    fun `every output external has a JNI function`() {
        val pkg = "com_madmax_player_engine"
        assertJniComplete("src/main/java/com/madmax/player/engine/processors/AAudioOutputProcessor.kt",
                "${pkg}_processors_AAudioOutputProcessor", "src/main/jni/aaudio/aaudio-player.cpp")
        assertJniComplete("src/main/java/com/madmax/player/engine/processors/OboeOutputProcessor.kt",
                "${pkg}_processors_OboeOutputProcessor", "src/main/jni/oboe/oboe-player.cpp")
        assertJniComplete("src/main/java/com/madmax/player/engine/usb/UsbDacDriver.kt",
                "${pkg}_usb_UsbDacDriver", "src/main/jni/usb_driver/madmax_usb_dac.cpp")
        assertJniComplete("src/main/java/com/madmax/player/engine/processors/DspProcessor.kt",
                "${pkg}_processors_DspProcessor", "src/main/jni/dsp/dsp-engine.cpp")
    }

    @Test
    fun `the writers take the sample count from Kotlin`() {
        // Kotlin passes (handle, buffer, length): the native signature must take the length too.
        for ((path, fn) in listOf(
                "src/main/jni/aaudio/aaudio-player.cpp" to "AAudioOutputProcessor_nativeAaudioWrite",
                "src/main/jni/oboe/oboe-player.cpp" to "OboeOutputProcessor_nativeOboeWrite")) {
            val src = source(path)
            val at = src.indexOf("_$fn(")
            assertTrue("$fn missing", at >= 0)
            val sig = src.substring(at, src.indexOf('{', at))
            assertTrue("$fn must take jint length: $sig", sig.contains("jint length"))
        }
    }
}
