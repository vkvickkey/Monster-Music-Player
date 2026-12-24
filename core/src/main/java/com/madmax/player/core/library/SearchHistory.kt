package com.madmax.player.core.library

/** Recent searches, newest first, without case-insensitive duplicates. */
object SearchHistory {
    const val MAX = 12
    private const val MIN_LENGTH = 2

    private fun clean(q: String): String = q.replace('\n', ' ').replace('\r', ' ').trim()

    fun add(history: List<String>, query: String): List<String> {
        val q = clean(query)
        if (q.length < MIN_LENGTH) return history
        return (listOf(q) + history.filterNot { it.equals(q, ignoreCase = true) }).take(MAX)
    }

    fun remove(history: List<String>, query: String): List<String> =
        history.filterNot { it.equals(clean(query), ignoreCase = true) }

    fun encode(history: List<String>): String = history.joinToString("\n")

    fun decode(stored: String?): List<String> =
        stored.orEmpty().split('\n').map { it.trim() }.filter { it.isNotEmpty() }.take(MAX)
}
