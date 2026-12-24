package com.madmax.player.core.ui

/**
 * Poweramp-style start: the app opens on the player, with the library list underneath it
 * (the player's Library button and Back go there).
 */
object StartScreen {

    /**
     * Whether to put the player on top of the library list now. Only on a cold start, once,
     * when the "Player" home is chosen and the restored queue has songs (an empty player has
     * nothing to show), and not if a player is already showing.
     */
    fun openPlayerNow(playerHome: Boolean, coldStart: Boolean, hasSongs: Boolean,
                      alreadyOpened: Boolean, playerOnTop: Boolean): Boolean =
        playerHome && coldStart && hasSongs && !alreadyOpened && !playerOnTop
}

/** Counts shown at the right of each row of the library list. */
data class LibraryCounts(val songs: Int, val albums: Int, val artists: Int, val genres: Int, val folders: Int) {
    companion object {
        /** Distinct non-blank names, case-insensitive, like the library pages group them. */
        fun <T> of(items: List<T>, album: (T) -> String?, artist: (T) -> String?,
                   genre: (T) -> String?, folder: (T) -> String?): LibraryCounts {
            fun distinct(key: (T) -> String?): Int =
                items.mapNotNullTo(HashSet()) { key(it)?.trim()?.takeIf(String::isNotEmpty)?.lowercase() }.size
            return LibraryCounts(items.size, distinct(album), distinct(artist), distinct(genre), distinct(folder))
        }

        /** "1,234" (in the phone's number style); empty for an unknown count. */
        fun label(n: Int, locale: java.util.Locale = java.util.Locale.getDefault()): String =
            if (n < 0) "" else java.text.NumberFormat.getIntegerInstance(locale).format(n)
    }
}
