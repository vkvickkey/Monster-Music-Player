package com.madmax.player.ui.preferences.main

import android.content.SharedPreferences
import android.os.Bundle
import com.madmax.player.R
import com.madmax.player.extensions.fragments.BasePreferenceFragment
import com.madmax.player.models.Preference
import com.madmax.player.preferences.UserInterfacePreferences

class Configuration : BasePreferenceFragment() {

    override val titleRes: Int
        get() = R.string.configration

    override val iconRes: Int
        get() = R.drawable.ic_app_settings

    override fun getPreferencesList(): List<Preference> {
        return createConfigurationPreferences()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        when (key) {
            UserInterfacePreferences.HOME_INTERFACE -> {

            }
            UserInterfacePreferences.PLAYER_INTERFACE -> {

            }
        }
    }

    companion object {
        fun newInstance(): Configuration {
            val args = Bundle()
            val fragment = Configuration()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "Configuration"
    }
}