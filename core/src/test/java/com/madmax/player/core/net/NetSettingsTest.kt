package com.madmax.player.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NetSettingsTest {

    @Test
    fun serverIsNormalized() {
        assertEquals(NetSettings.DEFAULT_LYRICS_SERVER, NetSettings.normalizeServer("  "))
        assertEquals("https://lrclib.example.org", NetSettings.normalizeServer("lrclib.example.org/"))
        assertEquals("http://192.168.1.5:3000", NetSettings.normalizeServer("http://192.168.1.5:3000"))
        assertEquals("https://example.org/lrclib", NetSettings.normalizeServer("HTTPS://example.org/lrclib/"))
    }

    @Test
    fun badServersAreRefused() {
        assertNull(NetSettings.normalizeServer("ftp://example.org"))
        assertNull(NetSettings.normalizeServer("https://"))
        assertNull(NetSettings.normalizeServer("https://exa mple.org"))
        assertNull(NetSettings.normalizeServer("https://example.org:99999"))
        assertNull(NetSettings.normalizeServer("https://example.org/?q=1"))
        assertNull(NetSettings.normalizeServer("https://bad..host"))
    }

    @Test
    fun userAgentIsCleaned() {
        assertEquals(NetSettings.DEFAULT_STREAM_USER_AGENT, NetSettings.cleanUserAgent(null))
        assertEquals(NetSettings.DEFAULT_STREAM_USER_AGENT, NetSettings.cleanUserAgent(" \n "))
        assertEquals("Radio/1.0", NetSettings.cleanUserAgent("Radio/1.0\r\n"))
        assertEquals(NetSettings.MAX_USER_AGENT_LENGTH, NetSettings.cleanUserAgent("a".repeat(500)).length)
    }
}
