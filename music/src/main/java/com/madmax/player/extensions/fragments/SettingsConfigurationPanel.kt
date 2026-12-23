package com.madmax.player.extensions.fragments

import com.madmax.player.R
import com.madmax.player.core.ui.UiScale
import com.madmax.player.decorations.toggles.MadMaxSwitch
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.preferences.ConfigurationPreferences
import com.madmax.player.ui.preferences.sub.Language
import java.util.function.Supplier

/**
 * Rows of the Configuration settings screen, shown by [BasePreferenceFragment.createConfigurationPreferences].
 * Kept in its own file to keep BasePreferenceFragment small; as an extension it reaches the
 * fragment's protected helpers through the `panel…` bridges declared there.
 */
internal fun BasePreferenceFragment.buildConfigurationPreferences(): List<Preference> {
    val preferences = mutableListOf<Preference>()

    val applicationHeader = Preference(type = PreferenceType.SUB_HEADER, title = R.string.application)

    val keepScreenOn = Preference(
            title = R.string.keep_screen_on,
            summary = R.string.keep_screen_on_summary,
            icon = R.drawable.ic_keep_screen_on,
            type = PreferenceType.SWITCH,
            onPreferenceAction = { view, callback ->
                ConfigurationPreferences.setKeepScreenOn((view as MadMaxSwitch).isChecked)
            },
            valueProvider = Supplier {
                ConfigurationPreferences.isKeepScreenOn()
            }
    )

    val language = Preference(
            title = R.string.language,
            summary = R.string.language_summary,
            icon = R.drawable.ic_translate,
            type = PreferenceType.PANEL,
            onPreferenceAction = { view, callback ->
                openFragment(Language.newInstance(), Language.TAG)
            },
    )

    val uiScale = choicePopup(R.string.ui_scale, R.string.ui_scale_summary, UiScale.CHOICES,
            { getString(R.string.percent_value, it) },
            ConfigurationPreferences::getUiScale,
            {
                if (it != ConfigurationPreferences.getUiScale()) {
                    ConfigurationPreferences.setUiScale(it)
                    // The new density applies when the screen is rebuilt.
                    requireActivity().recreate()
                }
            })

    preferences.add(applicationHeader)
    preferences.add(keepScreenOn)
    preferences.add(language)
    preferences.add(uiScale)

    return preferences
}

private const val TAG = "BasePreferenceFragment"
