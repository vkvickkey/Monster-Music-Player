package com.madmax.player.core.backup

/**
 * Reads and writes MadMax settings backups: a small JSON document holding typed
 * SharedPreferences values.
 *
 * ```
 * {"app":"MadMax","format":1,"settings":{"eq_bass_db":{"type":"float","value":"2.5"}, ...}}
 * ```
 *
 * Values are stored as strings so Long and Float values survive exactly. Only the types
 * SharedPreferences can hold are supported: Boolean, Int, Long, Float, String and Set<String>.
 * Kept free of Android classes so it can be unit-tested on the JVM.
 */
object SettingsBackupCodec {

    const val APP = "MadMax"
    const val FORMAT = 1

    class BackupFormatException(message: String) : Exception(message)

    fun encode(values: Map<String, Any?>): String {
        val sb = StringBuilder()
        sb.append("{\"app\":").append(quote(APP)).append(",\"format\":").append(FORMAT).append(",\"settings\":{")
        var first = true
        for (key in values.keys.sorted()) {
            val (type, value) = when (val v = values[key]) {
                is Boolean -> "boolean" to quote(v.toString())
                is Int -> "int" to quote(v.toString())
                is Long -> "long" to quote(v.toString())
                is Float -> "float" to quote(v.toString())
                is String -> "string" to quote(v)
                is Set<*> -> "string_set" to v.filterIsInstance<String>().sorted().joinToString(",", "[", "]") { quote(it) }
                else -> continue
            }
            if (!first) sb.append(',')
            first = false
            sb.append('\n').append(quote(key)).append(":{\"type\":").append(quote(type)).append(",\"value\":").append(value).append('}')
        }
        sb.append("\n}}\n")
        return sb.toString()
    }

    /** Returns the typed values in [json]; throws [BackupFormatException] if it is not a MadMax backup. */
    fun decode(json: String): Map<String, Any> {
        val root = Parser(json).parseDocument() as? Map<*, *> ?: throw BackupFormatException("Not a JSON object")
        if (root["app"] != APP) throw BackupFormatException("Not a MadMax settings backup")
        val format = (root["format"] as? String)?.toIntOrNull() ?: throw BackupFormatException("Missing format")
        if (format > FORMAT) throw BackupFormatException("Backup is from a newer MadMax (format $format)")
        val settings = root["settings"] as? Map<*, *> ?: throw BackupFormatException("Missing settings")

        val out = LinkedHashMap<String, Any>()
        for ((k, entry) in settings) {
            val key = k as? String ?: continue
            val e = entry as? Map<*, *> ?: continue
            val raw = e["value"]
            val value: Any? = when (e["type"]) {
                "boolean" -> (raw as? String)?.toBooleanStrictOrNull()
                "int" -> (raw as? String)?.toIntOrNull()
                "long" -> (raw as? String)?.toLongOrNull()
                "float" -> (raw as? String)?.toFloatOrNull()
                "string" -> raw as? String
                "string_set" -> (raw as? List<*>)?.filterIsInstance<String>()?.toSet()
                else -> null
            }
            if (value != null) out[key] = value
        }
        return out
    }

    private fun quote(s: String): String {
        val sb = StringBuilder(s.length + 2).append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        return sb.append('"').toString()
    }

    /** Minimal JSON parser. Numbers are returned as their source text so no precision is lost. */
    private class Parser(private val s: String) {
        private var i = 0

        fun parseDocument(): Any? {
            val v = value()
            ws()
            if (i != s.length) fail("Unexpected text after the document")
            return v
        }

        private fun value(): Any? {
            ws()
            if (i >= s.length) fail("Unexpected end")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c.isDigit()) num() else fail("Unexpected '$c'")
            }
        }

        private fun obj(): Map<String, Any?> {
            val m = LinkedHashMap<String, Any?>()
            i++
            ws()
            if (peek('}')) { i++; return m }
            while (true) {
                ws()
                if (!peek('"')) fail("Expected a key")
                val k = str()
                ws(); expect(':')
                m[k] = value()
                ws()
                if (peek(',')) { i++; continue }
                expect('}')
                return m
            }
        }

        private fun arr(): List<Any?> {
            val l = ArrayList<Any?>()
            i++
            ws()
            if (peek(']')) { i++; return l }
            while (true) {
                l.add(value())
                ws()
                if (peek(',')) { i++; continue }
                expect(']')
                return l
            }
        }

        private fun str(): String {
            i++
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) fail("Unterminated string")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) fail("Bad escape")
                        when (val e = s[i++]) {
                            '"', '\\', '/' -> sb.append(e)
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'u' -> {
                                if (i + 4 > s.length) fail("Bad \\u escape")
                                sb.append(s.substring(i, i + 4).toIntOrNull(16)?.toChar() ?: fail("Bad \\u escape"))
                                i += 4
                            }
                            else -> fail("Bad escape")
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        private fun num(): String {
            val start = i
            while (i < s.length && (s[i].isDigit() || s[i] in "+-.eE")) i++
            return s.substring(start, i)
        }

        private fun literal(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) fail("Unexpected text")
            i += word.length
            return v
        }

        private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        private fun peek(c: Char) = i < s.length && s[i] == c
        private fun expect(c: Char) { if (!peek(c)) fail("Expected '$c'"); i++ }
        private fun fail(msg: String): Nothing = throw BackupFormatException("$msg at position $i")
    }
}
