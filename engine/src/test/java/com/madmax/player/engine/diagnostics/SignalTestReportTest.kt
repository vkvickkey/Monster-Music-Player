package com.madmax.player.engine.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalTestReportTest {

    @Test
    fun labelsSayPassFailOrInfo() {
        assertEquals("PASS · EQ: +6.00 dB (limit)", SignalTest.Result("EQ", "+6.00 dB", true, "limit").label())
        assertEquals("FAIL · DSP: could not start", SignalTest.Result("DSP", "could not start", false, "").label())
        assertEquals("INFO · Latency: 72 samples", SignalTest.Result("Latency", "72 samples", null, "").label())
    }

    @Test
    fun theReportCountsFailuresAndNeverCallsReadingsPasses() {
        val ok = listOf(SignalTest.Result("A", "1", true, ""), SignalTest.Result("B", "2", null, ""))
        assertTrue(SignalTest.toText(ok).endsWith("All checks passed."))
        val bad = ok + SignalTest.Result("C", "3", false, "")
        assertTrue(SignalTest.toText(bad).endsWith("1 check(s) failed."))
        assertTrue(SignalTest.toText(bad).contains("INFO · B: 2"))
    }
}
