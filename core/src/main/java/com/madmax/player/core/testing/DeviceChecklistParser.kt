package com.madmax.player.core.testing

/**
 * Parses `docs/DEVICE_TESTING_CHECKLIST.md` into structured [DeviceTestSection] and [DeviceTestCase]
 * entries without dropping or rewriting any checkbox item.
 *
 * Pure Kotlin so the parser can be unit-tested directly against the real checklist file.
 */
object DeviceChecklistParser {

    data class Catalog(
            val sections: List<DeviceTestSection>,
            val cases: List<DeviceTestCase>
    )

    private val headingRegex = Regex("""^(#{2,3})\s+(.+?)\s*$""")
    private val checkboxRegex = Regex("""^\s*-\s+\[[ xX]\]\s+(.+?)\s*$""")
    private val numberedPrefixRegex = Regex("""^(\d+[a-z]?)\.\s*(.*)$""")

    fun parse(markdown: String): Catalog {
        val sections = mutableListOf<DeviceTestSection>()
        val cases = mutableListOf<DeviceTestCase>()

        var currentSectionId = "S00"
        var currentSectionTitle = "General"
        var currentSectionCaseCount = 0
        var subCounter = 0

        fun flushSection() {
            if (currentSectionCaseCount > 0) {
                sections.add(DeviceTestSection(currentSectionId, currentSectionTitle, currentSectionCaseCount))
            }
        }

        var sectionIndex = 0
        for (rawLine in markdown.lineSequence()) {
            val headingMatch = headingRegex.matchEntire(rawLine)
            if (headingMatch != null) {
                flushSection()
                val title = headingMatch.groupValues[2].trim()
                val numMatch = numberedPrefixRegex.matchEntire(title)
                currentSectionId = if (numMatch != null) {
                    "S" + numMatch.groupValues[1].padStart(2, '0')
                } else {
                    sectionIndex++
                    "SN${sectionIndex.toString().padStart(2, '0')}"
                }
                currentSectionTitle = title
                currentSectionCaseCount = 0
                subCounter = 0
                continue
            }

            val cbMatch = checkboxRegex.matchEntire(rawLine)
            if (cbMatch != null) {
                val fullText = cbMatch.groupValues[1].trim()
                subCounter++
                currentSectionCaseCount++
                val id = "$currentSectionId-${subCounter.toString().padStart(3, '0')}"
                val lower = (currentSectionTitle + " " + fullText).lowercase()
                val isDsdOrDop = lower.contains("dop") || lower.contains("native dsd") || lower.contains("dsd remaster")
                val hardware = when {
                    lower.contains("usb dac") || lower.contains("usb exclusive") || lower.contains("usb-c") -> "USB DAC"
                    lower.contains("bluetooth") || lower.contains("ldac") || lower.contains("aptx") -> "Bluetooth"
                    lower.contains("wired") || lower.contains("3.5 mm") || lower.contains("headset") -> "Wired headset"
                    else -> ""
                }
                val type = when {
                    lower.contains("signal test") -> DeviceTestType.AUTOMATED
                    hardware.isNotEmpty() || isDsdOrDop -> DeviceTestType.HARDWARE
                    else -> DeviceTestType.MANUAL
                }
                val shortTitle = summarizeTitle(fullText)
                cases.add(DeviceTestCase(
                        id = id,
                        sectionId = currentSectionId,
                        sectionTitle = currentSectionTitle,
                        title = shortTitle,
                        instructions = fullText,
                        testType = type,
                        requiresSafetyWarning = isDsdOrDop,
                        requiredHardware = hardware
                ))
            }
        }
        flushSection()
        return Catalog(sections, cases)
    }

    private fun summarizeTitle(text: String): String {
        val cleaned = text
                .replace("**", "")
                .replace("`", "")
                .trim()
        val cut = cleaned.indexOfAny(charArrayOf('—', ':', '.'))
        val candidate = if (cut in 12..88) cleaned.substring(0, cut).trim() else cleaned
        return if (candidate.length > 88) candidate.substring(0, 85).trimEnd() + "…" else candidate
    }
}
