package com.madmax.player.extensions.fragments

import android.content.Intent
import androidx.core.net.toUri
import com.madmax.player.BuildConfig
import com.madmax.player.R
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.ui.preferences.sub.DeviceTestingFragment
import kotlinx.coroutines.launch

/**
 * Rows of the About settings screen, shown by [BasePreferenceFragment.createAboutPanel].
 * Kept in its own file to keep BasePreferenceFragment small; as an extension it reaches the
 * fragment's protected helpers through the `panel…` bridges declared there.
 */
internal fun BasePreferenceFragment.buildAboutPanel(): List<Preference> {
    val preferences = mutableListOf<Preference>()

    val appHeader = Preference(
            title = R.string.application,
            type = PreferenceType.SUB_HEADER
    )

    val appVersion = Preference(
            title = R.string.version,
            summary = BuildConfig.VERSION_NAME,
            icon = -1,
            type = PreferenceType.INFO
    )

    val socials = Preference(
            title = R.string.socials,
            type = PreferenceType.SUB_HEADER
    )

    /** Link to this app's source code, which the AGPL licence asks us to offer. */
    val sourceCode = Preference(
            title = R.string.github,
            summary = R.string.source_code_summary,
            icon = -1,
            type = PreferenceType.LINK,
            onPreferenceAction = { view, callback ->
                val intent = Intent(Intent.ACTION_VIEW, getString(R.string.source_code_url).toUri())
                startActivity(intent)
            }
    )

    val backupHeader = Preference(title = R.string.settings_backup, type = PreferenceType.SUB_HEADER)

    val exportSettings = Preference(
            title = R.string.export_settings,
            summary = R.string.export_settings_summary,
            icon = -1,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { _, _ ->
                settingsExportLauncher.launch("madmax-settings.json")
            }
    )

    val importSettings = Preference(
            title = R.string.import_settings,
            summary = R.string.import_settings_summary,
            icon = -1,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { _, _ ->
                settingsImportLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
            }
    )

    val resetSettings = Preference(
            title = R.string.reset_settings,
            summary = R.string.reset_settings_summary,
            icon = -1,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { view, _ -> resetCategoryPopup(view) }
    )

    val saveDiagnostics = Preference(
            title = R.string.save_diagnostics,
            summary = R.string.save_diagnostics_summary,
            icon = -1,
            type = PreferenceType.NORMAL,
            onPreferenceAction = { _, _ -> diagnosticsLauncher.launch("madmax-diagnostics.txt") }
    )

    val deviceTesting = Preference(
            title = R.string.device_testing_title,
            summary = R.string.device_testing_summary,
            icon = -1,
            type = PreferenceType.PANEL,
            onPreferenceAction = { _, _ ->
                openFragment(DeviceTestingFragment.newInstance(), DeviceTestingFragment.TAG)
            }
    )

    preferences.add(appHeader)
    preferences.add(appVersion)
    preferences.add(deviceTesting)
    preferences.add(backupHeader)
    preferences.add(exportSettings)
    preferences.add(importSettings)
    preferences.add(resetSettings)
    preferences.add(saveDiagnostics)
    preferences.add(socials)
    preferences.add(sourceCode)

    return preferences
}
