package com.madmax.player.engine.ffmpeg

import com.madmax.player.core.ffmpeg.FfmpegSupport
import java.io.Closeable
import java.io.IOException

/**
 * JNI wrapper around the native FFmpeg demuxer (engine/src/main/jni/ffmpeg_demux/ffmpeg_demux.cpp).
 * One instance reads one file; it is used from a single loader thread.
 */
class FfmpegDemuxer private constructor(private var handle: Long) : Closeable {

    /** One of [KIND_S16], [KIND_S24], [KIND_S32], [KIND_FLOAT]. */
    val kind: Int
    val channelCount: Int
    val sampleRate: Int
    val bitsPerRawSample: Int
    val formatAndCodec: String = nativeGetCodecName(handle)

    /** Duration in microseconds, or -1 when the file does not say. */
    val durationUs: Long = nativeGetDurationUs(handle)
    val fileSize: Long = nativeGetFileSize(handle)

    init {
        val info = IntArray(4)
        nativeGetInfo(handle, info)
        kind = info[0]
        channelCount = info[1]
        sampleRate = info[2]
        bitsPerRawSample = info[3]
    }

    /** Bytes FFmpeg has read from the file so far (grows through seeks too). */
    val bytesRead: Long get() = nativeGetBytesRead(checkOpen())

    /** Presentation time of the samples returned by the last [read]. */
    val lastPtsUs: Long get() = nativeGetLastPtsUs(checkOpen())

    /**
     * Fills [out] with interleaved little-endian PCM. Returns the byte count, 0 when nothing
     * was produced this time (call again), [RESULT_END] at the end, or [RESULT_ERROR].
     */
    fun read(out: ByteArray): Int = nativeRead(checkOpen(), out)

    /** Seeks to [timeUs] (to the nearest earlier point FFmpeg can decode from). */
    fun seek(timeUs: Long): Boolean = nativeSeek(checkOpen(), timeUs)

    override fun close() {
        if (handle != 0L) {
            nativeClose(handle)
            handle = 0L
        }
    }

    private fun checkOpen(): Long {
        check(handle != 0L) { "FfmpegDemuxer is closed" }
        return handle
    }

    companion object {
        const val KIND_S16 = 0
        const val KIND_S24 = 1
        const val KIND_S32 = 2
        const val KIND_FLOAT = 3

        const val RESULT_END = -1
        const val RESULT_ERROR = -2

        /**
         * Opens the file behind [fd]. The native side duplicates the descriptor, so the caller
         * may close its own copy right away.
         */
        @Throws(IOException::class)
        fun open(fd: Int): FfmpegDemuxer {
            if (!FfmpegSupport.isAvailable) throw IOException("The FFmpeg demuxer is not included in this build")
            val handle = nativeOpen(fd)
            if (handle == 0L) throw IOException(nativeLastError().ifEmpty { "FFmpeg could not open the file" })
            return FfmpegDemuxer(handle)
        }

        fun lastError(): String = if (FfmpegSupport.isAvailable) nativeLastError() else ""

        @JvmStatic private external fun nativeOpen(fd: Int): Long
        @JvmStatic private external fun nativeLastError(): String
        @JvmStatic private external fun nativeGetInfo(handle: Long, info: IntArray)
        @JvmStatic private external fun nativeGetCodecName(handle: Long): String
        @JvmStatic private external fun nativeGetDurationUs(handle: Long): Long
        @JvmStatic private external fun nativeGetFileSize(handle: Long): Long
        @JvmStatic private external fun nativeGetBytesRead(handle: Long): Long
        @JvmStatic private external fun nativeGetLastPtsUs(handle: Long): Long
        @JvmStatic private external fun nativeRead(handle: Long, out: ByteArray): Int
        @JvmStatic private external fun nativeSeek(handle: Long, timeUs: Long): Boolean
        @JvmStatic private external fun nativeClose(handle: Long)
    }
}
