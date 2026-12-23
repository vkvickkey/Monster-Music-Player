package com.madmax.player.core.library

/**
 * Name rules for the library lists: which artist / album names count as "unknown", and which
 * separators split an artist tag such as "A feat. B" or "A; B" into several artists.
 * Plain Kotlin so it can be unit tested.
 */
object LibraryNames {

    /** Lower-case names taggers and media scanners use when the real name is missing. */
    private val PLACEHOLDERS = setOf(
            "<unknown>", "[unknown]", "(unknown)", "unknown",
            "unknown artist", "unknown album", "<unknown artist>", "<unknown album>"
    )

    /** True for a missing, blank or placeholder ("<unknown>", "Unknown Artist"...) name. */
    fun isUnknown(name: String?): Boolean {
        val trimmed = name?.trim() ?: return true
        if (trimmed.isEmpty()) return true
        return trimmed.lowercase() in PLACEHOLDERS
    }

    // --------------------------------------------------------------------------------------------- //
    // Artist splitting

    /** Every separator below (the long-standing behaviour). */
    const val SPLIT_ALL = 0

    /** Only symbols: ; , / \ + | and a spaced &. Words like "feat." or "and" do not split. */
    const val SPLIT_SYMBOLS = 1

    /** Only ; and / (common multi-value separators written by taggers). */
    const val SPLIT_SEMICOLON_SLASH = 2

    /** Only ; */
    const val SPLIT_SEMICOLON = 3

    /** Only guest credits: feat., ft., featuring. */
    const val SPLIT_GUESTS = 4

    /** Never split; the whole tag is one artist. */
    const val SPLIT_NONE = 5

    val SPLIT_MODES = intArrayOf(SPLIT_ALL, SPLIT_SYMBOLS, SPLIT_SEMICOLON_SLASH, SPLIT_SEMICOLON, SPLIT_GUESTS, SPLIT_NONE)

    private const val SYMBOLS = "\\s*[;,+/\\\\|]\\s*|\\s+&\\s+"
    private const val GUESTS = "\\s+feat\\.?\\s+|\\s+ft\\.?\\s+|\\s+featuring\\s+"

    /**
     * Words need spaces around them so names like "Lil Nas X" or "A&M" are not cut apart.
     * Same pattern the library has always used for [SPLIT_ALL].
     */
    private const val ALL = SYMBOLS +
            "|\\s+and\\s+|\\s+with\\s+|\\s+w/\\s+|\\s+vs\\.?\\s+|\\s+x\\s+" +
            "|" + GUESTS +
            "|\\s+pres\\.?\\s+|\\s+starring\\s+"

    fun isValidSplitMode(mode: Int): Boolean = mode in SPLIT_MODES

    /**
     * Regular expression (to be used case-insensitively) that splits an artist tag for [mode],
     * or null when tags must not be split. Unknown modes fall back to [SPLIT_ALL].
     */
    fun artistSplitPattern(mode: Int): String? = when (mode) {
        SPLIT_SYMBOLS -> SYMBOLS
        SPLIT_SEMICOLON_SLASH -> "\\s*[;/]\\s*"
        SPLIT_SEMICOLON -> "\\s*;\\s*"
        SPLIT_GUESTS -> GUESTS
        SPLIT_NONE -> null
        else -> ALL
    }

    /** Splits [field] with [regex] (null: no split) into trimmed, non-empty artist names. */
    fun splitArtists(field: String, regex: Regex?): List<String> {
        if (regex == null) {
            val trimmed = field.trim()
            return if (trimmed.isEmpty()) emptyList() else listOf(trimmed)
        }
        return field.split(regex).map { it.trim() }.filter { it.isNotEmpty() }
    }
}
