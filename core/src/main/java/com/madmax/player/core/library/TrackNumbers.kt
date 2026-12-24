package com.madmax.player.core.library

/** Poweramp-style track numbers in front of song titles ("03. Title", "2-05. Title"). */
object TrackNumbers {

    const val MODE_OFF = 0
    /** Album pages and folders only (where the file order means something). Default. */
    const val MODE_ALBUMS = 1
    const val MODE_ALL = 2

    const val WHERE_LIST = 0
    const val WHERE_ALBUM = 1

    private fun leadingInt(s: String?): Int? = s?.trim()?.substringBefore('/')?.trim()?.toIntOrNull()

    /**
     * [title] with the track number in front when [mode] allows it [where]. [track] and [disc]
     * are tag values like "3", "3/17", "2/2". The disc is shown only when it isn't disc 1 of 1,
     * or on every row when [multiDisc] (the album page knows it spans several discs).
     */
    fun title(title: String?, track: String?, disc: String?, mode: Int, where: Int, multiDisc: Boolean = false): String? {
        if (title == null) return null
        val show = mode == MODE_ALL || (mode == MODE_ALBUMS && where == WHERE_ALBUM)
        if (!show) return title
        val n = leadingInt(track)?.takeIf { it > 0 } ?: return title
        val d = leadingInt(disc)
        val discs = disc?.substringAfter('/', "")?.trim()?.toIntOrNull()
        val number = n.toString().padStart(2, '0')
        val withDisc = d != null && d > 0 && (multiDisc || d > 1 || (discs != null && discs > 1))
        return if (withDisc) "$d-$number. $title" else "$number. $title"
    }
}
