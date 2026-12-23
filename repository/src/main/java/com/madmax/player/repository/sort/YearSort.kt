package com.madmax.player.repository.sort

import android.widget.TextView
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.preferences.YearPreferences
import com.madmax.player.repository.models.YearGroup
import com.madmax.player.shared.R

object YearSort {
    fun List<YearGroup>.sorted(): List<YearGroup> {
        return when (YearPreferences.getSortStyle()) {
            CommonPreferencesConstants.BY_YEAR -> when (YearPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedWith(compareBy { it.year.toIntOrNull() ?: Int.MIN_VALUE })
                CommonPreferencesConstants.DESCENDING -> sortedWith(compareByDescending { it.year.toIntOrNull() ?: Int.MIN_VALUE })
                else -> this
            }
            CommonPreferencesConstants.BY_NUMBER_OF_SONGS -> when (YearPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedBy { it.songCount }
                CommonPreferencesConstants.DESCENDING -> sortedByDescending { it.songCount }
                else -> this
            }
            else -> this
        }
    }

    fun TextView.setCurrentSortStyle() {
        text = when (YearPreferences.getSortStyle()) {
            CommonPreferencesConstants.BY_YEAR -> context.getString(R.string.year)
            CommonPreferencesConstants.BY_NUMBER_OF_SONGS -> context.getString(R.string.number_of_songs)
            else -> context.getString(R.string.unknown)
        }
    }

    fun TextView.setCurrentSortOrder() {
        text = when (YearPreferences.getSortOrder()) {
            CommonPreferencesConstants.ASCENDING -> context.getString(R.string.normal)
            CommonPreferencesConstants.DESCENDING -> context.getString(R.string.reversed)
            else -> context.getString(R.string.unknown)
        }
    }
}

