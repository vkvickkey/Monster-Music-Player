package com.madmax.player.repository.sort

import android.widget.TextView
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.preferences.FolderHierarchyPreferences
import com.madmax.player.repository.models.Audio
import com.madmax.player.repository.models.Folder
import com.madmax.player.shared.R

object FolderHierarchySort {

    fun List<Folder>.sortedHierarchy(): List<Folder> {
        return when (FolderHierarchyPreferences.getSortStyle()) {
            CommonPreferencesConstants.BY_NAME -> when (FolderHierarchyPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedWith(NaturalSort.by(true) { it.name })
                CommonPreferencesConstants.DESCENDING -> sortedWith(NaturalSort.by(false) { it.name })
                else -> this
            }
            CommonPreferencesConstants.BY_NUMBER_OF_SONGS -> when (FolderHierarchyPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedBy { it.songCount }
                CommonPreferencesConstants.DESCENDING -> sortedByDescending { it.songCount }
                else -> this
            }
            CommonPreferencesConstants.BY_PATH -> when (FolderHierarchyPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedWith(NaturalSort.by(true) { it.path })
                CommonPreferencesConstants.DESCENDING -> sortedWith(NaturalSort.by(false) { it.path })
                else -> this
            }
            else -> this
        }
    }

    fun List<Audio>.sortedHierarchySongs(): List<Audio> {
        return when (FolderHierarchyPreferences.getSortStyle()) {
            CommonPreferencesConstants.BY_NAME -> when (FolderHierarchyPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedWith(NaturalSort.by(true) { it.title })
                CommonPreferencesConstants.DESCENDING -> sortedWith(NaturalSort.by(false) { it.title })
                else -> this
            }
            CommonPreferencesConstants.BY_PATH -> when (FolderHierarchyPreferences.getSortOrder()) {
                CommonPreferencesConstants.ASCENDING -> sortedWith(NaturalSort.by(true) { it.uri })
                CommonPreferencesConstants.DESCENDING -> sortedWith(NaturalSort.by(false) { it.uri })
                else -> this
            }
            // "Number of songs" orders the folders; the songs below them go by name, same direction.
            else -> sortedWith(NaturalSort.by(
                    FolderHierarchyPreferences.getSortOrder() != CommonPreferencesConstants.DESCENDING) { it.title })
        }
    }

    fun TextView.setCurrentSortStyle() {
        text = when (FolderHierarchyPreferences.getSortStyle()) {
            CommonPreferencesConstants.BY_NAME -> context.getString(R.string.name)
            CommonPreferencesConstants.BY_NUMBER_OF_SONGS -> context.getString(R.string.number_of_songs_folders)
            CommonPreferencesConstants.BY_PATH -> context.getString(R.string.path)
            else -> context.getString(R.string.unknown)
        }
    }

    fun TextView.setCurrentSortOrder() {
        text = when (FolderHierarchyPreferences.getSortOrder()) {
            CommonPreferencesConstants.ASCENDING -> context.getString(R.string.normal)
            CommonPreferencesConstants.DESCENDING -> context.getString(R.string.reversed)
            else -> context.getString(R.string.unknown)
        }
    }
}

