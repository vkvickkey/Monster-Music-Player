package com.madmax.player.engine.output

import com.madmax.player.preferences.AudioPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutputBackendSupportTest {

    @Test
    fun openSlAndOboeRequireNativeEngine() {
        val withoutNative = OutputBackendSupport.supportedSinks(33, false)
        assertEquals(listOf(AudioPreferences.SINK_AUDIO_TRACK), withoutNative)
        assertFalse(withoutNative.contains(AudioPreferences.SINK_OPENSL))
        assertFalse(withoutNative.contains(AudioPreferences.SINK_OBOE))
    }

    @Test
    fun aAudioRequiresApi26() {
        val legacy = OutputBackendSupport.supportedSinks(25, true)
        assertEquals(listOf(AudioPreferences.SINK_OPENSL, AudioPreferences.SINK_OBOE,
            AudioPreferences.SINK_AUDIO_TRACK), legacy)
        assertFalse(legacy.contains(AudioPreferences.SINK_AAUDIO))

        val modern = OutputBackendSupport.supportedSinks(26, true)
        assertTrue(modern.contains(AudioPreferences.SINK_AAUDIO))
        assertEquals(4, modern.size)
    }

    @Test
    fun resolveKeepsSupportedChoice() {
        assertEquals(AudioPreferences.SINK_AAUDIO,
            OutputBackendSupport.resolveSink(AudioPreferences.SINK_AAUDIO, 30, true))
        assertEquals(AudioPreferences.SINK_OBOE,
            OutputBackendSupport.resolveSink(AudioPreferences.SINK_OBOE, 25, true))
        assertEquals(AudioPreferences.SINK_AUDIO_TRACK,
            OutputBackendSupport.resolveSink(AudioPreferences.SINK_AUDIO_TRACK, 30, false))
    }

    @Test
    fun resolveFallsBackToOpenSlThenAudioTrack() {
        assertEquals(AudioPreferences.SINK_OPENSL,
            OutputBackendSupport.resolveSink(AudioPreferences.SINK_AAUDIO, 25, true))
        assertEquals(AudioPreferences.SINK_AUDIO_TRACK,
            OutputBackendSupport.resolveSink(AudioPreferences.SINK_OPENSL, 30, false))
        assertEquals(AudioPreferences.SINK_OPENSL,
            OutputBackendSupport.resolveSink(99, 30, true))
    }

    @Test
    fun openSlIsAlwaysThePreferredNativeDefaultWhenAvailable() {
        assertEquals(AudioPreferences.SINK_OPENSL,
            OutputBackendSupport.resolveSink(AudioPreferences.SINK_OPENSL, 25, true))
        assertEquals(AudioPreferences.SINK_OPENSL,
            OutputBackendSupport.resolveSink(AudioPreferences.SINK_OPENSL, 33, true))
    }
}
