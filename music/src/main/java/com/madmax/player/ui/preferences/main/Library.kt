package com.madmax.player.ui.preferences.main

import android.content.SharedPreferences
import android.os.Bundle
import com.madmax.player.R
import com.madmax.player.extensions.fragments.BasePreferenceFragment
import com.madmax.player.models.Preference
import com.madmax.player.preferences.LibraryPreferences
import com.madmax.player.repository.services.AudioDatabaseService
import com.madmax.player.repository.utils.AudioUtils

class Library : BasePreferenceFragment() {

    override val titleRes: Int
        get() = R.string.library

    override val iconRes: Int
        get() = R.drawable.ic_library

    override fun getPreferencesList(): List<Preference> {
        return createLibraryPanel()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        when (key) {
            LibraryPreferences.MINIMUM_AUDIO_SIZE,
            LibraryPreferences.MINIMUM_AUDIO_LENGTH,
            LibraryPreferences.SKIP_HIDDEN_FILES,
            LibraryPreferences.SKIP_HIDDEN_FOLDERS -> {
                postDelayed {
                    // Any scanner-related preference change requires a fresh scan
                    AudioDatabaseService.refreshScan(requireContext())
                }
            }
            LibraryPreferences.ALBUM_ARTIST_OVER_ARTIST -> {
                AudioUtils.albumArtistOverArtist = LibraryPreferences.isAlbumArtistOverArtist()
            }
        }
    }

    companion object {
        fun newInstance(): Library {
            val args = Bundle()
            val fragment = Library()
            fragment.arguments = args
            return fragment
        }

        const val TAG = "Appearance"
    }
}
