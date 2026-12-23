package com.madmax.player.core.cue

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** One track of a CUE sheet as the library shows it: a time range of one audio file. */
data class PlannedCueTrack(
        val number: Int,
        val title: String?,
        val performer: String?,
        val startMs: Long,
        val endMs: Long
) {
    val durationMs: Long get() = endMs - startMs
}

/**
 * Turns parsed CUE sheets into library tracks, and the helpers the scanner and player need
 * for them. Free of Android classes so it can be unit-tested on the JVM.
 */
object CueLibrary {

    /** CUE sheets are small; anything bigger is not a CUE sheet. */
    const val MAX_CUE_BYTES = 512 * 1024

    private const val FRAGMENT = "#madmax-cue="

    /**
     * Decodes a CUE file. Many are not UTF-8 (they were written by Windows rippers in the
     * system code page), so invalid UTF-8 falls back to Windows-1252.
     */
    fun decode(bytes: ByteArray): String {
        val utf8 = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        val text = try {
            utf8.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1252"))
        }
        return text.removePrefix("\uFEFF")
    }

    /**
     * The tracks of [file] (one FILE entry of [sheet]), each ending where the next one starts
     * and the last one at [fileDurationMs]. Tracks without a usable range are left out.
     */
    fun plan(sheet: CueSheet, file: CueFile, fileDurationMs: Long): List<PlannedCueTrack> {
        val tracks = file.tracks.filter { it.type == null || it.type.equals("AUDIO", ignoreCase = true) }
            .sortedBy { it.startMs }
        val result = ArrayList<PlannedCueTrack>(tracks.size)
        for ((i, t) in tracks.withIndex()) {
            val end = tracks.getOrNull(i + 1)?.startMs ?: fileDurationMs
            if (t.startMs < 0 || end <= t.startMs || (fileDurationMs > 0 && t.startMs >= fileDurationMs)) continue
            result += PlannedCueTrack(
                    number = t.number,
                    title = t.title?.takeIf { it.isNotBlank() },
                    performer = (t.performer ?: sheet.performer)?.takeIf { it.isNotBlank() },
                    startMs = t.startMs,
                    endMs = if (fileDurationMs > 0) minOf(end, fileDurationMs) else end
            )
        }
        return result
    }

    /** Library URI of CUE track [number] of the audio file at [baseUri]; unique per track. */
    fun trackUri(baseUri: String, number: Int): String = baseUri + FRAGMENT + number

    fun isCueTrack(uri: String?): Boolean = uri != null && uri.contains(FRAGMENT)

    /** The audio file's own URI, for playback and file access. Unchanged for normal tracks. */
    fun baseUri(uri: String): String = uri.substringBefore(FRAGMENT)

    /**
     * Picks the audio file a CUE `FILE` line refers to among [audioFileNames] in the same
     * folder: the exact name (ignoring case); else the same name with another extension
     * (sheets often still say `.wav` after the rip was converted to FLAC); else, when the sheet
     * has a single FILE and the folder a single audio file, that file.
     */
    fun matchAudioFile(fileNameInSheet: String, audioFileNames: Collection<String>, sheetFileCount: Int): String? {
        val wanted = fileNameInSheet.replace('\\', '/').substringAfterLast('/')
        audioFileNames.firstOrNull { it.equals(wanted, ignoreCase = true) }?.let { return it }
        val stem = wanted.substringBeforeLast('.')
        if (stem.isNotEmpty()) {
            audioFileNames.firstOrNull { it.substringBeforeLast('.').equals(stem, ignoreCase = true) }?.let { return it }
        }
        return if (sheetFileCount == 1 && audioFileNames.size == 1) audioFileNames.first() else null
    }
}
