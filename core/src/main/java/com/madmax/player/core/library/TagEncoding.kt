package com.madmax.player.core.library

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * Tag encoding (Settings > Library > Tag Encoding).
 *
 * Old ID3v1 / ID3v2 tags written in a local code page (Cyrillic, Greek, Japanese, Chinese...)
 * are stored as plain bytes marked Latin-1, so they are read as garbage such as "Ïåñíÿ".
 * With a code page picked here, text that came out as Latin-1 is decoded again in that code
 * page. Text that is not pure Latin-1, or that does not decode cleanly, is left alone.
 */
object TagEncoding {

    /** Off: tags are used as read. */
    const val AUTO = ""

    /** Code pages offered, as Java charset names; [AUTO] first. */
    val CHARSETS = arrayOf(
            AUTO,
            "windows-1250", // Central European
            "windows-1251", // Cyrillic
            "KOI8-R",       // Russian (KOI8)
            "windows-1253", // Greek
            "windows-1254", // Turkish
            "windows-1255", // Hebrew
            "windows-1256", // Arabic
            "windows-1257", // Baltic
            "windows-1258", // Vietnamese
            "TIS-620",      // Thai
            "Shift_JIS",    // Japanese
            "EUC-KR",       // Korean
            "GBK",          // Chinese (Simplified)
            "Big5",         // Chinese (Traditional)
    )

    /** True when [charset] is [AUTO] or a code page this device can decode. */
    fun isUsable(charset: String): Boolean =
        charset == AUTO || runCatching { Charset.isSupported(charset) }.getOrDefault(false)

    /**
     * Returns [text] decoded again in [charset] when it looks like a misread local code page:
     * every character is in Latin-1 and at least one is above 0x7F. Otherwise [text] as is.
     */
    fun redecode(text: String?, charset: String): String? {
        if (text.isNullOrEmpty() || charset == AUTO || !isUsable(charset)) return text
        var high = false
        for (c in text) {
            if (c.code > 0xFF) return text
            if (c.code > 0x7F) high = true
        }
        if (!high) return text
        val bytes = ByteArray(text.length) { text[it].code.toByte() }
        return try {
            Charset.forName(charset).newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: CharacterCodingException) {
            text
        }
    }
}
