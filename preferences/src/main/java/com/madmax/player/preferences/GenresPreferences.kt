package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.constants.CommonPreferencesConstants.ASCENDING
import com.madmax.player.constants.CommonPreferencesConstants.BY_NAME
import com.madmax.player.constants.CommonPreferencesConstants.toLayoutMode
import com.madmax.player.core.singletons.AppOrientation
import com.madmax.player.manager.SharedPreferences

object GenresPreferences {

    const val GRID_SIZE_PORTRAIT = "genres_grid_size_portrait1"
    const val GRID_SIZE_LANDSCAPE = "genres_grid_size_landscape1"
    const val GENRE_SORT_STYLE = "genre_sort"
    const val SORT_ORDER = "genre_sorting_style"

    // --------------------------------------------------------------------------------------------

    /**
     * Returns the current [CommonPreferencesConstants.LayoutMode] for the given orientation.
     */
    fun getGridSize(): CommonPreferencesConstants.LayoutMode {
        return if (AppOrientation.isLandscape()) {
            SharedPreferences.getSharedPreferences()
                .getString(GRID_SIZE_LANDSCAPE, CommonPreferencesConstants.LayoutMode.GRID_TWO.name)!!.toLayoutMode()
        } else {
            SharedPreferences.getSharedPreferences()
                .getString(GRID_SIZE_PORTRAIT, CommonPreferencesConstants.LayoutMode.LIST_ONE.name)!!.toLayoutMode()
        }
    }

    /**
     * Persists the [CommonPreferencesConstants.LayoutMode] for the current orientation.
     *
     * @param mode the layout mode to save
     */
    fun setGridSize(mode: CommonPreferencesConstants.LayoutMode) {
        if (AppOrientation.isLandscape()) {
            SharedPreferences.getSharedPreferences().edit { putString(GRID_SIZE_LANDSCAPE, mode.name) }
        } else {
            SharedPreferences.getSharedPreferences().edit { putString(GRID_SIZE_PORTRAIT, mode.name) }
        }
    }

    // --------------------------------------------------------------------------------------------

    fun getSortStyle(): Int {
        return SharedPreferences.getSharedPreferences().getInt(GENRE_SORT_STYLE, BY_NAME)
    }

    fun setSortStyle(sort: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(GENRE_SORT_STYLE, sort) }
    }

    // --------------------------------------------------------------------------------------------

    fun getSortOrder(): Int {
        return SharedPreferences.getSharedPreferences().getInt(SORT_ORDER, ASCENDING)
    }

    fun setSortOrder(order: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(SORT_ORDER, order) }
    }
}