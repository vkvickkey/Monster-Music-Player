package com.madmax.player.engine.extractors

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Every `external fun` of OpenMptNative (core) has its JNI function in openmpt_jni.cpp (engine).
 * The library is only built when the libopenmpt source is present, so a missing or misnamed
 * function would otherwise first show up as a crash on a phone.
 */
class OpenMptJniContractTest {

    private fun read(vararg candidates: String): String =
            candidates.map(::File).first { it.isFile }.readText()

    @Test
    fun everyExternalHasAJniFunction() {
        val kotlin = read(
                "../core/src/main/java/com/madmax/player/core/openmpt/OpenMptNative.kt",
                "core/src/main/java/com/madmax/player/core/openmpt/OpenMptNative.kt")
        val cpp = read("src/main/jni/openmpt/openmpt_jni.cpp", "engine/src/main/jni/openmpt/openmpt_jni.cpp")
        val names = Regex("""external fun (\w+)\(""").findAll(kotlin).map { it.groupValues[1] }.toList()
        assertTrue("no externals found", names.size >= 10)
        val missing = names.filterNot { cpp.contains("Java_com_madmax_player_core_openmpt_OpenMptNative_$it(") }
        assertTrue("JNI functions missing for $missing", missing.isEmpty())
    }

    @Test
    fun noInternalNatives() {
        // Kotlin mangles internal names on the JVM, so an internal external could never link.
        val kotlin = read(
                "../core/src/main/java/com/madmax/player/core/openmpt/OpenMptNative.kt",
                "core/src/main/java/com/madmax/player/core/openmpt/OpenMptNative.kt")
        assertTrue(!Regex("""internal\s+(@\w+\s+)*external fun""").containsMatchIn(kotlin))
    }
}
