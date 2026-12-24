package com.madmax.player.core.eq

/**
 * Decodes a small text file whose encoding isn't known: UTF-8 (with or without BOM) or
 * UTF-16 LE/BE (with a BOM, or without one when every other byte is 0, as Windows tools write).
 */
object TextDecode {
    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val n = minOf(bytes.size, 256) / 2 * 2
        if (n >= 4) {
            var zeroOdd = 0
            var zeroEven = 0
            for (i in 0 until n step 2) {
                if (bytes[i] == 0.toByte()) zeroEven++
                if (bytes[i + 1] == 0.toByte()) zeroOdd++
            }
            val half = n / 2
            if (zeroOdd * 10 >= half * 9) return String(bytes, Charsets.UTF_16LE)
            if (zeroEven * 10 >= half * 9) return String(bytes, Charsets.UTF_16BE)
        }
        return String(bytes, Charsets.UTF_8)
    }
}
