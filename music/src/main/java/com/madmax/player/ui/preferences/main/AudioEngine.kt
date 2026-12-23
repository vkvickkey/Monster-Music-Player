package com.madmax.player.ui.preferences.main

import android.os.Bundle
import com.madmax.player.R
import com.madmax.player.extensions.fragments.BasePreferenceFragment
import com.madmax.player.models.Preference

class AudioEngine : BasePreferenceFragment() {

    override val titleRes: Int
        get() = R.string.audio

    override val iconRes: Int
        get() = R.drawable.ic_volume_up

    override fun getPreferencesList(): List<Preference> {
        return createEnginePanel()
    }

    companion object {
        fun newInstance(): AudioEngine {
            val args = Bundle()
            val fragment = AudioEngine()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "AudioEngine"
    }
}