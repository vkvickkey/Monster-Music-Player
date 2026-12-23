package com.madmax.player.preferences

import androidx.core.content.edit
import com.madmax.player.manager.SharedPreferences

object ConfigurationPreferences {

    private const val KEEP_SCREEN_ON = "keep_screen_on"

    const val LANGUAGE = "language_of_app"

    /** Interface size in percent (`UiScale.CHOICES`, core.ui); 100 = the system size. */
    const val UI_SCALE = "ui_scale_percent"

    fun getUiScale(): Int = SharedPreferences.getSharedPreferences().getInt(UI_SCALE, 100)

    fun setUiScale(percent: Int) {
        SharedPreferences.getSharedPreferences().edit { putInt(UI_SCALE, percent) }
    }

    fun setKeepScreenOn(value: Boolean) {
        SharedPreferences.getSharedPreferences().edit { putBoolean(KEEP_SCREEN_ON, value) }
    }

    fun isKeepScreenOn(): Boolean {
        return SharedPreferences.getSharedPreferences().getBoolean(KEEP_SCREEN_ON, false)
    }

    // ---------------------------------------------------------------------------------------------------------- //

    fun setAppLanguage(value: String) {
        SharedPreferences.getSharedPreferences().edit().putString(LANGUAGE, value).apply()
    }

    fun getAppLanguage(): String {
        return SharedPreferences.getSharedPreferences().getString(LANGUAGE, "default")!!
    }
}
