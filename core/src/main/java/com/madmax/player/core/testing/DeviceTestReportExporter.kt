package com.madmax.player.core.testing

/**
 * Exports real device verification results as Markdown or JSON, with basic path/URI redaction
 * for privacy. Pure Kotlin so export formatting can be unit-tested without Android.
 */
object DeviceTestReportExporter {

    private val pathRegex = Regex("""(/storage/[^\s)]+|content://[^\s)]+|file://[^\s)]+)""")

    fun redact(text: String): String = pathRegex.replace(text, "[path redacted]")

    fun toMarkdown(
            deviceInfo: Map<String, String>,
            cases: List<DeviceTestCase>,
            results: Map<String, DeviceTestResult>,
            exportedAtIso: String
    ): String {
        val summary = DeviceTestSummary.compute(cases, results)
        return buildString {
            append("# MadMax Device Testing Report\n\n")
            append("- **Exported:** ").append(exportedAtIso).append('\n')
            append("- **Verified:** ").append(summary.verifiedPercent).append("% (")
                    .append(summary.passed).append(" / ").append(summary.total).append(" passed)\n")
            append("- **Failed:** ").append(summary.failed).append('\n')
            append("- **Blocked:** ").append(summary.blocked).append('\n')
            append("- **Not Supported:** ").append(summary.notSupported).append('\n')
            append("- **Pending:** ").append(summary.pending).append("\n\n")

            append("## Device Information\n\n")
            for ((k, v) in deviceInfo) {
                append("- **").append(k).append(":** ").append(redact(v)).append('\n')
            }

            append("\n## Recorded Results\n\n")
            val recorded = cases.filter { results.containsKey(it.id) }
            if (recorded.isEmpty()) {
                append("_No device test results recorded yet._\n")
            } else {
                append("| ID | Status | Section | Test | Notes |\n")
                append("|---|---|---|---|---|\n")
                for (c in recorded) {
                    val r = results.getValue(c.id)
                    val notes = redact(listOf(r.actualResult, r.notes).filter { it.isNotBlank() }.joinToString(" · "))
                            .replace("|", "\\|").replace("\n", " ")
                    append("| ").append(c.id)
                            .append(" | ").append(r.status.label)
                            .append(" | ").append(c.sectionId)
                            .append(" | ").append(c.title.replace("|", "\\|"))
                            .append(" | ").append(notes)
                            .append(" |\n")
                }
            }
        }
    }

    fun toJson(
            deviceInfo: Map<String, String>,
            cases: List<DeviceTestCase>,
            results: Map<String, DeviceTestResult>,
            exportedAtIso: String
    ): String {
        val summary = DeviceTestSummary.compute(cases, results)
        fun esc(s: String): String = buildString {
            append('"')
            for (ch in redact(s)) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch < ' ') append(String.format("\\u%04x", ch.code)) else append(ch)
                }
            }
            append('"')
        }
        return buildString {
            append("{\n")
            append("  \"exportedAt\": ").append(esc(exportedAtIso)).append(",\n")
            append("  \"summary\": {\n")
            append("    \"total\": ").append(summary.total).append(",\n")
            append("    \"passed\": ").append(summary.passed).append(",\n")
            append("    \"failed\": ").append(summary.failed).append(",\n")
            append("    \"blocked\": ").append(summary.blocked).append(",\n")
            append("    \"notSupported\": ").append(summary.notSupported).append(",\n")
            append("    \"pending\": ").append(summary.pending).append(",\n")
            append("    \"verifiedPercent\": ").append(summary.verifiedPercent).append("\n")
            append("  },\n")
            append("  \"device\": {\n")
            deviceInfo.entries.forEachIndexed { idx, (k, v) ->
                append("    ").append(esc(k)).append(": ").append(esc(v))
                if (idx < deviceInfo.size - 1) append(',')
                append('\n')
            }
            append("  },\n")
            append("  \"results\": [\n")
            val entries = cases.mapNotNull { c -> results[c.id]?.let { c to it } }
            entries.forEachIndexed { idx, (c, r) ->
                append("    {\"id\": ").append(esc(c.id))
                        .append(", \"sectionId\": ").append(esc(c.sectionId))
                        .append(", \"status\": ").append(esc(r.status.name))
                        .append(", \"actual\": ").append(esc(r.actualResult))
                        .append(", \"notes\": ").append(esc(r.notes))
                        .append(", \"testedAtMs\": ").append(r.testedAtMs)
                        .append(", \"appVersion\": ").append(esc(r.appVersion))
                        .append('}')
                if (idx < entries.size - 1) append(',')
                append('\n')
            }
            append("  ]\n")
            append("}\n")
        }
    }
}
