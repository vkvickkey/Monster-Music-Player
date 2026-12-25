package com.madmax.player.engine.output

import com.madmax.player.core.output.OutputDither

/**
 * The user's dither choice as the audio threads see it, set by
 * `AudioProcessorManager.applyOutputStages` from the Dither and Dither type settings. The sink
 * hands it to each native output through [OutputDither.typeFor], which turns it off for DoP and
 * bit-perfect.
 */
object OutputDitherSetting {
    @Volatile
    var enabled: Boolean = false

    @Volatile
    var type: Int = OutputDither.OFF

    /** Type for an output carrying [dop] / [bitPerfect] audio, or [OutputDither.OFF]. */
    fun typeFor(dop: Boolean, bitPerfect: Boolean): Int =
        OutputDither.typeFor(enabled, type, dop, bitPerfect)
}
