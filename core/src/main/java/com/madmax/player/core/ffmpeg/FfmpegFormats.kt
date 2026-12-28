package com.madmax.player.core.ffmpeg

/**
 * Formats that only MadMax's FFmpeg demuxer can play (Media3 has no extractor for them),
 * and the byte patterns that identify them. Pure Kotlin so it can be unit-tested on the JVM.
 */
object FfmpegFormats {

    enum class Container(val label: String) {
        APE("Monkey's Audio"),
        ASF("Windows Media Audio"),
        TAK("TAK"),
        WAVPACK("WavPack"),
        MUSEPACK_SV7("Musepack SV7"),
        MUSEPACK_SV8("Musepack SV8"),
        TTA("True Audio"),
        DSF("DSD (DSF)"),
        DSDIFF("DSD (DSDIFF)")
    }

    /** File extensions handled by the demuxer, lower case, without the dot. */
    val EXTENSIONS: Set<String> = setOf(
            "ape", "wma", "tak", "wv", "mpc", "mp+", "mpp", "tta", "dsf", "dff"
    )

    /** Bytes [detect] needs. */
    const val HEADER_BYTES = 16

    private val ASF_GUID = byteArrayOf(
            0x30, 0x26, 0xB2.toByte(), 0x75, 0x8E.toByte(), 0x66, 0xCF.toByte(), 0x11,
            0xA6.toByte(), 0xD9.toByte(), 0x00, 0xAA.toByte(), 0x00, 0x62, 0xCE.toByte(), 0x6C
    )

    /** True when [nameOrPath] (a file name, path or decoded URI segment) ends in one of [EXTENSIONS]. */
    fun hasExtension(nameOrPath: String?): Boolean {
        if (nameOrPath.isNullOrEmpty()) return false
        val name = nameOrPath.substringAfterLast('/')
        val dot = name.lastIndexOf('.')
        if (dot < 0 || dot == name.length - 1) return false
        return name.substring(dot + 1).lowercase() in EXTENSIONS
    }

    /**
     * Total size in bytes of an ID3v2 tag at the start of [header] (10-byte header, body and
     * optional footer), 0 when there is no tag, or -1 when the tag header is damaged.
     */
    fun id3v2Size(header: ByteArray): Int {
        if (header.size < 10) return 0
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) return 0
        var size = 0
        for (i in 6..9) {
            val b = header[i].toInt() and 0xFF
            if (b >= 0x80) return -1  // sizes are "syncsafe": the top bit of each byte is zero
            size = (size shl 7) or b
        }
        val footer = if ((header[5].toInt() and 0x10) != 0) 10 else 0
        return 10 + size + footer
    }

    /** Identifies the container from the first [HEADER_BYTES] bytes (after any ID3v2 tag). */
    fun detect(header: ByteArray): Container? {
        if (header.size < 4) return null
        return when {
            startsWith(header, "MAC ") -> Container.APE
            startsWith(header, "tBaK") -> Container.TAK
            startsWith(header, "wvpk") -> Container.WAVPACK
            startsWith(header, "MPCK") -> Container.MUSEPACK_SV8
            startsWith(header, "MP+") -> Container.MUSEPACK_SV7
            startsWith(header, "TTA1") -> Container.TTA
            startsWith(header, "DSD ") -> Container.DSF
            startsWith(header, "FRM8") && header.size >= 16 && matches(header, 12, "DSD ") -> Container.DSDIFF
            header.size >= ASF_GUID.size && ASF_GUID.indices.all { header[it] == ASF_GUID[it] } -> Container.ASF
            else -> null
        }
    }

    /**
     * Byte offset to restart reading from for a seek to [timeUs], assuming a roughly constant
     * bitrate. Only used to keep Media3's loading progress in step; FFmpeg does the real seek.
     */
    fun estimateBytePosition(timeUs: Long, durationUs: Long, fileSize: Long): Long {
        if (durationUs <= 0 || fileSize <= 0) return 0
        val t = timeUs.coerceIn(0, durationUs)
        val pos = (fileSize.toDouble() * t.toDouble() / durationUs.toDouble()).toLong()
        return pos.coerceIn(0, fileSize - 1)
    }

    /**
     * Average container bitrate in bits/sec derived from [fileSize] bytes and [durationUs]
     * microseconds, or -1 when either value is missing or non-positive.
     */
    fun estimateAverageBitrateBps(fileSize: Long, durationUs: Long): Int {
        if (fileSize <= 0L || durationUs <= 0L) return -1
        val bps = (fileSize.toDouble() * 8.0 * 1_000_000.0) / durationUs.toDouble()
        if (!bps.isFinite() || bps <= 0.0) return -1
        return bps.coerceAtMost(Int.MAX_VALUE.toDouble()).toInt()
    }

    /** Every MIME type [mimeTypeForDemuxer] can return. */
    val DEMUXER_MIME_TYPES: Set<String> = setOf(
            "audio/x-ape", "audio/x-ms-wma", "audio/x-tak", "audio/x-wavpack",
            "audio/x-musepack", "audio/x-tta", "audio/x-dsf", "audio/x-dff")

    /**
     * Container MIME type for an FFmpeg demuxer name ("ape", "asf", "tak", "wv", "mpc",
     * "mpc8", "tta", "dsf", "iff"), used to label the source format in Audio Info.
     */
    fun mimeTypeForDemuxer(demuxerName: String): String? = when (demuxerName) {
        "ape" -> "audio/x-ape"
        "asf" -> "audio/x-ms-wma"
        "tak" -> "audio/x-tak"
        "wv" -> "audio/x-wavpack"
        "mpc", "mpc8" -> "audio/x-musepack"
        "tta" -> "audio/x-tta"
        "dsf" -> "audio/x-dsf"
        "iff" -> "audio/x-dff"
        else -> null
    }

    private fun startsWith(header: ByteArray, text: String) = matches(header, 0, text)

    private fun matches(header: ByteArray, offset: Int, text: String): Boolean {
        if (header.size < offset + text.length) return false
        return text.indices.all { header[offset + it] == text[it].code.toByte() }
    }
}
