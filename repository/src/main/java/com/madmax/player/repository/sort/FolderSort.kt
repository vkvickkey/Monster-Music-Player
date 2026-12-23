package com.madmax.player.repository.sort

import android.widget.TextView
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.preferences.FoldersPreferences
import com.madmax.player.repository.models.Folder
import com.madmax.player.shared.R

object FolderSort {
    fun List<Folder>.sorted(): List<Folder> {
        return when (FoldersPreferences.getSortStyle()) {
            CommonPreferencesConstants.BY_NAME -> when (FoldersPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedWith(NaturalSort.by(true) { it.name })
                CommonPreferencesConstants.DESCENDING -> sortedWith(NaturalSort.by(false) { it.name })
                else -> this
            }
            CommonPreferencesConstants.BY_NUMBER_OF_SONGS -> when (FoldersPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedBy { it.songCount }
                CommonPreferencesConstants.DESCENDING -> sortedByDescending { it.songCount }
                else -> this
            }
            CommonPreferencesConstants.BY_PATH -> when (FoldersPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedWith(NaturalSort.by(true) { it.path })
                CommonPreferencesConstants.DESCENDING -> sortedWith(NaturalSort.by(false) { it.path })
                else -> this
            }
            else -> this
        }
    }

    fun TextView.setCurrentSortStyle() {
        text = when (FoldersPreferences.getSortStyle()) {
            CommonPreferencesConstants.BY_NAME -> context.getString(R.string.name)
            CommonPreferencesConstants.BY_NUMBER_OF_SONGS -> context.getString(R.string.number_of_songs)
            CommonPreferencesConstants.BY_PATH -> context.getString(R.string.path)
            else -> context.getString(R.string.unknown)
        }
    }

    fun TextView.setCurrentSortOrder() {
        text = when (FoldersPreferences.getSortOrder()) {
            CommonPreferencesConstants.ASCENDING -> context.getString(R.string.normal)
            CommonPreferencesConstants.DESCENDING -> context.getString(R.string.reversed)
            else -> context.getString(R.string.unknown)
        }
    }
}

