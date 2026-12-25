package com.madmax.player.core.openmpt

import android.util.Log

/**
 * Whether this build plays tracker modules (libmadmax_openmpt.so, built only when the libopenmpt
 * source is present; see engine/src/main/jni/openmpt/README.madmax.md). Builds without it must
 * neither scan nor try to play the formats in [TrackerFormats.EXTENSIONS].
 */
object OpenMptSupport {

    private const val TAG = "OpenMptSupport"

    val isAvailable: Boolean by lazy {
        try {
            System.loadLibrary("madmax_openmpt")
            Log.i(TAG, "Tracker modules available (libopenmpt ${OpenMptNative.version()})")
            true
        } catch (e: UnsatisfiedLinkError) {
            Log.i(TAG, "Tracker modules not included in this build")
            false
        }
    }
}
