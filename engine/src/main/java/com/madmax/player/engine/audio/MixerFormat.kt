package com.madmax.player.engine.audio

/**
 * Whether the decoders and the shared mixer hand the output float samples instead of 16-bit.
 *
 * Float keeps a 24-bit file's full detail through the decoder, the mixer, the resampler and the
 * DSP. MadMax's own sink runs the post-mix chain (volume, DSP, effects, speed) on float for every
 * route, the AudioTrack one included, so float is used everywhere. The one exception is
 * bit-perfect on the AudioTrack route without Hi-Res: Android's bit-perfect mixer must match the
 * stream format, and what it offers is usually 16-bit integer.
 */
object MixerFormat {
    fun wantsFloat(hiresOutput: Boolean, usbDirect: Boolean, directOutput: Boolean, bitPerfect: Boolean): Boolean =
            usbDirect || directOutput || !bitPerfect || hiresOutput

    /** Output channels for a source with [channels]: stereo when a surround downmix is forced. */
    fun outputChannels(channels: Int, forceStereo: Boolean): Int =
            if (forceStereo && channels > 2) 2 else channels
}
