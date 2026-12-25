package com.madmax.player.engine.audio

/**
 * Whether the decoders and the shared mixer hand the output float samples instead of 16-bit.
 *
 * Float keeps a 24-bit file's full detail through the decoder, the mixer, the resampler and the
 * DSP. It is used wherever the output takes it without losing the DSP: Hi-Res output, MadMax's
 * USB driver, and the outputs MadMax drives itself (AAudio, Oboe, OpenSL ES), whose DSP runs on
 * float inside [MadMaxAudioSink]. Plain AudioTrack output stays 16-bit, because Media3 skips the
 * DSP chain when it outputs float there.
 */
object MixerFormat {
    fun wantsFloat(hiresOutput: Boolean, usbDirect: Boolean, directOutput: Boolean): Boolean =
            hiresOutput || usbDirect || directOutput
}
