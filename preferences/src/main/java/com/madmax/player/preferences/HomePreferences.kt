package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.constants.CommonPreferencesConstants
import com.madmax.player.core.library.MixSize
import com.madmax.player.manager.SharedPreferences

object HomePreferences {

    // Home layout type (list / grid)
    const val HOME_LAYOUT_TYPE = "home_layout_type"

    // ---------------------------------------------------------------------------------------- //

    fun getHomeLayoutType(): Int {
        return SharedPreferences.getSharedPreferences()
            .getInt(HOME_LAYOUT_TYPE, CommonPreferencesConstants.GRID_TYPE_LIST)
    }

    fun setHomeLayoutType(type: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(HOME_LAYOUT_TYPE, type)
        }
    }

    /** Songs per generated mix: one of `MixSize.CHOICES` (core.library). */
    const val MIX_SIZE = "mix_size"

    fun getMixSize(): Int {
        return MixSize.coerce(SharedPreferences.getSharedPreferences().getInt(MIX_SIZE, MixSize.DEFAULT))
    }

    fun setMixSize(size: Int) {
        SharedPreferences.getSharedPreferences().edit {
            putInt(MIX_SIZE, MixSize.coerce(size))
        }
    }
}