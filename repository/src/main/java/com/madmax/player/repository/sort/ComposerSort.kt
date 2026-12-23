package com.madmax.player.repository.sort

import androidx.appcompat.widget.AppCompatTextView
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.preferences.ComposerPreferences
import com.madmax.player.preferences.LibraryPreferences
import com.madmax.player.repository.models.Artist
import com.madmax.player.shared.R

object ComposerSort {

    fun List<Artist>.sortedComposers(): List<Artist> {
        val ignoreArticles = LibraryPreferences.isIgnoreArticlesInSort()
        return when (ComposerPreferences.getComposerSort()) {
            CommonPreferencesConstants.BY_NAME -> when (ComposerPreferences.getSortingStyle()) {
                CommonPreferencesConstants.ASCENDING -> sortedBy { SortKey.of(it.name, ignoreArticles) }
                CommonPreferencesConstants.DESCENDING -> sortedByDescending { SortKey.of(it.name, ignoreArticles) }
                else -> this
            }
            CommonPreferencesConstants.BY_NUMBER_OF_SONGS -> when (ComposerPreferences.getSortingStyle()) {
                CommonPreferencesConstants.ASCENDING -> sortedBy { it.trackCount }
                CommonPreferencesConstants.DESCENDING -> sortedByDescending { it.trackCount }
                else -> this
            }
            else -> this
        }
    }

    fun AppCompatTextView.setCurrentSortStyle() {
        text = when (ComposerPreferences.getComposerSort()) {
            CommonPreferencesConstants.BY_NAME -> context.getString(R.string.name)
            CommonPreferencesConstants.BY_NUMBER_OF_SONGS -> context.getString(R.string.number_of_songs)
            else -> context.getString(R.string.unknown)
        }
    }

    fun AppCompatTextView.setCurrentSortOrder() {
        text = when (ComposerPreferences.getSortingStyle()) {
            CommonPreferencesConstants.ASCENDING -> context.getString(R.string.normal)
            CommonPreferencesConstants.DESCENDING -> context.getString(R.string.reversed)
            else -> context.getString(R.string.unknown)
        }
    }
}

