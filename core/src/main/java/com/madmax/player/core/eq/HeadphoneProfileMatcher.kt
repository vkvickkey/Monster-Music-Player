package com.madmax.player.core.eq

/**
 * Picks the headphone correction profile that best fits the name of the connected output
 * (Bluetooth or USB product name, e.g. "WH-1000XM4" against "Sony WH-1000XM4").
 *
 * Names are split into lower-case words of letters and digits. A profile counts only when every
 * word of its model part (all words but the brand) appears in the device name, so "AirPods" does
 * not match "AirPods Max". The best match is the one with the most matching characters.
 */
object HeadphoneProfileMatcher {

    fun bestMatch(deviceName: String?, profileNames: List<String>): String? {
        if (deviceName.isNullOrBlank()) return null
        val device = words(deviceName).toSet()
        if (device.isEmpty()) return null
        var best: String? = null
        var bestScore = 0
        for (name in profileNames) {
            val profile = words(name)
            if (profile.isEmpty()) continue
            val model = if (profile.size > 1) profile.drop(1) else profile
            if (!model.all { it in device }) continue
            // Extra device words not in the profile (e.g. "max", "pro") make it a different model.
            val extra = device.count { it !in profile && it.any(Char::isLetter) && it.length > 1 && it in MODEL_SUFFIXES }
            if (extra > 0) continue
            val score = profile.filter { it in device }.sumOf { it.length }
            if (score > bestScore) {
                bestScore = score
                best = name
            }
        }
        return best
    }

    internal fun words(s: String): List<String> =
        s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }

    /** Words that turn one model into another ("AirPods" vs "AirPods Pro"). */
    private val MODEL_SUFFIXES = setOf("pro", "max", "mini", "lite", "plus", "ultra", "se")
}
