package com.madmax.player.repository.sort

/**
 * Sort keys for library names (artists, album artists, albums, composers).
 *
 * With [ignoreArticles] on, a leading English article ("The", "A", "An") is skipped, so
 * "The Beatles" sorts under B. The article is only removed when a word follows it, so
 * "The", "A-ha" and "Theory" are unchanged. With it off, the key is the plain lower-case
 * name, the same key MadMax used before this option existed.
 *
 * Pure Kotlin so it can be unit-tested on the JVM.
 */
object SortKey {

    private val ARTICLES = arrayOf("the ", "an ", "a ")

    fun of(name: String?, ignoreArticles: Boolean): String? {
        if (name == null) return null
        val lower = name.lowercase()
        if (!ignoreArticles) return lower
        val trimmed = lower.trim()
        for (article in ARTICLES) {
            if (trimmed.startsWith(article)) {
                val rest = trimmed.substring(article.length).trimStart()
                if (rest.isNotEmpty()) return rest
            }
        }
        return trimmed
    }
}
