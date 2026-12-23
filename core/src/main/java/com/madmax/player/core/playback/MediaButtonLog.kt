package com.madmax.player.core.playback

/**
 * The last media-button commands the player received (Settings > Headset Buttons > Recent Button
 * Presses), so a user can see what a car stereo or earbud really sends. Kept in memory only.
 */
object MediaButtonLog {

    const val CAPACITY = 30

    data class Entry(val timeMs: Long, val key: String, val result: String)

    private val entries = ArrayDeque<Entry>()

    @Synchronized
    fun add(timeMs: Long, key: String, result: String) {
        if (entries.size == CAPACITY) entries.removeFirst()
        entries.addLast(Entry(timeMs, key, result))
    }

    /** Newest first. */
    @Synchronized
    fun recent(): List<Entry> = entries.reversed()

    @Synchronized
    fun clear() = entries.clear()

    /**
     * Whether a media button arriving [nowMs] should be ignored because a Bluetooth output
     * connected at [btConnectedAtMs] less than [graceMs] ago (some cars send PLAY on connect).
     */
    fun inBluetoothGrace(nowMs: Long, btConnectedAtMs: Long, graceMs: Int): Boolean =
        graceMs > 0 && btConnectedAtMs > 0 && nowMs - btConnectedAtMs in 0 until graceMs.toLong()
}
