package com.madmax.player.core.ui

/**
 * Geometry of the flat (non-waveform) progress bar: a track that runs from [inset] to
 * `width - inset`. Kept free of Android types so it can be unit-tested.
 */
object FlatBar {

    /** X where the progress fill ends for [fraction] (0..1) of the track. */
    fun fillEnd(fraction: Float, width: Float, inset: Float): Float {
        val track = width - 2f * inset
        if (track <= 0f) return inset
        return inset + track * fraction.coerceIn(0f, 1f)
    }

    /**
     * Fraction of the song a finger drag of [dx] pixels covers, measured against the track
     * (the view [width] minus both insets), so dragging the full track moves the whole song.
     */
    fun dragFraction(dx: Float, width: Float, insetStart: Float, insetEnd: Float): Float {
        val track = width - insetStart - insetEnd
        if (track <= 0f) return 0f
        return dx / track
    }

    /** Fraction (0..1) of the track under touch position [x]. */
    fun fractionAt(x: Float, width: Float, inset: Float): Float {
        val track = width - 2f * inset
        if (track <= 0f) return 0f
        return ((x - inset) / track).coerceIn(0f, 1f)
    }
}
