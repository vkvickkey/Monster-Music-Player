package com.madmax.player.engine.audio

import com.madmax.player.engine.audio.ReplayGainCalculator.Mode
import com.madmax.player.engine.audio.ReplayGainCalculator.Settings
import com.madmax.player.engine.audio.ReplayGainCalculator.Tags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayGainCalculatorTest {

    private val noProtect = Settings(peakProtection = false)

    @Test
    fun parseGain_commonFormats() {
        assertEquals(5.32f, ReplayGainCalculator.parseGainDb("+5.32 dB")!!, 1e-4f)
        assertEquals(-2.1f, ReplayGainCalculator.parseGainDb("-2.1dB")!!, 1e-4f)
        assertEquals(3.5f, ReplayGainCalculator.parseGainDb(" 3,5 dB ")!!, 1e-4f)
        assertEquals(-7f, ReplayGainCalculator.parseGainDb("-7")!!, 1e-4f)
        assertEquals(-1.5f, ReplayGainCalculator.parseGainDb("-1.5 LU")!!, 1e-4f)
    }

    @Test
    fun parseGain_invalidIsNull() {
        assertEquals(null, ReplayGainCalculator.parseGainDb(null))
        assertEquals(null, ReplayGainCalculator.parseGainDb("  "))
        assertEquals(null, ReplayGainCalculator.parseGainDb("loud"))
        assertEquals(null, ReplayGainCalculator.parseGainDb("NaN"))
        assertEquals(null, ReplayGainCalculator.parsePeak("0"))
        assertEquals(null, ReplayGainCalculator.parsePeak("-0.5"))
    }

    @Test
    fun trackMode_usesTrackThenAlbum() {
        val both = Tags(trackGain = "-3 dB", albumGain = "-5 dB")
        assertEquals(-3f, ReplayGainCalculator.compute(both, noProtect).gainDb, 1e-4f)
        assertEquals("track", ReplayGainCalculator.compute(both, noProtect).source)

        val albumOnly = Tags(albumGain = "-5 dB")
        val r = ReplayGainCalculator.compute(albumOnly, noProtect)
        assertEquals(-5f, r.gainDb, 1e-4f)
        assertEquals("album", r.source)
    }

    @Test
    fun albumMode_usesAlbumThenTrack() {
        val both = Tags(trackGain = "-3 dB", albumGain = "-5 dB")
        assertEquals(-5f, ReplayGainCalculator.compute(both, noProtect.copy(mode = Mode.ALBUM)).gainDb, 1e-4f)
        val trackOnly = Tags(trackGain = "-3 dB")
        val r = ReplayGainCalculator.compute(trackOnly, noProtect.copy(mode = Mode.ALBUM))
        assertEquals(-3f, r.gainDb, 1e-4f)
        assertEquals("track", r.source)
    }

    @Test
    fun offMode_isUnity() {
        val r = ReplayGainCalculator.compute(Tags(trackGain = "-6 dB"), Settings(mode = Mode.OFF))
        assertEquals(0f, r.gainDb, 0f)
        assertEquals(1f, r.linear, 1e-6f)
    }

    @Test
    fun preamp_addsToTaggedOnly() {
        val s = noProtect.copy(preampDb = 2f, untaggedDb = -4f)
        assertEquals(-1f, ReplayGainCalculator.compute(Tags(trackGain = "-3 dB"), s).gainDb, 1e-4f)
        val untagged = ReplayGainCalculator.compute(Tags(), s)
        assertEquals(-4f, untagged.gainDb, 1e-4f)
        assertEquals("untagged", untagged.source)
    }

    @Test
    fun peakProtection_limitsGain() {
        // Peak 0.5 (−6.02 dBFS) allows at most +6.02 dB.
        val tags = Tags(trackGain = "+10 dB", trackPeak = "0.5")
        val r = ReplayGainCalculator.compute(tags, Settings())
        assertEquals(6.0206f, r.gainDb, 1e-3f)
        assertTrue(r.peakLimited)
        assertTrue(r.linear * 0.5f <= 1.0001f)

        val off = ReplayGainCalculator.compute(tags, Settings(peakProtection = false))
        assertEquals(10f, off.gainDb, 1e-4f)
        assertFalse(off.peakLimited)
    }

    @Test
    fun peakProtection_ignoresNegativeGain() {
        val r = ReplayGainCalculator.compute(Tags(trackGain = "-8 dB", trackPeak = "0.99"), Settings())
        assertEquals(-8f, r.gainDb, 1e-4f)
        assertFalse(r.peakLimited)
    }

    @Test
    fun clampsExtremeGain() {
        assertEquals(30f, ReplayGainCalculator.compute(Tags(trackGain = "+99 dB"), noProtect).gainDb, 0f)
        assertEquals(-30f, ReplayGainCalculator.compute(Tags(trackGain = "-99 dB"), noProtect).gainDb, 0f)
    }

    @Test
    fun r128_conversion() {
        // 0 in Q7.8 is exactly −23 LUFS, which is +5 dB below the RG2 reference.
        assertEquals(5f, ReplayGainCalculator.r128ToReplayGainDb(0), 1e-6f)
        // −256 = −1 dB relative to −23 LUFS.
        assertEquals(4f, ReplayGainCalculator.r128ToReplayGainDb(-256), 1e-6f)
        assertEquals(-1f, ReplayGainCalculator.parseR128("-1536")!!, 1e-6f)
        assertEquals(null, ReplayGainCalculator.parseR128("x"))
    }

    @Test
    fun modeOf_parsesStoredValues() {
        assertEquals(Mode.OFF, ReplayGainCalculator.modeOf("off"))
        assertEquals(Mode.ALBUM, ReplayGainCalculator.modeOf("album"))
        assertEquals(Mode.TRACK, ReplayGainCalculator.modeOf("track"))
        assertEquals(Mode.TRACK, ReplayGainCalculator.modeOf(null))
    }

    @Test
    fun peakKnown_saysWhetherTheChosenTagHadAPeak() {
        val withPeak = ReplayGainCalculator.compute(Tags(trackGain = "+4 dB", trackPeak = "0.5"), Settings())
        assertTrue(withPeak.peakKnown)
        val noPeak = ReplayGainCalculator.compute(Tags(trackGain = "+4 dB"), Settings())
        assertFalse(noPeak.peakKnown)
        assertEquals(4f, noPeak.gainDb, 1e-4f)
        val untagged = ReplayGainCalculator.compute(Tags(), Settings(untaggedDb = 2f))
        assertFalse(untagged.peakKnown)
    }
}
