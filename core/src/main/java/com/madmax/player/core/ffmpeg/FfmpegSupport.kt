package com.madmax.player.core.ffmpeg

import android.util.Log

/**
 * Whether this build includes the FFmpeg demuxer (libmadmax_ffmpeg.so). The library is only
 * built when FFmpeg was prepared with scripts/build-ffmpeg-android.sh, so builds without it
 * must neither scan nor try to play the formats in [FfmpegFormats.EXTENSIONS].
 */
object FfmpegSupport {

    private const val TAG = "FfmpegSupport"

    val isAvailable: Boolean by lazy {
        try {
            System.loadLibrary("madmax_ffmpeg")
            Log.i(TAG, "FFmpeg demuxer available")
            true
        } catch (e: UnsatisfiedLinkError) {
            Log.i(TAG, "FFmpeg demuxer not included in this build")
            false
        }
    }
}
