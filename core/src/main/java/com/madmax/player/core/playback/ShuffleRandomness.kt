package com.madmax.player.core.playback

import kotlin.random.Random

/**
 * Shuffle randomness (Settings > Library > Shuffle Randomness, 0-100).
 *
 * MadMax's normal shuffle spreads each artist's songs out, so the same artist rarely plays
 * twice in a row. That is 0 here. Higher values swap more of that spread-out order around at
 * random; at 100 every position is swapped, which is a plain random shuffle.
 */
object ShuffleRandomness {

    const val MIN = 0
    const val MAX = 100
    const val DEFAULT = 0

    /**
     * Returns [spread] with [randomness] percent of its positions swapped with random later
     * positions (a partial Fisher-Yates pass). The first [keepFirst] items (the playing song)
     * stay where they are.
     */
    fun <T> mix(spread: List<T>, randomness: Int, keepFirst: Int = 0, random: Random = Random.Default): List<T> {
        val r = randomness.coerceIn(MIN, MAX)
        if (r == MIN || spread.size - keepFirst < 2) return spread
        val out = spread.toMutableList()
        val start = keepFirst.coerceIn(0, out.size)
        for (i in start until out.size - 1) {
            if (r < MAX && random.nextInt(MAX) >= r) continue
            val j = random.nextInt(i, out.size)
            if (j != i) {
                val t = out[i]; out[i] = out[j]; out[j] = t
            }
        }
        return out
    }
}
