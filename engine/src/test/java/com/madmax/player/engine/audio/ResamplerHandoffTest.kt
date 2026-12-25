package com.madmax.player.engine.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ResamplerHandoffTest {

    private class Fake(val name: String)

    private val freed = mutableListOf<String>()
    private val handoff = ResamplerHandoff<Fake> { freed += it.name }
    private val key = ResamplerHandoff.Key(44_100, 48_000, 2, 3)

    @Test
    fun theMixerTakesWhatWasPreparedForItsConversionOnce() {
        val a = Fake("a")
        handoff.offer(key) { a }
        assertSame(a, handoff.take(key))
        assertNull(handoff.take(key))
        assertTrue(freed.isEmpty())
    }

    @Test
    fun aDifferentConversionOrSettingsVersionIsNotTaken() {
        handoff.offer(key) { Fake("a") }
        assertNull(handoff.take(key.copy(dstRate = 96_000)))
        assertNull(handoff.take(key.copy(channels = 1)))
        assertNull(handoff.take(key.copy(settingsVersion = 4)))
        handoff.clear()
        assertEquals(listOf("a"), freed)
    }

    @Test
    fun aNewOfferFreesTheUntakenOneAndWhatTheMixerRetired() {
        handoff.offer(key) { Fake("a") }
        handoff.retire(Fake("old"))
        assertTrue("nothing is freed on the mixer thread", freed.isEmpty())
        handoff.offer(key) { Fake("b") }
        assertEquals(listOf("old", "a"), freed)
        assertEquals("b", handoff.take(key)!!.name)
    }

    @Test
    fun twoRetiresBeforeACollectFreeTheOlderOneAndKeepTheNewer() {
        handoff.retire(Fake("first"))
        handoff.retire(Fake("second"))
        assertEquals(listOf("first"), freed)
        handoff.collect()
        assertEquals(listOf("first", "second"), freed)
    }

    @Test
    fun aFailedBuildOffersNothing() {
        handoff.offer(key) { null }
        assertNull(handoff.take(key))
    }

    /** The mixer must not build or free a SoX/SWR resampler without first trying the handoff. */
    @Test
    fun theMixerUsesTheHandoff() {
        val src = listOf(File("src/main/java/com/madmax/player/engine/audio/SharedAudioMixer.kt"),
                File("engine/src/main/java/com/madmax/player/engine/audio/SharedAudioMixer.kt"))
                .first { it.isFile }.readText().replace("\r\n", "\n")
        val at = src.indexOf("private fun reconfigure(")
        val body = src.substring(at, src.indexOf("\n        }\n", at))
        assertTrue(body.contains("handoff.take(ResamplerHandoff.Key(srcRate, dstRate, dstChannels, resamplerVersion))"))
        assertTrue(!body.contains("resampler?.release()"))
    }
}
