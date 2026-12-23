package com.madmax.player.ui.preferences.sub

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.madmax.player.adapters.preference.AdapterLanguage
import com.madmax.player.databinding.FragmentGenericRecyclerViewBinding
import com.madmax.player.extensions.fragments.MediaFragment
import com.madmax.player.preferences.ConfigurationPreferences

class Language : MediaFragment() {

    private lateinit var binding: FragmentGenericRecyclerViewBinding

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        binding = FragmentGenericRecyclerViewBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        postponeEnterTransition()

        binding.recyclerView.adapter = AdapterLanguage()
        binding.recyclerView.scheduleLayoutAnimation()

        view.startTransitionOnPreDraw()
        requireHiddenMiniPlayer()
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        when (key) {
            ConfigurationPreferences.LANGUAGE -> {
                requireActivity().recreate()
            }
        }
    }

    override fun getTransitionType(): TransitionType {
        return TransitionType.DRIFT
    }

    override val wantsMiniPlayerVisible: Boolean
        get() = false

    companion object {
        fun newInstance(): Language {
            val args = Bundle()
            val fragment = Language()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "TypeFaces"
    }
}