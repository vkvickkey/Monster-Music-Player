package com.madmax.player.core.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class SettingsBackupCodecTest {

    @Test
    fun roundTripKeepsTypesAndValues() {
        val values = mapOf<String, Any?>(
                "flag" to true,
                "count" to 42,
                "big" to Long.MAX_VALUE,
                "gain" to -2.75f,
                "tiny" to 1.0E-7f,
                "name" to "Quote \" backslash \\ newline \n tab \t ünïcode ✓",
                "set" to setOf("b", "a"),
                "ignored" to null
        )
        val decoded = SettingsBackupCodec.decode(SettingsBackupCodec.encode(values))
        assertEquals(values.filterValues { it != null }, decoded)
        assertEquals(Long.MAX_VALUE, decoded["big"])
        assertFalse(decoded.containsKey("ignored"))
    }

    @Test
    fun rejectsOtherJson() = assertRejected("{\"hello\":1}")

    @Test
    fun rejectsNewerFormat() = assertRejected("{\"app\":\"MadMax\",\"format\":99,\"settings\":{}}")

    @Test
    fun rejectsBrokenJson() = assertRejected("{\"app\":\"MadMax\",\"format\":1,\"settings\":{\"a\":")

    @Test
    fun skipsUnknownTypesAndBadValues() {
        val json = "{\"app\":\"MadMax\",\"format\":1,\"settings\":{" +
                "\"a\":{\"type\":\"int\",\"value\":\"x\"}," +
                "\"b\":{\"type\":\"double\",\"value\":\"1\"}," +
                "\"c\":{\"type\":\"int\",\"value\":\"7\"}}}"
        assertEquals(mapOf("c" to 7), SettingsBackupCodec.decode(json))
    }

    private fun assertRejected(json: String) {
        try {
            SettingsBackupCodec.decode(json)
            fail("Expected BackupFormatException")
        } catch (_: SettingsBackupCodec.BackupFormatException) {
        }
    }
}
