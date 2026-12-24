package com.madmax.player.core.audioinfo

/**
 * The text of Settings > About > Save diagnostics: device, Audio Info and audio settings, with
 * file paths and content URIs removed so the report can be shared in a bug report.
 */
object DiagnosticsReport {

    const val REMOVED = "[path removed]"

    /** Any URI or URL (content://, file://, https://user:pass@…?token=…). */
    private val uri = Regex("""\b[a-zA-Z][a-zA-Z0-9+.-]*://\S+""")
    /** URL-encoded paths, as in SAF tree URIs stored in settings. */
    private val encoded = Regex("""\S*%2[Ff]\S*""")
    /** SAF document ids: "primary:Music/…" or an SD card's "1A2B-3C4D:…". */
    private val safId = Regex("""\b(primary|[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}):\S*""")
    private val path = Regex("""/(storage|sdcard|mnt|data)/[^\n]*""")

    fun redact(text: String): String {
        var out = uri.replace(text, REMOVED)
        out = encoded.replace(out, REMOVED)
        out = safId.replace(out, REMOVED)
        return path.replace(out, REMOVED)
    }

    /** "key = value" lines, sorted by key; sets are sorted, strings redacted. */
    fun settingsLines(values: Map<String, Any?>): String = buildString {
        for (key in values.keys.sorted()) {
            val shown = when (val v = values[key]) {
                is Set<*> -> v.map { it.toString() }.sorted().joinToString(", ", "[", "]")
                is String -> redact(v)
                else -> v.toString()
            }
            append(key).append(" = ").append(shown).append('\n')
        }
    }

    fun build(sections: List<Pair<String, String>>): String = buildString {
        append("MadMax diagnostics\n")
        for ((title, body) in sections) {
            append("\n== ").append(title).append(" ==\n")
            append(redact(body).trimEnd('\n')).append('\n')
        }
    }
}
