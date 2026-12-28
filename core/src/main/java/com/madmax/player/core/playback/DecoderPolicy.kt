package com.madmax.player.core.playback

/**
 * Maps the decoder setting to Media3's extension renderer mode
 * (0 = off, 1 = on, 2 = prefer). The numbers match `AudioPreferences`.
 */
object DecoderPolicy {

    const val ANDROID = 0
    const val FFMPEG = 1
    const val AUTOMATIC = 2

    private const val EXTENSION_OFF = 0
    private const val EXTENSION_ON = 1
    private const val EXTENSION_PREFER = 2

    /** Android → off, FFmpeg → prefer, Automatic (and anything unknown) → on. */
    fun extensionMode(decoder: Int): Int = when (decoder) {
        ANDROID -> EXTENSION_OFF
        FFMPEG -> EXTENSION_PREFER
        else -> EXTENSION_ON
    }

    /**
     * Alternate decoder to try once when the primary decoder fails:
     * - FFmpeg → Android platform decoder (`ANDROID`)
     * - Android / Automatic → FFmpeg (`FFMPEG`)
     */
    fun fallbackDecoder(currentDecoder: Int): Int = when (currentDecoder) {
        FFMPEG -> ANDROID
        else -> FFMPEG
    }
}
