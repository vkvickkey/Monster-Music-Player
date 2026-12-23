package com.madmax.player.engine.dsd

/**
 * Recognises DoP in a block of PCM, the way a DAC does: in every frame all channels carry the
 * same marker byte on top, and the marker alternates 0x05 / 0xFA from frame to frame. Music
 * never keeps that pattern up for more than a few frames, so a block of [MIN_FRAMES] or more that
 * follows it is DoP.
 */
object DopDetector {

    /** Shortest block that is judged; shorter blocks are never called DoP. */
    const val MIN_FRAMES = 16

    /** [samples] are signed 24-bit values (sign-extended to Int), interleaved. */
    fun isDop(samples: IntArray, offset: Int, frames: Int, channels: Int): Boolean {
        if (frames < MIN_FRAMES || channels <= 0) return false
        var prev = -1
        var p = offset
        for (f in 0 until frames) {
            val marker = (samples[p] shr 16) and 0xFF
            if (marker != DopPacker.MARKER_A && marker != DopPacker.MARKER_B) return false
            if (marker == prev) return false
            for (c in 1 until channels) {
                if ((samples[p + c] shr 16) and 0xFF != marker) return false
            }
            prev = marker
            p += channels
        }
        return true
    }

    /**
     * Same as the Int version for samples carried as `value / 2^23` floats (how the mixer holds
     * 24-bit audio). A value that is not exactly on the 24-bit grid is not DoP.
     */
    fun isDop(samples: FloatArray, offset: Int, frames: Int, channels: Int): Boolean {
        if (frames < MIN_FRAMES || channels <= 0) return false
        var prev = -1
        var p = offset
        for (f in 0 until frames) {
            var frameMarker = -1
            for (c in 0 until channels) {
                val scaled = samples[p + c] * SCALE_24
                val v = scaled.toInt()
                if (v.toFloat() != scaled) return false
                val marker = (v shr 16) and 0xFF
                if (marker != DopPacker.MARKER_A && marker != DopPacker.MARKER_B) return false
                if (c == 0) frameMarker = marker else if (marker != frameMarker) return false
            }
            if (frameMarker == prev) return false
            prev = frameMarker
            p += channels
        }
        return true
    }

    private const val SCALE_24 = 8388608f
}
