package com.madmax.player.engine.audio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MadMaxAudioSinkRoutingContractTest {

    private fun source(): String {
        val rel = "src/main/java/com/madmax/player/engine/audio/MadMaxAudioSink.kt"
        return listOf(File(rel), File("engine/$rel")).first { it.isFile }
            .readText().replace("\r\n", "\n")
    }

    @Test
    fun activeSinkTypeIsDerivedFromTheActualSinkAfterFallback() {
        val src = source()
        assertTrue(src, src.contains("private fun sinkTypeOf(sink: InternalSink): SinkType"))
        val assignments = Regex("activeSinkType = ([^\\n]+)").findAll(src).map { it.groupValues[1].trim() }.toList()
        assertTrue(assignments.toString(), assignments.all {
            it == "sinkTypeOf(activeSink)" || it == "SinkType.DEFAULT" || it == "SinkType.USB"
        })
    }

    @Test
    fun targetSinkTypeHonorsRuntimeBackendSupport() {
        val src = source()
        assertTrue(src, src.contains("OutputBackendSupport.resolve(AudioPreferences.getOutputSink())"))
    }

    @Test
    fun nativeStreamInitFailureDoesNotClaimNativeRoute() {
        val src = source()
        assertTrue(src, src.contains("isAAudioStreamActive = false\n                activeApiName = \"AudioTrack (fallback)\"\n                DefaultSinkWrapper()"))
        assertTrue(src, src.contains("isOboeStreamActive = false\n                activeApiName = \"AudioTrack (fallback)\"\n                DefaultSinkWrapper()"))
        assertFalse(src, src.contains("activeSinkType = targetType"))
    }

    @Test
    fun usbLatencyUsesMeasuredBufferedDepth() {
        val src = source()
        assertTrue(src, src.contains("private fun measuredUsbLatencyUs(driver: UsbDacDriver, fallbackUs: Long): Long"))
        assertTrue(src, src.contains("driver.getBufferedLatencyUs().takeIf { it > 0L } ?: fallbackUs"))
        assertFalse(src, src.contains("200_000L // ~200ms estimate for USB isochronous pipeline"))
        assertFalse(src, src.contains("50_000L // 50ms estimated USB latency"))
        assertFalse(src, src.contains("200 // USB pipeline depth estimate"))

        val driver = listOf(
            File("src/main/java/com/madmax/player/engine/usb/UsbDacDriver.kt"),
            File("engine/src/main/java/com/madmax/player/engine/usb/UsbDacDriver.kt")
        ).first { it.isFile }.readText().replace("\r\n", "\n")
        assertTrue(driver, driver.contains("fun getBufferedLatencyUs(): Long"))
        assertTrue(driver, driver.contains("private external fun nativeGetBufferedLatencyUs(): Long"))

        val isoCpp = listOf(
            File("src/main/jni/usb_driver/usb_iso_stream.cpp"),
            File("engine/src/main/jni/usb_driver/usb_iso_stream.cpp")
        ).first { it.isFile }.readText().replace("\r\n", "\n")
        assertTrue(isoCpp, isoCpp.contains("(pendingUrbs * PACKETS_PER_URB * static_cast<int64_t>(sampleRate_)) / packetsPerSecond_"))
    }

    @Test
    fun switchingBackendsClearsStaleRouteFlagsAndLabels() {
        val src = source()
        val defaultBranch = src.substringAfter("SinkType.DEFAULT -> {").substringBefore("SinkType.AAUDIO -> {")
        assertTrue(defaultBranch, defaultBranch.contains("isAAudioStreamActive = false"))
        assertTrue(defaultBranch, defaultBranch.contains("isOboeStreamActive = false"))
        assertTrue(defaultBranch, defaultBranch.contains("activeApiName = \"AudioTrack\""))
        val aaudioBranch = src.substringAfter("SinkType.AAUDIO -> {").substringBefore("SinkType.OBOE -> {")
        assertTrue(aaudioBranch, aaudioBranch.contains("isOboeStreamActive = false"))
        val oboeBranch = src.substringAfter("SinkType.OBOE -> {").substringBefore("SinkType.USB -> {")
        assertTrue(oboeBranch, oboeBranch.contains("isAAudioStreamActive = false"))
        val usbBranch = src.substringAfter("SinkType.USB -> {").substringBefore("/**\n     * Tears down")
        assertTrue(usbBranch, usbBranch.contains("isAAudioStreamActive = false"))
        assertTrue(usbBranch, usbBranch.contains("isOboeStreamActive = false"))
    }
}
