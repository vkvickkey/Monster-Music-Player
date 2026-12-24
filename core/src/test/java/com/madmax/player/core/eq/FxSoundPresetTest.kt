package com.madmax.player.core.eq

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FxSoundPresetTest {

    /** Same layout as an FxSound .fac file (CRLF line ends), cut to the lines the reader needs. */
    private fun fac(name: String, mains: IntArray, flags: IntArray, eqOn: Int, gains: FloatArray): String {
        val sb = StringBuilder("CLASS1 : Effect Type\r\n9: Version\r\n$name\r\n0: Double Params Flag\r\n1: Total number of elements\r\n")
        mains.forEachIndexed { i, v -> sb.append("$v: Main $i\r\n") }
        sb.append("0: Element Number\r\n   0: Param 0\r\n7: Number of Application Dependent Integers\r\n0: Number of Application Dependent Reals\r\n0: Number of Application Dependent Strings\r\n")
        flags.forEachIndexed { i, v -> sb.append("$v: Integer[$i]\r\n") }
        sb.append("${gains.size}: Number of EQ Bands\r\n$eqOn: On/Off Flag\r\n")
        val cf = floatArrayOf(62.5f, 121.5f, 225f, 416.5f, 770.5f, 1425f, 2645f, 4895f, 9060f, 13885f)
        gains.forEachIndexed { i, g -> sb.append("Band ${i + 1}\r\n   ${cf[i]}: CF\r\n   $g: Boost/Cut\r\n") }
        return sb.toString()
    }

    @Test
    fun readsTheUsers60RsPreset() {
        val p = FxSoundPreset.parse(FxSoundPreset.SIXTY_RS_FAC)
        assertNotNull(p)
        p!!
        assertEquals("60 RS", p.name)
        assertEquals(64, p.fidelity)
        assertEquals(38, p.surround)
        assertEquals(64, p.ambience)
        assertEquals(51, p.dynamicBoost)
        assertEquals(51, p.bassBoost)
        assertTrue(p.eqOn)
        assertEquals(10, p.bands.size)
        assertEquals(62.5f, p.bands[0].first, 0.001f)
        assertEquals(13885f, p.bands[9].first, 0.001f)
        assertTrue(p.bands.all { it.second == 0f })
    }

    @Test
    fun readsEqGainsAndEffectSwitches() {
        val text = fac("Voice", intArrayOf(72, 0, 0, 0, 95, 0), intArrayOf(1, 0, 0, 1, 0, 0, 2), 1,
                floatArrayOf(0f, -4f, -2f, 2f, 4f, 5f, 3f, 3f, 5f, -11f))
        val p = FxSoundPreset.parse(text)!!
        assertEquals("Voice", p.name)
        assertEquals(-11f, p.bands[9].second, 0.001f)
        assertTrue(p.fidelityOn)
        assertFalse(p.surroundOn)
        assertTrue(p.dynamicBoostOn)
        assertFalse(p.bassBoostOn)
    }

    @Test
    fun rejectsTextThatIsNotAnFxSoundPreset() {
        assertNull(FxSoundPreset.parse(""))
        assertNull(FxSoundPreset.parse("Preamp: -6 dB\nFilter 1: ON PK Fc 100 Hz Gain 3 dB Q 1.0\n"))
        assertFalse(FxSoundPreset.looksLike("Filter 1: ON PK Fc 100 Hz Gain 3 dB Q 1.0"))
        assertTrue(FxSoundPreset.looksLike(FxSoundPreset.SIXTY_RS_FAC))
    }

    @Test
    fun outOfRangeValuesAreClamped() {
        val text = fac("Loud", intArrayOf(500, -3, 0, 0, 127, 0), intArrayOf(1, 1, 1, 1, 1, 0, 2), 1,
                floatArrayOf(40f, -40f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f))
        val p = FxSoundPreset.parse(text)!!
        assertEquals(127, p.fidelity)
        assertEquals(0, p.surround)
        val s = FxSoundPreset.toSound(p)
        assertEquals(12f, s.bands[0].gainDb, 0.001f)
        assertEquals(-12f, s.bands[1].gainDb, 0.001f)
    }

    @Test
    fun mapsSlidersOntoMadMaxEffects() {
        val s = FxSoundPreset.toSound(FxSoundPreset.parse(FxSoundPreset.SIXTY_RS_FAC)!!)
        // 0..127 becomes 0..100 %.
        assertTrue(s.clarityOn); assertEquals(50, s.clarityAmount)
        assertTrue(s.spatialOn); assertEquals(30, s.spatialAmount)
        assertTrue(s.levelerOn); assertEquals(40, s.levelerAmount)
        assertTrue(s.bassOn); assertEquals(40, s.bassAmount)
        // Ambience 50 % becomes a light reverb, not half wet.
        assertEquals(0.125f, s.reverbMix, 0.002f)
        assertTrue(s.eqOn)
        assertEquals(10, s.bands.size)
        assertEquals(FxSoundPreset.BAND_Q, s.bands[3].q, 0.001f)
        assertFalse(s.eqChangesSound)
    }

    @Test
    fun myPcGeneralSoundMatchesTheFxSoundScreen() {
        val s = FxSoundPreset.toSound(FxSoundPreset.MY_PC_GENERAL)
        // FxSound's sliders show 0..10: Clarity 4, Ambience 0, Surround 2, Dynamic Boost 5, Bass Boost 5.
        assertTrue(s.clarityOn); assertEquals(40, s.clarityAmount)
        assertEquals(0f, s.reverbMix, 0f)
        assertTrue(s.spatialOn); assertEquals(20, s.spatialAmount)
        assertTrue(s.levelerOn); assertEquals(50, s.levelerAmount)
        assertTrue(s.bassOn); assertEquals(50, s.bassAmount)
        // FxSound's 15-band EQ, 25 Hz .. 16 kHz, 2/3 octave apart.
        assertEquals(15, s.bands.size)
        assertEquals(25f, s.bands.first().frequencyHz, 0f)
        assertEquals(16000f, s.bands.last().frequencyHz, 0f)
        assertEquals(listOf(0f, 0f, 0f, 1f, 2f, 2f, 0f, 0f, -1f, 0f, 0f, -1f, -2f, -1f, 0f), s.bands.map { it.gainDb })
        assertEquals(FxSoundPreset.BAND_Q_15, s.bands[5].q, 0.001f)
        assertTrue(s.eqChangesSound)
    }

    @Test
    fun soundBecomesParametricBandsText() {
        val s = FxSoundPreset.toSound(FxSoundPreset.MY_PC_GENERAL)
        val raw = s.toPeqRaw(color = 7)
        val parts = raw.split("|")
        assertEquals(15, parts.size)
        // gain:q:frequency:color:type (0 = peaking), the same text saved presets use.
        assertEquals("2.00:2.15:160.00:7:0", parts[4])
    }

    @Test
    fun effectSwitchedOffOrAtZeroStaysOff() {
        val text = fac("Voice", intArrayOf(72, 0, 0, 0, 95, 60), intArrayOf(1, 0, 0, 1, 0, 0, 2), 1,
                FloatArray(10))
        val s = FxSoundPreset.toSound(FxSoundPreset.parse(text)!!)
        assertFalse(s.spatialOn)        // value 0
        assertFalse(s.bassOn)           // value 60 but switched off
        assertEquals(0f, s.reverbMix, 0f)
        assertTrue(s.clarityOn)
    }

    @Test
    fun effectsSurviveSavingAndLoading() {
        val s = FxSoundPreset.toSound(FxSoundPreset.parse(FxSoundPreset.SIXTY_RS_FAC)!!)
        val back = FxSoundSound.decodeEffects(s.encodeEffects())
        assertNotNull(back)
        assertEquals(s.copy(bands = emptyList()), back!!.copy(bands = emptyList()))
        assertNull(FxSoundSound.decodeEffects("garbage"))
        assertNull(FxSoundSound.decodeEffects(null))
    }
}
