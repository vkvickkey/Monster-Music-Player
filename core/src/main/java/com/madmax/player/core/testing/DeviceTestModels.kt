package com.madmax.player.core.testing

/**
 * Status of an individual real-device test case.
 * Unit tests passing must NEVER automatically set a real-device test to [PASS].
 */
enum class DeviceTestStatus(val label: String) {
    NOT_TESTED("Pending"),
    PASS("PASS"),
    FAIL("FAIL"),
    BLOCKED("BLOCKED"),
    NOT_SUPPORTED("N/A")
}

/** How a test case is executed on a physical Android device. */
enum class DeviceTestType(val label: String) {
    MANUAL("Manual"),
    HARDWARE("Hardware"),
    AUTOMATED("Automated")
}

data class DeviceTestSection(
        val id: String,
        val title: String,
        val caseCount: Int
)

data class DeviceTestCase(
        val id: String,
        val sectionId: String,
        val sectionTitle: String,
        val title: String,
        val instructions: String,
        val testType: DeviceTestType,
        val requiresSafetyWarning: Boolean = false,
        val requiredHardware: String = ""
)

data class DeviceTestResult(
        val testCaseId: String,
        val deviceFingerprint: String,
        val status: DeviceTestStatus,
        val actualResult: String = "",
        val notes: String = "",
        val testedAtMs: Long = 0L,
        val appVersion: String = "",
        val androidVersion: String = ""
)

data class DeviceTestSummary(
        val total: Int,
        val passed: Int,
        val failed: Int,
        val blocked: Int,
        val notSupported: Int,
        val pending: Int,
        val lastTestedAtMs: Long
) {
    val verifiedPercent: Int
        get() = if (total <= 0) 0 else ((passed * 100.0) / total).toInt().coerceIn(0, 100)

    companion object {
        fun compute(cases: List<DeviceTestCase>, results: Map<String, DeviceTestResult>): DeviceTestSummary {
            var passed = 0
            var failed = 0
            var blocked = 0
            var notSupported = 0
            var pending = 0
            var lastAt = 0L
            for (c in cases) {
                val r = results[c.id]
                if (r != null && r.testedAtMs > lastAt) lastAt = r.testedAtMs
                when (r?.status ?: DeviceTestStatus.NOT_TESTED) {
                    DeviceTestStatus.PASS -> passed++
                    DeviceTestStatus.FAIL -> failed++
                    DeviceTestStatus.BLOCKED -> blocked++
                    DeviceTestStatus.NOT_SUPPORTED -> notSupported++
                    DeviceTestStatus.NOT_TESTED -> pending++
                }
            }
            return DeviceTestSummary(cases.size, passed, failed, blocked, notSupported, pending, lastAt)
        }
    }
}
