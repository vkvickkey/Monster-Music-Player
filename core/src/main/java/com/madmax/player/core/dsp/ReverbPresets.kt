package com.madmax.player.core.dsp

/**
 * Built-in named presets for MadMax's Freeverb-style stereo reverb stage.
 * Pure Kotlin so defaults, ranges and preset curves are unit-tested on the JVM.
 */
object ReverbPresets {

    data class Preset(
            val id: String,
            val name: String,
            val mix: Float,
            val decay: Float,
            val damp: Float,
            val size: Float
    )

    val ALL: List<Preset> = listOf(
            Preset(id = "off", name = "Off", mix = 0.00f, decay = 0.50f, damp = 0.30f, size = 0.50f),
            Preset(id = "room", name = "Small Room", mix = 0.16f, decay = 0.28f, damp = 0.48f, size = 0.25f),
            Preset(id = "studio", name = "Studio", mix = 0.18f, decay = 0.38f, damp = 0.40f, size = 0.38f),
            Preset(id = "chamber", name = "Chamber", mix = 0.24f, decay = 0.52f, damp = 0.35f, size = 0.55f),
            Preset(id = "plate", name = "Plate", mix = 0.26f, decay = 0.62f, damp = 0.20f, size = 0.45f),
            Preset(id = "hall", name = "Concert Hall", mix = 0.32f, decay = 0.78f, damp = 0.32f, size = 0.85f),
            Preset(id = "cathedral", name = "Cathedral", mix = 0.38f, decay = 0.92f, damp = 0.45f, size = 1.00f)
    )

    fun byId(id: String?): Preset? = ALL.firstOrNull { it.id.equals(id, ignoreCase = true) }

    /** Finds the matching preset within a small float tolerance, or null for custom settings. */
    fun match(mix: Float, decay: Float, damp: Float, size: Float, tol: Float = 0.01f): Preset? =
        ALL.firstOrNull {
            kotlin.math.abs(it.mix - mix) <= tol &&
                    kotlin.math.abs(it.decay - decay) <= tol &&
                    kotlin.math.abs(it.damp - damp) <= tol &&
                    kotlin.math.abs(it.size - size) <= tol
        }
}
