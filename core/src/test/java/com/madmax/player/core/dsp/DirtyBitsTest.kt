package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class DirtyBitsTest {

    @Test
    fun takeReturnsWhatWasMarkedOnceAndClears() {
        val d = DirtyBits()
        d.mark(1)
        d.mark(4)
        d.mark(4)
        assertEquals(5, d.take())
        assertEquals(0, d.take())
        d.mark(2)
        d.clear()
        assertEquals(0, d.peek())
    }

    /**
     * Several "UI" threads keep changing their own setting and marking it while an "audio"
     * thread takes and applies. When the writers stop, one last take must leave every applied
     * value equal to the last value written: no change is ever lost.
     */
    @Test
    fun theLastValueOfEverySettingAlwaysArrives() {
        val groups = 8
        val written = IntArray(groups)          // the setting fields (one writer each)
        val applied = IntArray(groups)          // what the "native engine" has
        val d = DirtyBits()
        val stop = AtomicBoolean(false)
        val start = CountDownLatch(1)
        val lock = Any()

        fun apply(bitsTaken: Int) {
            for (g in 0 until groups) if (bitsTaken and (1 shl g) != 0) {
                applied[g] = synchronized(lock) { written[g] }
            }
        }

        val audio = thread {
            start.await()
            while (!stop.get()) apply(d.take())
        }
        val writers = (0 until groups).map { g ->
            thread {
                start.await()
                for (i in 1..20_000) {
                    synchronized(lock) { written[g] = i }   // the volatile field write
                    d.mark(1 shl g)
                }
            }
        }
        start.countDown()
        writers.forEach { it.join() }
        stop.set(true)
        audio.join()
        apply(d.take()) // the next block after the last change
        for (g in 0 until groups) assertEquals("group $g", 20_000, applied[g])
    }
}
