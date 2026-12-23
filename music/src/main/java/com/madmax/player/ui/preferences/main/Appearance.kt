package com.madmax.player.ui.preferences.main

import android.os.Bundle
import com.madmax.player.R
import com.madmax.player.extensions.fragments.BasePreferenceFragment
import com.madmax.player.models.Preference

class Appearance : BasePreferenceFragment() {

    override val titleRes: Int
        get() = R.string.appearance

    override val iconRes: Int
        get() = R.drawable.ic_water_drop

    override fun getPreferencesList(): List<Preference> {
        return createAppearancePanel()
    }

    companion object {
        fun newInstance(): Appearance {
            val args = Bundle()
            val fragment = Appearance()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "Appearance"
    }
}