package com.madmax.player.extensions.fragments

import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.madmax.player.R
import com.madmax.player.adapters.preference.GenericPreferencesAdapter
import com.madmax.player.databinding.FragmentPreferenceAppearanceBinding
import com.madmax.player.databinding.HeaderPreferencesGenericBinding
import com.madmax.player.core.backup.SettingsBackupCodec
import com.madmax.player.decorations.popups.PopupMenuItem
import com.madmax.player.decorations.popups.SharedScrollViewPopup
import com.madmax.player.decorations.views.AppHeader
import com.madmax.player.enums.PreferenceType
import com.madmax.player.models.Preference
import com.madmax.player.manager.SettingsBackup
import com.madmax.player.manager.SettingsReset
import com.madmax.player.engine.managers.EqualizerManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Suppress("unused")
abstract class BasePreferenceFragment : MediaFragment() {

    private var _binding: FragmentPreferenceAppearanceBinding? = null
    protected val binding: FragmentPreferenceAppearanceBinding
        get() = _binding!!

    private var _headerBinding: HeaderPreferencesGenericBinding? = null
    protected val headerBinding: HeaderPreferencesGenericBinding
        get() = _headerBinding!!

    protected open val titleRes: Int = 0
    protected open val iconRes: Int = 0

    override val wantsMiniPlayerVisible: Boolean
        get() = false

    protected open fun getPreferencesList(): List<Preference> = emptyList()

    /** Settings > About > Export Settings: the user picks where the backup file goes. */
    internal val settingsExportLauncher = registerForActivityResult(
            ActivityResultContracts.CreateDocument("application/json")) { uri: Uri? ->
        uri?.let { exportSettingsTo(it) }
    }

    /** Settings > About > Import Settings: the user picks a backup file. */
    internal val settingsImportLauncher = registerForActivityResult(
            ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { importSettingsFrom(it) }
    }

    /** Settings > About > Save diagnostics: the user picks where the text file goes. */
    internal val diagnosticsLauncher = registerForActivityResult(
            ActivityResultContracts.CreateDocument("text/plain")) { uri: Uri? ->
        uri?.let { saveDiagnosticsTo(it) }
    }

