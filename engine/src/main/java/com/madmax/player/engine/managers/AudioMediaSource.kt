package com.madmax.player.engine.managers

import android.net.Uri
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import com.madmax.player.core.cue.CueLibrary
import com.madmax.player.repository.models.Audio
import java.io.File

/**
 * The URI the player opens for this track: the audio file itself. CUE sheet tracks have a
 * library URI ending in `#madmax-cue=N`; that suffix is removed here.
 */
fun Audio.playbackUri(): Uri {
    val uri = CueLibrary.baseUri(uri)
    return if (uri.startsWith("content://")
            || uri.startsWith("http://", ignoreCase = true)
            || uri.startsWith("https://", ignoreCase = true)) {
        uri.toUri()
    } else {
        File(uri).toUri()
    }
}

/**
 * Sets the media URI of [audio] and, for a CUE sheet track, clips playback to the track's
 * part of the file. Every place that turns an [Audio] into a [MediaItem] should use this.
 */
fun MediaItem.Builder.setAudioSource(audio: Audio): MediaItem.Builder {
    setUri(audio.playbackUri())
    if (audio.isCueTrack) {
        val clip = MediaItem.ClippingConfiguration.Builder().setStartPositionMs(audio.cueStartMs)
        if (audio.cueEndMs > audio.cueStartMs) clip.setEndPositionMs(audio.cueEndMs)
        setClippingConfiguration(clip.build())
    }
    return this
}
