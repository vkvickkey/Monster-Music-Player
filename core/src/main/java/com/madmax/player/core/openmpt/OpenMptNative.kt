package com.madmax.player.core.openmpt

import java.io.Closeable

/**
 * One tracker module loaded by libopenmpt (JNI in engine/src/main/jni/openmpt/openmpt_jni.cpp).
 * Use only when [OpenMptSupport.isAvailable]. Not thread-safe: one thread at a time.
 */
class OpenMptNative private constructor(private var handle: Long) : Closeable {

    /** Length of the main song in milliseconds; 0 when unknown. */
    val durationMs: Long get() = if (handle != 0L) nativeDurationMs(handle) else 0L

    /** Tracker channels the module uses. */
    val channels: Int get() = if (handle != 0L) nativeNumChannels(handle) else 0

    /** Metadata field: "type" (e.g. "it"), "type_long", "title", "artist", "tracker", "message". */
    fun metadata(key: String): String? = if (handle != 0L) nativeMetadata(handle, key)?.trim()?.ifEmpty { null } else null

    /**
     * Renders up to [frames] stereo frames at [sampleRate] into [out] (interleaved float).
     * Returns the frames written; 0 at the end of the song.
     */
    fun read(sampleRate: Int, out: FloatArray, frames: Int): Int =
            if (handle != 0L) nativeRead(handle, sampleRate, out, frames) else 0

    /** Moves to [ms]; returns where it really is, in milliseconds. */
    fun seekMs(ms: Long): Long = if (handle != 0L) nativeSeekMs(handle, ms.coerceAtLeast(0L)) else 0L

    override fun close() {
        val h = handle
        handle = 0L
        if (h != 0L) nativeClose(h)
    }

    companion object {
        /** Opens a module from its whole file, or returns null when libopenmpt can't. */
        fun open(file: ByteArray): OpenMptNative? {
            val h = nativeOpen(file)
            return if (h != 0L) OpenMptNative(h) else null
        }

        /** 1 = a playable module, 0 = not one, −1 = more header bytes needed. */
        fun probe(header: ByteArray, fileSize: Long): Int = nativeProbe(header, fileSize)

        /** Header bytes libopenmpt recommends for [probe]. */
        fun probeSize(): Int = nativeProbeSize()

        fun version(): String = nativeVersion() ?: "?"

        // Static natives of OpenMptNative (JNI names Java_..._OpenMptNative_<name>). Public, not
        // internal: internal names are mangled on the JVM and would not match the JNI names.
        @JvmStatic external fun nativeOpen(data: ByteArray): Long
        @JvmStatic external fun nativeProbe(header: ByteArray, fileSize: Long): Int
        @JvmStatic external fun nativeProbeSize(): Int
        @JvmStatic external fun nativeVersion(): String?
    }

    private external fun nativeClose(handle: Long)
    private external fun nativeRead(handle: Long, rate: Int, out: FloatArray, frames: Int): Int
    private external fun nativeDurationMs(handle: Long): Long
    private external fun nativeSeekMs(handle: Long, ms: Long): Long
    private external fun nativeMetadata(handle: Long, key: String): String?
    private external fun nativeNumChannels(handle: Long): Int
}