    private fun saveDiagnosticsTo(uri: Uri) {
        val appContext = requireContext().applicationContext
        val resolver = appContext.contentResolver
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val message = try {
                val text = SettingsDiagnostics.build(appContext)
                resolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    ?: throw java.io.IOException("No output stream for $uri")
                appContext.getString(R.string.diagnostics_saved)
            } catch (e: Exception) {
                Log.e(TAG, "Diagnostics save failed", e)
                appContext.getString(R.string.settings_file_error)
            }
            withContext(Dispatchers.Main) { showWarning(message) }
        }
    }

    /** Settings > About > Reset settings: pick a category, confirm, then reset it. */
    internal fun resetCategoryPopup(anchor: View) {
        val categories = SettingsReset.CATEGORIES
        SharedScrollViewPopup(
                container = requireContainerView(),
                anchorView = anchor,
                menuItems = categories.map { PopupMenuItem(title = getString(resetCategoryName(it))) },
                onMenuItemClick = { index ->
                    val category = categories.getOrNull(index)
                    if (category != null) {
                        withSureDialog { sure ->
                            if (sure) {
                                val removed = if (category == SettingsReset.CATEGORY_EQUALIZER) {
                                    EqualizerManager.reloadAfter { SettingsReset.reset(category) }
                                } else {
                                    SettingsReset.reset(category)
                                }
                                Log.i(TAG, "Reset category $category: $removed settings")
                                showWarning(getString(R.string.settings_reset_done, removed))
                                refreshPreferences()
                            }
                        }
                    }
                },
                onDismiss = {}
        ).show()
    }

    internal fun resetCategoryName(category: Int): Int = when (category) {
        SettingsReset.CATEGORY_EQUALIZER -> R.string.reset_category_equalizer
        SettingsReset.CATEGORY_PLAYBACK -> R.string.reset_category_playback
        else -> R.string.reset_category_audio
    }

    private fun exportSettingsTo(uri: Uri) {
        val appContext = requireContext().applicationContext
        val resolver = appContext.contentResolver
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val message = try {
                val json = SettingsBackup.export()
                resolver.openOutputStream(uri, "wt")?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                    ?: throw java.io.IOException("No output stream for $uri")
                appContext.getString(R.string.settings_exported)
            } catch (e: Exception) {
                Log.e(TAG, "Settings export failed", e)
                appContext.getString(R.string.settings_file_error)
            }
            withContext(Dispatchers.Main) { showWarning(message) }
        }
    }

    private fun importSettingsFrom(uri: Uri) {
        val appContext = requireContext().applicationContext
        val resolver = appContext.contentResolver
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val message = try {
                // A settings backup is a few kilobytes; refuse anything huge.
                val bytes = resolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw java.io.IOException("No input stream for $uri")
                if (bytes.size > MAX_SETTINGS_BACKUP_BYTES) throw SettingsBackupCodec.BackupFormatException("File too large")
                val result = SettingsBackup.import(String(bytes, Charsets.UTF_8))
                Log.i(TAG, "Settings imported: ${result.applied} applied, ${result.skipped} skipped")
                appContext.getString(R.string.settings_imported, result.applied)
            } catch (e: SettingsBackupCodec.BackupFormatException) {
                Log.w(TAG, "Settings import rejected: ${e.message}")
                appContext.getString(R.string.settings_import_failed)
            } catch (e: Exception) {
                Log.e(TAG, "Settings import failed", e)
                appContext.getString(R.string.settings_file_error)
            }
            withContext(Dispatchers.Main) {
                showWarning(message)
                refreshPreferences()
            }
        }
    }

    /**
     * Rebuilds the list so every row shows the current preference values, e.g. after
     * Auto-Configure changed several of them. Does nothing on screens without this list.
     */
    protected fun refreshPreferences() {
        _binding?.recyclerView?.adapter = GenericPreferencesAdapter(getPreferencesList())
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
        if (titleRes != 0) {
            _binding = FragmentPreferenceAppearanceBinding.inflate(inflater, container, false)
            _headerBinding = HeaderPreferencesGenericBinding.inflate(inflater, container, false)
            return _binding!!.root
        }
        return super.onCreateView(inflater, container, savedInstanceState)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        requireHiddenMiniPlayer()

        if (titleRes != 0) {
            _headerBinding?.title?.text = getString(titleRes)
            _headerBinding?.icon?.setImageResource(iconRes)
            _binding?.header?.setContentView(_headerBinding!!.root)
            _binding?.recyclerView?.setHasFixedSize(false)
            _binding?.recyclerView?.adapter = GenericPreferencesAdapter(getPreferencesList())
            _binding?.header?.attachTo(_binding!!.recyclerView, AppHeader.ScrollMode.HIDE_ON_SCROLL)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
        _headerBinding = null
    }

    /**
     * Bookmarks:
     * Appearance Preferences: [createAppearancePanel]
     * User Interface Preferences: [createUserInterfacePanel]
     * Configuration Preferences: [createConfigurationPreferences]
     * Behavior Preferences: [createBehaviorPanel]
     * Engine Preferences: [createEnginePanel]
     * Library Preferences: [createLibraryPanel]
     * Accessibility Preferences: [createAccessibilityPanel]
     * About Preferences: [createAboutPanel]
     */

    protected fun createAppearancePanel(): List<Preference> = buildAppearancePanel()

    protected fun createUserInterfacePanel(): List<Preference> = buildUserInterfacePanel()

    protected fun createConfigurationPreferences(): List<Preference> = buildConfigurationPreferences()

    protected fun createBehaviorPanel(): List<Preference> = buildBehaviorPanel()

    protected fun createEnginePanel(): List<Preference> = buildEnginePanel()

    protected fun createLibraryPanel(): List<Preference> = buildLibraryPanel()

    protected fun createAccessibilityPanel(): List<Preference> = buildAccessibilityPanel()

    protected fun createAboutPanel(): List<Preference> = buildAboutPanel()

    /*
     * Bridges for the panel files (Settings*Panel.kt). They are extension functions, which
     * cannot call protected members directly.
     */
    internal fun panelContainerView(): ViewGroup = requireContainerView()

    internal fun panelSureDialog(onResult: (Boolean) -> Unit) = withSureDialog(onResult)

    internal fun panelRefreshPreferences() = refreshPreferences()

    /** A popup setting that picks one of [choices], each shown as [label] of it. */
    internal fun choicePopup(title: Int, summary: Int, choices: IntArray, label: (Int) -> String,
                            current: () -> Int, save: (Int) -> Unit) = Preference(
            title = title,
            summary = summary,
            icon = -1,
            type = PreferenceType.POPUP,
            valueProvider = { label(current()) },
            onPreferenceAction = { view, _ ->
                SharedScrollViewPopup(
                        container = requireContainerView(),
                        anchorView = view,
                        menuItems = choices.map { PopupMenuItem(title = label(it)) },
                        onMenuItemClick = { index ->
                            choices.getOrNull(index)?.let { value ->
                                save(value)
                                (view as TextView).text = label(value)
                            }
                        },
                        onDismiss = {}
                ).show()
            }
    )

    companion object {
        private const val TAG = "BasePreferenceFragment"
        private const val MAX_SETTINGS_BACKUP_BYTES = 2 * 1024 * 1024
    }
}
