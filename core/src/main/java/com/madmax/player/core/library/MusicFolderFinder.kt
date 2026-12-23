package com.madmax.player.core.library

/**
 * Auto-find music folders (Settings > Library > Music Folders > +).
 *
 * MadMax reads only folders the user grants through the system folder picker, which an app
 * cannot do on its own. So it asks MediaStore where audio files are, groups them into
 * top-level folders with a song count, and opens the picker already pointing at the folder
 * the user chooses.
 */
object MusicFolderFinder {

    /** A top-level folder on [volume] (a MediaStore volume name) holding [songs] audio files. */
    data class Found(val volume: String, val folder: String, val songs: Int) {
        /** The storage document id the system picker uses, e.g. "primary:Music". */
        val documentId: String get() = documentId(volume, folder)
    }

    /**
     * Groups audio files, given as (MediaStore volume name, relative path such as
     * "Music/Artist/Album/"), by their top-level folder. Files in the root of a volume are
     * skipped (the picker cannot grant a whole volume root on recent Android). Largest
     * folder first.
     */
    fun group(files: List<Pair<String, String?>>): List<Found> {
        val counts = LinkedHashMap<Pair<String, String>, Int>()
        for ((volume, relativePath) in files) {
            val top = relativePath?.trim('/')?.substringBefore('/')?.trim().orEmpty()
            if (top.isEmpty()) continue
            val key = volume to top
            counts[key] = (counts[key] ?: 0) + 1
        }
        return counts.map { (k, n) -> Found(k.first, k.second, n) }
            .sortedWith(compareByDescending<Found> { it.songs }.thenBy { it.folder.lowercase() })
    }

    /** "external_primary" is the "primary" storage; others (SD cards) use their volume id in upper case. */
    fun documentId(volume: String, folder: String): String {
        val root = if (volume == "external_primary" || volume == "external") "primary" else volume.uppercase()
        return "$root:$folder"
    }

    /**
     * True when a folder already granted (its tree document id, e.g. "primary:Music") covers
     * [found]: the same folder or one of its parents.
     */
    fun isCovered(found: Found, grantedDocumentIds: Collection<String>): Boolean {
        val id = found.documentId
        return grantedDocumentIds.any { granted ->
            id.equals(granted, ignoreCase = true) ||
                    granted.endsWith(":") && id.startsWith(granted, ignoreCase = true) ||
                    id.startsWith("$granted/", ignoreCase = true)
        }
    }
}
