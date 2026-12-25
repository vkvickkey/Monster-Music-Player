package com.madmax.player.core.audioinfo

/**
 * What the settings ask for against what the output really runs, for Audio Info. An output can
 * refuse a request (AAudio falls back to AudioTrack, a phone opens float instead of 24-bit, a DAC
 * runs another rate); a row whose two sides differ says so instead of showing the request as fact.
 */
object RequestedActual {

    /** [actual] is blank when the output doesn't report it. */
    data class Row(val what: String, val requested: String, val actual: String) {
        val known: Boolean get() = actual.isNotBlank()

        val differs: Boolean get() = known && requested.isNotBlank() && !requested.equals(actual, ignoreCase = true)

        fun label(): String = when {
            !known -> "$what: $requested (not reported back)"
            requested.isBlank() -> "$what: $actual"
            differs -> "$what: set $requested, running $actual"
            else -> "$what: $actual, as set"
        }
    }

    /** Rows worth showing: ones with something on either side. */
    fun rows(vararg rows: Row?): List<Row> = rows.filterNotNull().filter { it.requested.isNotBlank() || it.actual.isNotBlank() }

    /** "48 kHz", or blank for 0. */
    fun rate(hz: Int): String = if (hz > 0) AudioInfoLabels.khz(hz) else ""

    /** The integer depth an output takes: "16-bit integer", "32-bit float" for 0, blank when unknown. */
    fun bits(bits: Int): String = when {
        bits == 0 -> "32-bit float"
        bits > 0 -> "$bits-bit integer"
        else -> ""
    }

    /** Buffer length in ms, rounded to 5 ms; blank for 0. */
    fun ms(ms: Int): String = if (ms > 0) "${(ms + 2) / 5 * 5} ms" else ""
}
