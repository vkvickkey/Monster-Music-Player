package com.madmax.player.engine.output

import android.os.Build
import android.util.Log
import com.madmax.player.preferences.AudioPreferences

object OutputBackendSupport {

    private const val TAG = "OutputBackendSupport"

    val isNativeEngineLoaded: Boolean by lazy {
        try {
            System.loadLibrary("madmax_audio_engine")
            true
        } catch (e: UnsatisfiedLinkError) {
            Log.w(TAG, "madmax_audio_engine unavailable — native output backends disabled")
            false
        }
    }

    fun supportedSinks(sdkInt: Int, nativeEngineLoaded: Boolean): List<Int> = buildList {
        if (nativeEngineLoaded) {
            add(AudioPreferences.SINK_OPENSL)
            add(AudioPreferences.SINK_OBOE)
            if (sdkInt >= Build.VERSION_CODES.O) add(AudioPreferences.SINK_AAUDIO)
        }
        add(AudioPreferences.SINK_AUDIO_TRACK)
    }

    fun resolveSink(preferred: Int, sdkInt: Int, nativeEngineLoaded: Boolean): Int {
        val supported = supportedSinks(sdkInt, nativeEngineLoaded)
        return if (preferred in supported) preferred else AudioPreferences.SINK_OPENSL.let {
            if (it in supported) it else AudioPreferences.SINK_AUDIO_TRACK
        }
    }

    fun supportedSinks(): List<Int> = supportedSinks(Build.VERSION.SDK_INT, isNativeEngineLoaded)

    fun resolve(preferred: Int): Int = resolveSink(preferred, Build.VERSION.SDK_INT, isNativeEngineLoaded)
}
