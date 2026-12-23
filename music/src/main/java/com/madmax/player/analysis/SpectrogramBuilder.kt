package com.madmax.player.analysis

import kotlin.math.log10
import kotlin.math.max

/**
 * Collects one spectrum column per analysed FFT frame and reduces it to a small time × frequency
 * grid of dB levels for the spectrogram in the analysis dialog. Each column groups the FFT bins
 * into [bins] equal-width bands (keeping the loudest bin), and [result] merges neighbouring
 * columns (keeping the louder value) until at most [maxColumns] are left.
 */
class SpectrogramBuilder(private val bins: Int = 128, private val maxColumns: Int = 400) {

    private val columns = ArrayList<FloatArray>()

    /** [power] is |X(k)|² normalised to full scale, for k = 0..N/2. */
    fun addFrame(power: DoubleArray) {
        val column = FloatArray(bins) { FLOOR_DB }
        val perBin = (power.size - 1).toDouble() / bins
        for (k in 1 until power.size) {
            val b = ((k - 1) / perBin).toInt().coerceIn(0, bins - 1)
            val db = if (power[k] > 0.0) (10.0 * log10(power[k])).toFloat() else FLOOR_DB
            if (db > column[b]) column[b] = db
        }
        for (b in 0 until bins) column[b] = max(column[b], FLOOR_DB)
        columns.add(column)
    }

    /** Time-ordered columns (at most [maxColumns]), or null when nothing was added. */
    fun result(): Array<FloatArray>? {
        if (columns.isEmpty()) return null
        val groups = (columns.size + maxColumns - 1) / maxColumns
        val out = ArrayList<FloatArray>()
        var i = 0
        while (i < columns.size) {
            val merged = columns[i].copyOf()
            for (j in i + 1 until minOf(i + groups, columns.size)) {
                val c = columns[j]
                for (b in 0 until bins) if (c[b] > merged[b]) merged[b] = c[b]
            }
            out.add(merged)
            i += groups
        }
        return out.toTypedArray()
    }

    companion object {
        const val FLOOR_DB = -140f
    }
}
