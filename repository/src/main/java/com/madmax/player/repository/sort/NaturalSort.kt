package com.madmax.player.repository.sort

import com.madmax.player.core.library.NaturalOrder

/**
 * Natural-order comparators for list sorting: "2" before "10", case ignored, and a missing
 * value (null, empty or only spaces) always last, whichever direction the list is sorted.
 */
object NaturalSort {

    fun <T> by(ascending: Boolean, key: (T) -> String?): Comparator<T> = Comparator { a, b ->
        val x = key(a)
        val y = key(b)
        if (ascending || x.isNullOrBlank() || y.isNullOrBlank()) NaturalOrder.compare(x, y) else NaturalOrder.compare(y, x)
    }
}
