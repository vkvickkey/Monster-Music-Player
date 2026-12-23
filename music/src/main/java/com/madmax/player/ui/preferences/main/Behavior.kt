package com.madmax.player.ui.preferences.main

import android.os.Bundle
import com.madmax.player.R
import com.madmax.player.extensions.fragments.BasePreferenceFragment
import com.madmax.player.models.Preference

class Behavior : BasePreferenceFragment() {

    override val titleRes: Int
        get() = R.string.behavior

    override val iconRes: Int
        get() = R.drawable.ic_behavior

    override fun getPreferencesList(): List<Preference> {
        return createBehaviorPanel()
    }

    companion object {
        fun newInstance(): Behavior {
            val args = Bundle()
            val fragment = Behavior()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "Behavior"
    }
}