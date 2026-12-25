package com.madmax.player.engine.utils

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** [PcmUtils.readFloatAt] must read exactly what [PcmUtils.readFloat] reads, without moving the buffer. */
class PcmUtilsReadAtTest {

    private val encodings = listOf(C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT)

    private val samples = floatArrayOf(0f, 0.5f, -0.5f, 0.999f, -1f, 1e-4f, -0.25f, 0.123456f)

    private fun encoded(encoding: Int, order: ByteOrder, lead: Int): ByteBuffer {
        val bps = PcmUtils.bytesPerSample(encoding)
        val b = ByteBuffer.allocate(lead + samples.size * bps).order(order)
        b.position(lead)
        for (s in samples) PcmUtils.writeFloat(b, s, encoding)
        b.position(lead) // like a Media3 buffer that doesn't start at 0
        return b
    }

    @Test
    fun readsTheSameAsTheRelativeReaderAndLeavesThePositionAlone() {
        for (order in listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
            for (encoding in encodings) {
                val bps = PcmUtils.bytesPerSample(encoding)
                val buf = encoded(encoding, order, lead = 6)
                val start = buf.position()
                val absolute = FloatArray(samples.size) { PcmUtils.readFloatAt(buf, start + it * bps, encoding) }
                assertEquals("position moved ($encoding, $order)", start, buf.position())
                val relative = FloatArray(samples.size) { PcmUtils.readFloat(buf, encoding) }
                for (i in samples.indices) {
                    assertEquals("sample $i ($encoding, $order)", relative[i], absolute[i], 0f)
                }
            }
        }
    }
}
