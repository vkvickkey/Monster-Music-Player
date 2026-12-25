package com.madmax.player.engine.factories

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory
import com.madmax.player.core.openmpt.OpenMptSupport
import com.madmax.player.core.openmpt.TrackerFormats

/**
 * [default] for everything, except tracker modules: those get a progressive source that checks
 * its buffer every [CHECK_INTERVAL_BYTES]. A module file is small but renders to a lot of audio,
 * so [com.madmax.player.engine.extractors.TrackerExtractor] advances through the file in step
 * with the time it has rendered; checking often lets the player's normal buffer limit pause the
 * rendering, as it does for any other file. Without this the whole song would be rendered into
 * memory at once.
 */
@UnstableApi
class TrackerMediaSourceFactory(
        private val default: MediaSource.Factory,
        dataSourceFactory: DataSource.Factory,
        extractorsFactory: ExtractorsFactory
) : MediaSource.Factory {

    private val tracker = ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
            .setContinueLoadingCheckIntervalBytes(CHECK_INTERVAL_BYTES)

    override fun setDrmSessionManagerProvider(drmSessionManagerProvider: DrmSessionManagerProvider): MediaSource.Factory {
        default.setDrmSessionManagerProvider(drmSessionManagerProvider)
        tracker.setDrmSessionManagerProvider(drmSessionManagerProvider)
        return this
    }

    override fun setLoadErrorHandlingPolicy(loadErrorHandlingPolicy: LoadErrorHandlingPolicy): MediaSource.Factory {
        default.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        tracker.setLoadErrorHandlingPolicy(loadErrorHandlingPolicy)
        return this
    }

    override fun getSupportedTypes(): IntArray = default.supportedTypes

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri
        return if (uri != null && OpenMptSupport.isAvailable && TrackerFormats.hasExtension(uri.lastPathSegment)) {
            tracker.createMediaSource(mediaItem)
        } else {
            default.createMediaSource(mediaItem)
        }
    }

    companion object {
        /** The extractor moves the input forward at least 2 bytes per step, so 1 checks every step. */
        const val CHECK_INTERVAL_BYTES = 1
    }
}
