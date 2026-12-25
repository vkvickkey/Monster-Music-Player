package com.madmax.player.engine.audio

import java.util.concurrent.atomic.AtomicReference

/**
 * Moves resampler construction and destruction off the mixer thread (roadmap R3).
 *
 * Building a SoX or FFmpeg SWR resampler allocates its buffers and designs its filter (several
 * milliseconds at SoX "Very High"), and freeing one releases them. Both used to happen on the
 * mixer thread at a track change, where a stall becomes an underrun. Now the player's thread
 * builds the next track's resampler when that track's format arrives ([offer]); the mixer
 * thread takes it if it converts exactly what is needed ([take]), and hands the one it stops
 * using back ([retire]) to be freed by the next [offer]. No locks: one atomic slot each way.
 *
 * When nothing suitable was prepared (the output rate changed, a setting changed in between),
 * the mixer builds the resampler itself, as before: never worse than without this class.
 *
 * Generic over the resampler type so the handoff can be tested without the native library.
 */
class ResamplerHandoff<R : Any>(private val free: (R) -> Unit) {

    private class Prepared<R>(val key: Key, val resampler: R)

    /** What a resampler converts: rates, channel count and the settings version it was built with. */
    data class Key(val srcRate: Int, val dstRate: Int, val channels: Int, val settingsVersion: Int)

    private val prepared = AtomicReference<Prepared<R>?>(null)
    private val retired = AtomicReference<R?>(null)

    /** Player's thread: frees what the mixer retired, then makes [build] the next one on offer. */
    fun offer(key: Key, build: () -> R?) {
        collect()
        val made = build() ?: return
        prepared.getAndSet(Prepared(key, made))?.let { free(it.resampler) }
    }

    /**
     * Mixer thread: the prepared resampler if it was built for [key], otherwise null (it stays
     * on offer, and is freed by the next [offer] or [clear]).
     */
    fun take(key: Key): R? {
        val p = prepared.get() ?: return null
        if (p.key != key) return null
        return if (prepared.compareAndSet(p, null)) p.resampler else null
    }

    /**
     * Mixer thread: a resampler no longer in use, freed later off this thread. If one is still
     * waiting (two changes before the next track), that older one is freed here, as before.
     */
    fun retire(resampler: R?) {
        if (resampler == null) return
        retired.getAndSet(resampler)?.let(free)
    }

    /** Any thread: frees the retired one now. */
    fun collect() {
        retired.getAndSet(null)?.let(free)
    }

    /** Shutdown: frees everything still held. */
    fun clear() {
        collect()
        prepared.getAndSet(null)?.let { free(it.resampler) }
    }
}
