package com.madmax.player.core.library

/**
 * Compares text the way people read it: runs of digits compare as numbers
 * ("2" before "10"), letters ignore case, and a missing value (null, empty or only spaces)
 * sorts after any text.
 */
object NaturalOrder {

    val COMPARATOR: Comparator<String?> = Comparator { a, b -> compare(a, b) }

    fun compare(a: String?, b: String?): Int {
        val noA = a.isNullOrBlank()
        val noB = b.isNullOrBlank()
        if (noA) return if (noB) 0 else 1
        if (noB) return -1
        a!!
        b!!

        var i = 0
        var j = 0
        var tie = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isAsciiDigit() && cb.isAsciiDigit()) {
                val startA = i
                val startB = j
                while (i < a.length && a[i].isAsciiDigit()) i++
                while (j < b.length && b[j].isAsciiDigit()) j++
                val numA = a.substring(startA, i).trimStart('0')
                val numB = b.substring(startB, j).trimStart('0')
                if (numA.length != numB.length) return numA.length - numB.length
                val byDigits = numA.compareTo(numB)
                if (byDigits != 0) return byDigits
                if (tie == 0) tie = (i - startA) - (j - startB)
            } else {
                val la = ca.lowercaseChar()
                val lb = cb.lowercaseChar()
                if (la != lb) return la.compareTo(lb)
                i++
                j++
            }
        }
        val rest = (a.length - i) - (b.length - j)
        return if (rest != 0) rest else tie
    }

    /** Only 0-9 count as numbers; other scripts' digits sort as text so the order stays consistent. */
    private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
}
