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

    /**
     * Buffer choices in milliseconds, like Poweramp's output buffer setting. 40 ms is the
     * low-latency (exclusive stream) choice; 200 ms is the old "Normal".
     */
    val PRESETS_MS = intArrayOf(40, 60, 80, 120, 200, 300, 500)

    /**
     * The saved setting as milliseconds. The setting used to hold a mode (0 = Normal,
     * 1 = Low latency); those still read as 200 and 40 ms. Other values snap to the nearest preset.
     */
    fun msFromStored(value: Int): Int = when {
        value == MODE_LOW_LATENCY -> LOW_LATENCY_MS
        value < LOW_LATENCY_MS -> NORMAL_MS
        else -> PRESETS_MS.minByOrNull { kotlin.math.abs(it - value) } ?: NORMAL_MS
    }

    /** Queue length for [ms]; Bluetooth never gets less than 80 ms. */
    fun targetMsFor(ms: Int, bluetooth: Boolean): Int =
        if (bluetooth) maxOf(ms, BLUETOOTH_LOW_LATENCY_MS) else ms

    /** Only the low-latency choice asks for an exclusive stream, and never on Bluetooth. */
    fun useSharedModeFor(ms: Int, bluetooth: Boolean): Boolean = bluetooth || ms > LOW_LATENCY_MS

    /** True when a Bluetooth connect or disconnect would open exactly the same stream. */
    fun sameStream(ms: Int, wasBluetooth: Boolean, nowBluetooth: Boolean): Boolean =
        targetMsFor(ms, wasBluetooth) == targetMsFor(ms, nowBluetooth) &&
                useSharedModeFor(ms, wasBluetooth) == useSharedModeFor(ms, nowBluetooth)

    /** Normal mode and Bluetooth use a shared, standard-performance stream. */
    fun useSharedMode(mode: Int, bluetooth: Boolean): Boolean =
        mode != MODE_LOW_LATENCY || bluetooth
}
