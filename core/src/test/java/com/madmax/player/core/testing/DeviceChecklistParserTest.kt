package com.madmax.player.core.testing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceChecklistParserTest {

    @Test
    fun parsesSectionsCheckboxesTypesAndSafetyWarnings() {
        val sample = """
            # MadMax device testing checklist
            ## 0. Build
            - [ ] App launches cleanly without crash.
            - [x] Version number shows in About.
            ## 17. DSD: PCM and DoP
            - [ ] Enable DoP on USB DAC: confirm safe level.
            ### Signal test (any output)
            - [ ] Run signal test and verify THD+N.
        """.trimIndent()

        val catalog = DeviceChecklistParser.parse(sample)
        assertEquals(3, catalog.sections.size)
        assertEquals(4, catalog.cases.size)
        assertEquals("S00-001", catalog.cases[0].id)
        assertEquals("S00-002", catalog.cases[1].id)
        assertEquals(DeviceTestType.MANUAL, catalog.cases[0].testType)
        assertFalse(catalog.cases[0].requiresSafetyWarning)

        val dop = catalog.cases[2]
        assertEquals("S17-001", dop.id)
        assertTrue(dop.requiresSafetyWarning)
        assertEquals(DeviceTestType.HARDWARE, dop.testType)
        assertEquals("USB DAC", dop.requiredHardware)

        val sig = catalog.cases[3]
        assertEquals(DeviceTestType.AUTOMATED, sig.testType)
    }
}
