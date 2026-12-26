package com.madmax.player.core.audioinfo

/**
 * Audio Info's "Best sound" step: compares the current settings with MadMax's best-sound
 * profile (FFmpeg decoder, SoX at the highest quality, dither on, output limiter on).
 * The numbers are the ones the settings store (AudioPreferences).
 */
object BestSoundCheck {

    const val DECODER_FFMPEG = 1
    const val RESAMPLER_SOX = 1
    const val QUALITY_HIGH = 64
    const val QUALITY_ULTRA = 128

    data class State(val decoder: Int, val resamplerType: Int, val resamplerQuality: Int,
                     val dither: Boolean, val limiter: Boolean)

    enum class Setting { DECODER, RESAMPLER, DITHER, LIMITER }

    data class Item(val setting: Setting, val text: String, val ok: Boolean)

    fun items(s: State): List<Item> {
        val decoderOk = s.decoder == DECODER_FFMPEG
        val resamplerOk = s.resamplerType == RESAMPLER_SOX && s.resamplerQuality >= QUALITY_HIGH
        return listOf(
                item(Setting.DECODER, "Decoder", decoderName(s.decoder), "FFmpeg", decoderOk),
                item(Setting.RESAMPLER, "Resampler", "${resamplerName(s.resamplerType)}, ${qualityName(s.resamplerQuality)}",
                        "SoX, high (28-bit VHQ) or better", resamplerOk),
                item(Setting.DITHER, "Dither", onOff(s.dither), "on", s.dither),
                item(Setting.LIMITER, "Output limiter", onOff(s.limiter), "on", s.limiter)
        )
    }

    fun isBest(s: State): Boolean = items(s).all { it.ok }

    private fun item(setting: Setting, name: String, now: String, best: String, ok: Boolean) =
        Item(setting, if (ok) "$name: $now ✓" else "$name: $now (best: $best)", ok)

    private fun onOff(on: Boolean) = if (on) "on" else "off"

    private fun decoderName(d: Int) = when (d) {
        0 -> "Android"
        DECODER_FFMPEG -> "FFmpeg"
        else -> "Automatic"
    }

    private fun resamplerName(t: Int) = when (t) {
        RESAMPLER_SOX -> "SoX"
        2 -> "FFmpeg SWR"
        else -> "MadMax sinc"
    }

    private fun qualityName(q: Int) = when {
        q >= QUALITY_ULTRA -> "highest quality"
        q >= 64 -> "high"
        q >= 32 -> "standard"
        else -> "fast"
    }
}
