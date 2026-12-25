package com.madmax.player.engine.processors

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SilenceTrimmingProcessorTest {

    private val rate = 1000           // 1000 frames/s keeps the arrays small; mono float
    private val loud = 0.5f

    private fun processor(on: Boolean = true) = SilenceTrimmingProcessor({ on }, { -60f }).apply {
        configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_FLOAT))
        flush()
    }

    /** Feeds [blocks] (each a FloatArray) then ends the stream; returns every sample that came out. */
    private fun run(p: SilenceTrimmingProcessor, blocks: List<FloatArray>): FloatArray {
        val out = ArrayList<Float>()
        fun drain() {
            val o = p.output.order(ByteOrder.LITTLE_ENDIAN)
            while (o.remaining() >= 4) out.add(o.float)
        }
        for (b in blocks) {
            val buf = ByteBuffer.allocateDirect(b.size * 4).order(ByteOrder.LITTLE_ENDIAN)
            for (s in b) buf.putFloat(s)
            buf.flip()
            p.queueInput(buf)
            drain()
        }
        p.queueEndOfStream()
        drain()
        return out.toFloatArray()
    }

    private fun silence(ms: Int) = FloatArray(ms * rate / 1000)
    private fun tone(ms: Int) = FloatArray(ms * rate / 1000) { loud }

    @Test
    fun cutsLeadingSilenceToTheFirstLoudFrame() {
        val first = FloatArray(100).also { for (i in 30 until 100) it[i] = loud }
        val out = run(processor(), listOf(silence(500), first, tone(100)))
        assertEquals(170, out.size)
        assertEquals(loud, out[0])
    }

    @Test
    fun keepsARestInsideTheSongExactly() {
        val out = run(processor(), listOf(tone(100), silence(300), tone(100)))
        assertEquals(500, out.size)
        assertEquals(0f, out[150])
        assertEquals(loud, out[499])
    }

    @Test
    fun shortensALongGapToTwoSeconds() {
        val gap = (1..10).map { silence(1000) }      // 10 s of silence
        val out = run(processor(), listOf(tone(100)) + gap + listOf(tone(100)))
        assertEquals(100 + SilenceTrimmingProcessor.KEPT_GAP_SECONDS * rate + 100, out.size)
    }

    @Test
    fun dropsTrailingSilence() {
        val out = run(processor(), listOf(tone(100), silence(1500)))
        assertEquals(100, out.size)
    }

    @Test
    fun aSeekDoesNotCutTheRestItLandsIn() {
        val p = processor()
        run(p, listOf(tone(100)))
        p.flush()                                  // a seek: no configure before it
        val out = run(p, listOf(silence(200), tone(100)))
        assertEquals(300, out.size)
    }

    @Test
    fun offMeansInactive() {
        assertFalse(processor(on = false).isActive)
        assertTrue(processor(on = true).isActive)
    }
}
