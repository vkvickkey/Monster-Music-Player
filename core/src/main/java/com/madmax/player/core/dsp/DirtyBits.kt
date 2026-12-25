package com.madmax.player.core.dsp

import java.util.concurrent.atomic.AtomicInteger

/**
 * Hands settings from any thread to the audio thread without locks or allocation.
 *
 * A setter writes its (volatile) fields first, then [mark]s its group's bit. The audio thread
 * [take]s all bits at the start of a block and sends exactly those groups to the native engine,
 * reading the fields after the take. A change made while that runs sets its bit again, so it
 * goes out next block: the last value always arrives, and each group is sent at most once per
 * block however often its slider moved.
 */
class DirtyBits {

    private val bits = AtomicInteger(0)

    /** Any thread, after writing the fields [bit] covers. */
    fun mark(bit: Int) {
        while (true) {
            val v = bits.get()
            if (v and bit == bit || bits.compareAndSet(v, v or bit)) return
        }
    }

    /** Audio thread: every bit marked since the last take, and clears them. */
    fun take(): Int = bits.getAndSet(0)

    /** Audio thread, before sending every group anyway (a new native context). */
    fun clear() = bits.set(0)

    /** For tests and diagnostics: bits waiting, without taking them. */
    fun peek(): Int = bits.get()
}
