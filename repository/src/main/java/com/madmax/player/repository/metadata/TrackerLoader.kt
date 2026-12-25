package com.madmax.player.repository.metadata

import android.content.Context
import android.net.Uri
import android.util.Log
import com.madmax.player.core.openmpt.OpenMptNative
import com.madmax.player.core.openmpt.OpenMptSupport
import com.madmax.player.core.openmpt.TrackerFormats
import com.madmax.player.core.utils.StringUtils.normalizeForSearch
import com.madmax.player.repository.models.Audio
import java.io.File
import java.io.InputStream

/**
 * Library entries for tracker modules. TagLib reads some module titles but no length, and
 * Android can't open modules at all, so libopenmpt (which will play the file) reads the title,
 * artist and length. A file it can't open is not a module (a camcorder ".mod" video, say) and
 * is kept out of the library.
 */
object TrackerLoader {

    private const val TAG = "TrackerLoader"

    /** True when [fileName] should be read by this loader (module extension, libopenmpt in this build). */
    fun handles(fileName: String?): Boolean = OpenMptSupport.isAvailable && TrackerFormats.hasExtension(fileName)

    fun loadFromFile(file: File): Audio? {
        if (file.length() > TrackerFormats.MAX_FILE_BYTES) return null
        return try {
            build(file.readBytes(), file.name, file.absolutePath, file.length(), file.lastModified())
        } catch (e: Exception) {
            Log.e(TAG, "Could not read module ${file.name}", e)
            null
        }
    }

    fun loadFromUri(context: Context, uri: Uri, name: String, size: Long, lastModified: Long): Audio? {
        if (size > TrackerFormats.MAX_FILE_BYTES) return null
        return try {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readCapped() } ?: return null
            build(bytes, name, uri.toString(), size, lastModified)
        } catch (e: Exception) {
            Log.e(TAG, "Could not read module $uri", e)
            null
        }
    }

    private fun InputStream.readCapped(): ByteArray? {
        val bytes = readBytes()
        return if (bytes.size > TrackerFormats.MAX_FILE_BYTES) null else bytes
    }

    private fun build(bytes: ByteArray?, name: String, path: String, size: Long, lastModified: Long): Audio? {
        if (bytes == null || bytes.isEmpty()) return null
        val module = OpenMptNative.open(bytes) ?: run {
            Log.i(TAG, "Not a module libopenmpt can play: $name")
            return null
        }
        return module.use { m ->
            val title = m.metadata("title") ?: TrackerFormats.fallbackTitle(name)
            val artist = m.metadata("artist")
            val audio = Audio()
            audio.name = name
            audio.uri = path
            audio.title = title
            audio.titleNormalized = title.normalizeForSearch()
            audio.artist = artist
            audio.artistNormalized = artist?.normalizeForSearch()
            // The format as a genre-like grouping ("IT (Impulse Tracker)"), so modules are easy to find.
            val format = TrackerFormats.label(m.metadata("type"), m.metadata("type_long"))
            audio.genre = format
            audio.genreNormalized = format.normalizeForSearch()
            audio.duration = m.durationMs
            audio.sampleRate = TrackerFormats.RENDER_RATE.toLong()
            audio.bitPerSample = 0L
            audio.bitrate = 0L
            audio.size = size
            audio.dateModified = lastModified
            audio.dateAdded = System.currentTimeMillis()
            audio.mimeType = TrackerFormats.MIME_TYPE
            audio.hash = with(MetaDataHelper) { audio.generateStableHash() }
            audio
        }
    }
}
