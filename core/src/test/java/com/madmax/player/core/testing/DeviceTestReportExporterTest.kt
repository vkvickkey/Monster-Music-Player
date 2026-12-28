package com.madmax.player.core.testing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceTestReportExporterTest {

    @Test
    fun computesSummaryAndExportsRedactedMarkdownAndJson() {
        val cases = listOf(
                DeviceTestCase("S00-001", "S00", "0. Build", "Launch", "Launch cleanly", DeviceTestType.MANUAL),
                DeviceTestCase("S01-001", "S01", "1. Rate", "44.1 -> 48", "Check resampler", DeviceTestType.MANUAL)
        )
        val results = mapOf(
                "S00-001" to DeviceTestResult(
                        testCaseId = "S00-001",
                        deviceFingerprint = "Brand|Model|codename|35",
                        status = DeviceTestStatus.PASS,
                        actualResult = "Opened ok from /storage/emulated/0/Music/a.flac",
                        notes = "Verified manually",
                        testedAtMs = 1000L,
                        appVersion = "1.0",
                        androidVersion = "15"
                )
        )
        val summary = DeviceTestSummary.compute(cases, results)
        assertEquals(2, summary.total)
        assertEquals(1, summary.passed)
        assertEquals(1, summary.pending)
        assertEquals(50, summary.verifiedPercent)

        val md = DeviceTestReportExporter.toMarkdown(mapOf("Model" to "TestPhone"), cases, results, "2026-12-26")
        assertTrue(md.contains("50% (1 / 2 passed)"))
        assertTrue(md.contains("[path redacted]"))
        assertFalse(md.contains("/storage/emulated/0/Music/a.flac"))

        val json = DeviceTestReportExporter.toJson(mapOf("Model" to "TestPhone"), cases, results, "2026-12-26")
        assertTrue(json.contains("\"verifiedPercent\": 50"))
        assertTrue(json.contains("\"status\": \"PASS\""))
        assertFalse(json.contains("/storage/emulated/0/Music/a.flac"))
    }
}
