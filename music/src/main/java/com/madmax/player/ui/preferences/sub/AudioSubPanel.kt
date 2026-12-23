package com.madmax.player.ui.preferences.sub

import android.os.Bundle
import com.madmax.player.R
import com.madmax.player.extensions.fragments.BasePreferenceFragment
import com.madmax.player.extensions.fragments.buildEngineSection
import com.madmax.player.models.Preference

/**
 * Reusable sub-screen for Poweramp-style tap-in Audio categories:
 * `fade`, `rg`, `focus`, `tone`, `resampler`, `dvc`, `output`, `decoder`,
 * `visualizer`, `headset`, `playback`.
 */
class AudioSubPanel : BasePreferenceFragment() {

    private val section: String
        get() = arguments?.getString(ARG_SECTION) ?: SECTION_OUTPUT

    override val titleRes: Int
        get() = when (section) {
            SECTION_FADE -> R.string.crossfade
            SECTION_RG -> R.string.replay_gain
            SECTION_FOCUS -> R.string.audio_focus
            SECTION_TONE -> R.string.pa_section_eq_tone
            SECTION_RESAMPLER -> R.string.resampler_quality
            SECTION_DVC -> R.string.dvc
            SECTION_OUTPUT -> R.string.output
            SECTION_DECODER -> R.string.decoder
            SECTION_VISUALIZER -> R.string.visualizer
            SECTION_HEADSET -> R.string.pa_section_headset_bt
            SECTION_PLAYBACK -> R.string.pa_section_playback_tweaks
            else -> R.string.audio
        }

    override val iconRes: Int
        get() = when (section) {
            SECTION_FADE -> R.drawable.ic_join_right
            SECTION_RG -> R.drawable.ic_volume_up
            SECTION_FOCUS -> R.drawable.ic_volume_up
            SECTION_TONE -> R.drawable.ic_equalizer_16dp
            SECTION_RESAMPLER -> R.drawable.ic_waves
            SECTION_DVC -> R.drawable.ic_volume_up
            SECTION_OUTPUT -> R.drawable.ic_speaker
            SECTION_DECODER -> R.drawable.ic_memory
            SECTION_VISUALIZER -> R.drawable.ic_graphic_eq
            SECTION_HEADSET -> R.drawable.ic_headset
            SECTION_PLAYBACK -> R.drawable.ic_settings
            else -> R.drawable.ic_volume_up
        }

    override fun getPreferencesList(): List<Preference> {
        return buildEngineSection(section)
    }

    companion object {
        private const val ARG_SECTION = "audio_section"

        const val SECTION_FADE = "fade"
        const val SECTION_RG = "rg"
        const val SECTION_FOCUS = "focus"
        const val SECTION_TONE = "tone"
        const val SECTION_RESAMPLER = "resampler"
        const val SECTION_DVC = "dvc"
        const val SECTION_OUTPUT = "output"
        const val SECTION_DECODER = "decoder"
        const val SECTION_VISUALIZER = "visualizer"
        const val SECTION_HEADSET = "headset"
        const val SECTION_PLAYBACK = "playback"

        fun newInstance(section: String): AudioSubPanel {
            return AudioSubPanel().apply {
                arguments = Bundle().apply {
                    putString(ARG_SECTION, section)
                }
            }
        }

        fun tagFor(section: String): String = "AudioSubPanel_$section"
    }
}
