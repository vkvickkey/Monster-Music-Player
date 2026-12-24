package com.madmax.player.core.audioinfo

/**
 * The text of Settings > About > Save diagnostics: device, Audio Info and audio settings, with
 * file paths and content URIs removed so the report can be shared in a bug report.
 */
object DiagnosticsReport {

    const val REMOVED = "[path removed]"

    private val uri = Regex("""\b(content|file)://\S+""")
    private val path = Regex("""(?<![\w.])/(storage|sdcard|mnt|data)/[^\n]*""")

    fun redact(text: String): String = path.replace(uri.replace(text, REMOVED), REMOVED)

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
