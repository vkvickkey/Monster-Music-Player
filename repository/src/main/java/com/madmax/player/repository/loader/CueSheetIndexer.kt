package com.madmax.player.repository.loader

import android.content.Context
import android.util.Log
import androidx.core.net.toUri
import com.madmax.player.core.cue.CueLibrary
import com.madmax.player.core.cue.CueParser
import com.madmax.player.core.cue.CueSheet
import com.madmax.player.core.cue.PlannedCueTrack
import com.madmax.player.core.utils.StringUtils.normalizeForSearch
import com.madmax.player.preferences.LibraryPreferences
import com.madmax.player.repository.database.dao.AudioDao
import com.madmax.player.repository.metadata.MetaDataHelper.generateStableHash
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.scanners.AudioScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive

/**
 * Last phase of a library scan: splits single-file albums described by `.cue` sheets into
 * their tracks (Poweramp: CUE sheets).
 *
 * Every CUE track becomes its own `audio` row, copied from the audio file's row, with the
 * file's URI plus `#madmax-cue=N` (the URI column is unique) and the track's start and end in
 * `cue_start_ms` / `cue_end_ms`. The player clips the file to that range. While a sheet covers
 * a file, the file's own row is hidden (`is_available = 0`) so the album is not listed twice.
 *
 * The sheets are re-read on every scan (they are small); rows of sheets that disappeared, or
 * of all sheets when the setting is off, are removed and their files shown again.
 */
internal class CueSheetIndexer(private val context: Context, private val dao: AudioDao) {

    suspend fun run(scope: CoroutineScope, treeUriStrings: Set<String>, discoveredUris: Set<String>) {
        val all = dao.getAllAudioListAll()
        val byUri = all.associateBy { it.uri }
        val existingCueRows = all.filter { CueLibrary.isCueTrack(it.uri) }.associateBy { it.uri }

        val keep = HashSet<String>()
        val coveredFiles = HashSet<String>()
        val inserts = mutableListOf<Audio>()
        val updates = mutableListOf<Audio>()

        if (LibraryPreferences.isCueSheetsEnabled()) {
            val scanner = AudioScanner()
            for (treeUri in treeUriStrings) {
                scope.coroutineContext.ensureActive()
                val folders = try {
                    scanner.getCueFolders(context, treeUri.toUri())
                } catch (e: Exception) {
                    Log.w(TAG, "CUE scan failed for $treeUri", e)
                    continue
                }
                for (folder in folders) {
                    val audioNames = folder.audioFiles.map { it.name }
                    for (cueFile in folder.cueFiles) {
                        scope.coroutineContext.ensureActive()
                        val sheet = readSheet(cueFile.uri, cueFile.size) ?: continue
                        for (file in sheet.files) {
                            val matched = CueLibrary.matchAudioFile(file.fileName, audioNames, sheet.files.size) ?: continue
                            val fileUri = folder.audioFiles.first { it.name == matched }.uri.toString()
                            // Only files that made it into the library (filters, readable tags).
                            val fileRow = byUri[fileUri] ?: continue
                            val plan = CueLibrary.plan(sheet, file, fileRow.duration)
                            // One track would only duplicate the file itself.
                            if (plan.size < 2) continue
                            for (p in plan) {
                                val uri = CueLibrary.trackUri(fileUri, p.number)
                                if (!keep.add(uri)) continue
                                val old = existingCueRows[uri]
                                val row = buildTrack(fileRow, sheet, p, plan.size, uri, old)
                                when {
                                    old == null -> inserts += row
                                    old != row -> updates += row
                                }
                            }
                            coveredFiles += fileUri
                        }
                    }
                }
            }
        }

        // Hide files split by a sheet; show again files no sheet covers any more.
        val previouslyCovered = existingCueRows.keys.mapTo(HashSet()) { CueLibrary.baseUri(it) }
        for (uri in coveredFiles) {
            byUri[uri]?.takeIf { it.isAvailable }?.let { it.isAvailable = false; updates += it }
        }
        for (uri in previouslyCovered - coveredFiles) {
            byUri[uri]?.takeIf { !it.isAvailable && uri in discoveredUris }?.let { it.isAvailable = true; updates += it }
        }
        val stale = existingCueRows.values.filter { it.uri !in keep }

        if (stale.isNotEmpty()) dao.delete(stale)
        if (updates.isNotEmpty()) dao.update(updates)
        if (inserts.isNotEmpty()) dao.insertBatch(inserts)
        Log.d(TAG, "CUE sheets: ${coveredFiles.size} files split, ${inserts.size} tracks added, " +
                "${updates.size} rows updated, ${stale.size} tracks removed")
    }

    private fun readSheet(uri: android.net.Uri, size: Long): CueSheet? {
        if (size > CueLibrary.MAX_CUE_BYTES) return null
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (bytes.size > CueLibrary.MAX_CUE_BYTES) return null
            CueParser.parse(CueLibrary.decode(bytes)).takeIf { it.tracks.isNotEmpty() }
        } catch (e: Exception) {
            Log.w(TAG, "Could not read CUE sheet $uri", e)
            null
        }
    }

    private fun buildTrack(file: Audio, sheet: CueSheet, p: PlannedCueTrack, trackCount: Int, uri: String, old: Audio?): Audio {
        val t = file.copy()
        t.id = old?.id ?: 0L
        t.uri = uri
        t.title = p.title ?: "${file.title ?: file.name} (${p.number})"
        t.artist = p.performer ?: file.artist
        t.album = sheet.title ?: file.album
        t.albumArtist = file.albumArtist ?: sheet.performer
        t.genre = file.genre ?: sheet.genre
        t.year = file.year ?: sheet.date
        t.trackNumber = p.number.toString()
        t.track = p.number
        t.duration = p.durationMs
        t.cueStartMs = p.startMs
        t.cueEndMs = p.endMs
        t.isAvailable = true
        t.isFavorite = old?.isFavorite ?: false
        t.isAlwaysSkip = old?.isAlwaysSkip ?: false
        // The file's own (track) gain covers the whole image, i.e. the album: use it for every track.
        t.replayGainTrackGain = file.replayGainAlbumGain ?: file.replayGainTrackGain
        t.replayGainTrackPeak = file.replayGainAlbumPeak ?: file.replayGainTrackPeak
        t.replayGainAlbumGain = file.replayGainAlbumGain ?: file.replayGainTrackGain
        t.replayGainAlbumPeak = file.replayGainAlbumPeak ?: file.replayGainTrackPeak
        t.titleNormalized = t.title?.normalizeForSearch()
        t.artistNormalized = t.artist?.normalizeForSearch()
        t.albumNormalized = t.album?.normalizeForSearch()
        t.genreNormalized = t.genre?.normalizeForSearch()
        t.composerNormalized = t.composer?.normalizeForSearch()
        t.dateAdded = file.dateAdded
        if (trackCount > 0 && t.numTracks.isNullOrEmpty()) t.numTracks = trackCount.toString()
        t.hash = t.generateStableHash()
        return t
    }

    private companion object {
        const val TAG = "CueSheetIndexer"
    }
}
