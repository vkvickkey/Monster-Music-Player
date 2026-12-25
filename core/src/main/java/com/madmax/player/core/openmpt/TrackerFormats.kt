package com.madmax.player.core.openmpt

/**
 * Tracker-module file types MadMax plays through libopenmpt. Pure Kotlin so it can be
 * unit-tested on the JVM. A matching extension only makes a file a candidate: libopenmpt's
 * own header check decides (a camcorder ".mod" video, for example, is turned away).
 */
object TrackerFormats {

    /** Lower case, without the dot. "xmf" and "mid" are left out: on Android they are MIDI. */
    val EXTENSIONS: Set<String> = setOf(
            "mod", "s3m", "xm", "it", "mptm", "stm", "stx", "stp", "669", "amf", "ams", "c67",
            "dbm", "digi", "dmf", "dsm", "dtm", "far", "fmt", "gdm", "ice", "imf", "j2b", "m15",
            "mdl", "med", "mms", "mt2", "mtm", "nst", "okt", "plm", "psm", "pt36", "ptm", "sfx",
            "sfx2", "st26", "stk", "ult", "umx", "wow", "mo3"
    )

    /** Container MIME type MadMax gives a module in the player and the library. */
    const val MIME_TYPE = "audio/x-tracker-module"

    /** Codec string of the PCM the module is rendered to (shown in Audio Info). */
    const val CODECS = "openmpt"

    /** Rate modules are rendered at; MadMax's resampler takes it to the output rate. */
    const val RENDER_RATE = 48_000

    /** Modules are loaded whole; larger files are turned away. */
    const val MAX_FILE_BYTES = 64 * 1024 * 1024

    /**
     * Byte position of the module file that goes with [timeUs] of a song [durationUs] long, for
     * pacing: the input moves through the [fileBytes] in step with the rendered time. Never past
     * the end; 0 when the length is unknown.
     */
    fun bytePositionAt(timeUs: Long, durationUs: Long, fileBytes: Long): Long {
        if (durationUs <= 0 || fileBytes <= 0 || timeUs <= 0) return 0
        if (timeUs >= durationUs) return fileBytes
        // Split to stay inside Long for long songs and large files.
        val whole = fileBytes / durationUs * timeUs
        val part = fileBytes % durationUs * timeUs / durationUs
        return (whole + part).coerceIn(0, fileBytes)
    }

    /** The extension of [nameOrPath], lower case, or null. */
    fun extensionOf(nameOrPath: String?): String? {
        if (nameOrPath.isNullOrEmpty()) return null
        val name = nameOrPath.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        if (dot < 0 || dot == name.length - 1) return null
        return name.substring(dot + 1).lowercase()
    }

    /** True when [nameOrPath] (a file name, path or decoded URI segment) ends in one of [EXTENSIONS]. */
    fun hasExtension(nameOrPath: String?): Boolean = extensionOf(nameOrPath) in EXTENSIONS

    /**
     * Label for Audio Info and the library: libopenmpt's short type ("it", "xm") upper-cased,
     * with its long name when known, e.g. "IT (Impulse Tracker)".
     */
    fun label(type: String?, typeLong: String?): String {
        val short = type?.trim()?.uppercase().orEmpty()
        val long = typeLong?.trim().orEmpty()
        return when {
            short.isEmpty() && long.isEmpty() -> "Tracker module"
            short.isEmpty() -> long
            long.isEmpty() || long.equals(short, ignoreCase = true) -> short
            else -> "$short ($long)"
        }
    }

    /** Title for a module with no title of its own: the file name without its extension. */
    fun fallbackTitle(fileName: String): String {
        val name = fileName.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        return if (dot > 0) name.substring(0, dot) else name
    }
}
