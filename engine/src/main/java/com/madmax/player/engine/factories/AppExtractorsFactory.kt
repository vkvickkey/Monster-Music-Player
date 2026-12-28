package com.madmax.player.engine.factories

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorsFactory
import com.madmax.player.core.ffmpeg.FfmpegFormats
import com.madmax.player.core.ffmpeg.FfmpegSupport
import com.madmax.player.core.openmpt.OpenMptSupport
import com.madmax.player.core.openmpt.TrackerFormats
import com.madmax.player.engine.extractors.AiffExtractor
import com.madmax.player.engine.extractors.DsdExtractor
import com.madmax.player.engine.extractors.TrackerExtractor

/**
 * Media3's extractors plus MadMax's own: [AiffExtractor], and [FfmpegExtractor] for formats
 * Media3 cannot open (only when this build includes the FFmpeg demuxer). For local files
 * [DsdExtractor] goes first and plays uncompressed DSF/DSDIFF itself: as DoP when that can be
 * used, else converted to PCM by MadMax's own DSD converter. FFmpeg keeps DST-compressed DSDIFF.
 * A local file with a tracker-module extension gets [TrackerExtractor] first (libopenmpt), when
 * this build includes it; if libopenmpt's header check declines, the usual extractors follow.
 */
@UnstableApi
class AppExtractorsFactory(context: Context) : ExtractorsFactory {

    private val appContext = context.applicationContext
    private val defaultFactory = DefaultExtractorsFactory()
        .setConstantBitrateSeekingEnabled(true)

    override fun createExtractors(): Array<Extractor> {
        return defaultFactory.createExtractors() + AiffExtractor()
    }

    override fun createExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> {
        val chosen = chooseExtractors(uri, responseHeaders)
        if (uri.scheme !in LOCAL_SCHEMES) return chosen
        // Sniffing is skipped when the list has one entry, so the DSD extractor is only ever
        // added in front: if it declines the file (not DSD, or DST-compressed), the usual
        // extractors take it.
        val front = if (OpenMptSupport.isAvailable && TrackerFormats.hasExtension(uri.lastPathSegment)) {
            arrayOf<Extractor>(TrackerExtractor(), DsdExtractor())
        } else {
            arrayOf<Extractor>(DsdExtractor())
        }
        return front + chosen
    }

    private fun chooseExtractors(uri: Uri, responseHeaders: Map<String, List<String>>): Array<Extractor> {
        val standard = defaultFactory.createExtractors(uri, responseHeaders) + AiffExtractor()
        if (!FfmpegSupport.isAvailable || uri.scheme !in LOCAL_SCHEMES) return standard

        val ffmpeg = FfmpegExtractor(appContext, uri)
        // A known extension goes straight to FFmpeg. Without one (e.g. a MediaStore id), FFmpeg
        // comes last and only claims the file when its header matches one of its formats.
        return if (FfmpegFormats.hasExtension(uri.lastPathSegment)) arrayOf(ffmpeg) else standard + ffmpeg
    }

    private companion object {
        val LOCAL_SCHEMES = setOf(ContentResolver.SCHEME_CONTENT, ContentResolver.SCHEME_FILE, null)
    }
}