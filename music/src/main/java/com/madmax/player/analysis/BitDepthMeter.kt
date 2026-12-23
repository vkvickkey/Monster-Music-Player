package com.madmax.player.analysis

/**
 * Finds how many bits a track really uses: a "24-bit" file that only ever sets the top 16 bits is
 * 16-bit audio padded with zeros. Samples are checked on the 24-bit grid (`value × 2^23`); the
 * lowest bit any sample sets gives the depth. Audio that is not on that grid (float, or real
 * 32-bit integer) is reported as [usedBits] = null.
 */
class BitDepthMeter {

    private var mask = 0
    private var offGrid = false
    private var nonZero = false

    fun process(samples: FloatArray, count: Int) {
        if (offGrid) return
        for (i in 0 until count) {
            val scaled = samples[i] * SCALE
            val v = scaled.toInt()
            if (v.toFloat() != scaled || scaled >= SCALE || scaled < -SCALE) {
                offGrid = true
                return
            }
            if (v != 0) {
                nonZero = true
                mask = mask or v
            }
        }
    }

    /** Bits in use (1..24), or null for silence or audio finer than 24 bits. */
    val usedBits: Int?
        get() {
            if (offGrid || !nonZero) return null
            return 24 - Integer.numberOfTrailingZeros(mask)
        }

    private companion object {
        const val SCALE = 8388608f
    }
}
