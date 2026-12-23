package com.madmax.player.ui.preferences.main

import android.os.Bundle
import com.madmax.player.R
import com.madmax.player.extensions.fragments.BasePreferenceFragment
import com.madmax.player.models.Preference

class About : BasePreferenceFragment() {

    override val titleRes: Int
        get() = R.string.about

    override val iconRes: Int
        get() = R.drawable.ic_info

    override fun getPreferencesList(): List<Preference> {
        return createAboutPanel()
    }

    companion object {
        fun newInstance(): About {
            val args = Bundle()
            val fragment = About()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "About"
    }
}