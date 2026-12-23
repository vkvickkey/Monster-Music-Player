package com.madmax.player.core.net

/**
 * Checks for the network settings the user can type in: the lyrics server and the
 * User-Agent sent with internet radio and other streams.
 */
object NetSettings {

    const val DEFAULT_LYRICS_SERVER = "https://lrclib.net"
    const val DEFAULT_STREAM_USER_AGENT = "MadMax Music Player"
    const val MAX_USER_AGENT_LENGTH = 200

    /**
     * The lyrics server as a base URL (scheme, host, optional port and path, no trailing
     * slash), or null when [input] is not a usable http(s) address. A bare host such as
     * `lrclib.example.org` gets https. Blank means the default server.
     */
    fun normalizeServer(input: String?): String? {
        val raw = input?.trim().orEmpty()
        if (raw.isEmpty()) return DEFAULT_LYRICS_SERVER
        val withScheme = if (raw.contains("://")) raw else "https://$raw"
        val scheme = withScheme.substringBefore("://").lowercase()
        if (scheme != "https" && scheme != "http") return null
        val rest = withScheme.substringAfter("://").trimEnd('/')
        if (rest.isEmpty() || rest.any { it.isWhitespace() || it == '?' || it == '#' }) return null
        val host = rest.substringBefore('/').substringBefore(':')
        if (host.isEmpty() || host.startsWith('.') || host.endsWith('.') || host.contains("..")) return null
        if (!host.all { it.isLetterOrDigit() || it == '.' || it == '-' }) return null
        val port = rest.substringBefore('/').substringAfter(':', "")
        if (port.isNotEmpty() && (port.toIntOrNull() == null || port.toInt() !in 1..65535)) return null
        return "$scheme://$rest"
    }

    /** The User-Agent to send: printable ASCII only, at most [MAX_USER_AGENT_LENGTH]; blank → default. */
    fun cleanUserAgent(input: String?): String {
        val kept = input.orEmpty().filter { it in ' '..'~' }.trim().take(MAX_USER_AGENT_LENGTH)
        return kept.ifEmpty { DEFAULT_STREAM_USER_AGENT }
    }
}
