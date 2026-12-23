package com.madmax.player.core.output

/**
 * How much audio the Oboe, AAudio and OpenSL ES outputs keep queued.
 *
 * Normal keeps about 200 ms ready, so a short pause of the app thread (saving a setting,
 * redrawing a list) can't empty the queue and crackle. Low latency keeps 40 ms in an
 * exclusive stream: faster to react, but sensitive to any hiccup.
 */
object OutputBuffer {

    const val MODE_NORMAL = 0
    const val MODE_LOW_LATENCY = 1

    const val NORMAL_MS = 200
    const val LOW_LATENCY_MS = 40
    const val BLUETOOTH_LOW_LATENCY_MS = 80

    /** Target queue length in milliseconds. Bluetooth never gets less than 80 ms. */
    fun targetMs(mode: Int, bluetooth: Boolean): Int = when {
        mode != MODE_LOW_LATENCY -> NORMAL_MS
        bluetooth -> BLUETOOTH_LOW_LATENCY_MS
        else -> LOW_LATENCY_MS
    }

    /**
     * Buffer size in frames: [targetMs] rounded up to whole bursts, at least two bursts,
     * and never more than the stream's [capacity].
     */
    fun frames(targetMs: Int, sampleRate: Int, burst: Int, capacity: Int): Int {
        val target = (sampleRate.toLong() * targetMs / 1000L).toInt()
        val size = if (burst > 0) {
            val bursts = maxOf(2, (target + burst - 1) / burst)
            bursts * burst
        } else {
            maxOf(target, 1)
        }
        return if (capacity > 0) minOf(size, capacity) else size
    }

    /** Normal mode and Bluetooth use a shared, standard-performance stream. */
    fun useSharedMode(mode: Int, bluetooth: Boolean): Boolean =
        mode != MODE_LOW_LATENCY || bluetooth
}
