package com.madmax.player.ui.panels

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.viewModels
import com.madmax.player.R
import com.madmax.player.adapters.preference.AdapterPreference
import com.madmax.player.databinding.FragmentPreferencesBinding
import com.madmax.player.databinding.HeaderPreferencesBinding
import com.madmax.player.decorations.views.AppHeader
import com.madmax.player.extensions.fragments.MediaFragment
import com.madmax.player.ui.preferences.main.About
import com.madmax.player.ui.preferences.main.Accessibility
import com.madmax.player.ui.preferences.main.Appearance
import com.madmax.player.ui.preferences.main.AudioEngine
import com.madmax.player.ui.preferences.main.Behavior
import com.madmax.player.ui.preferences.main.Configuration
import com.madmax.player.ui.preferences.main.Library
import com.madmax.player.ui.preferences.main.Purchase
import com.madmax.player.ui.preferences.main.UserInterface
import com.madmax.player.ui.subpanels.PreferenceSearch
import com.madmax.player.viewmodels.panels.PreferencesViewModel

class Preferences : MediaFragment() {

    private lateinit var binding: FragmentPreferencesBinding
    private lateinit var headerBinding: HeaderPreferencesBinding

    private var adapter: AdapterPreference? = null

    private val preferencesViewModel: PreferencesViewModel by viewModels({ this })

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {

        binding = FragmentPreferencesBinding.inflate(inflater, container, false)
        headerBinding = HeaderPreferencesBinding.inflate(inflater, container, false)

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireHiddenMiniPlayer()
        binding.header.setContentView(headerBinding.root)
        binding.header.attachTo(binding.recyclerView, AppHeader.ScrollMode.HIDE_ON_SCROLL)

        headerBinding.search.setOnClickListener {
            openFragment(PreferenceSearch.newInstance(), PreferenceSearch.TAG)
        }

        preferencesViewModel.getPreferences().observe(viewLifecycleOwner) { preferences ->
            adapter = AdapterPreference(preferences)
            binding.recyclerView.adapter = adapter

            adapter?.setAdapterPreferenceCallbacks(object : AdapterPreference.Companion.AdapterPreferenceCallbacks {
                override fun onPreferenceClicked(preference: PreferencesViewModel.Companion.Preference, position: Int, view: View) {
                    when (preference.title) {
                        R.string.purchase -> {
                            openFragment(Purchase.newInstance(), Purchase.TAG)
                        }
                        R.string.appearance -> {
                            openFragment(Appearance.newInstance(), Appearance.TAG)
                        }
                        R.string.configration -> {
                            openFragment(Configuration.newInstance(), Configuration.TAG)
                        }
                        R.string.user_interface -> {
                            openFragment(UserInterface.newInstance(), UserInterface.TAG)
                        }
                        R.string.behavior -> {
                            openFragment(Behavior.newInstance(), Behavior.TAG)
                        }
                        R.string.audio -> {
                            openFragment(AudioEngine.newInstance(), AudioEngine.TAG)
                        }
                        R.string.library -> {
                            openFragment(Library.newInstance(), Library.TAG)
                        }
                        R.string.accessibility -> {
                            openFragment(Accessibility.newInstance(), Accessibility.TAG)
                        }
                        R.string.about -> {
                            openFragment(About.newInstance(), About.TAG)
                        }
                    }
                }
            })
        }
    }

    override val wantsMiniPlayerVisible: Boolean
        get() = false

    companion object {
        fun newInstance(): Preferences {
            val args = Bundle()
            val fragment = Preferences()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "Preferences"
    }
}