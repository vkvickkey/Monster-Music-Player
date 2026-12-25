package com.madmax.player.engine.managers

import android.media.AudioDeviceInfo
import android.os.Build
import android.util.Log
import com.madmax.player.preferences.OutputProfilePreferences

/**
 * Swaps equalizer state between per-output profiles when the active output device changes.
 *
 * Driven by [com.madmax.player.engine.services.MadMaxPlayerService] from its existing
 * output-device detection hooks. All work happens on the main thread.
 */
object OutputProfileManager {

    private const val TAG = "OutputProfileManager"

    /** Maps an output device to one of the [OutputProfilePreferences] categories. */
    fun categoryOf(device: AudioDeviceInfo?): String {
        return when (device?.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_BLE_BROADCAST -> OutputProfilePreferences.CATEGORY_BLUETOOTH
            AudioDeviceInfo.TYPE_USB_DEVICE,
            AudioDeviceInfo.TYPE_USB_ACCESSORY -> OutputProfilePreferences.CATEGORY_USB_DAC
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_LINE_ANALOG,
            AudioDeviceInfo.TYPE_LINE_DIGITAL,
            AudioDeviceInfo.TYPE_AUX_LINE -> OutputProfilePreferences.CATEGORY_WIRED
            else -> OutputProfilePreferences.CATEGORY_SPEAKER
        }
    }

    /**
     * The profile [device] uses: its category, or with per-device profiles on, that one device
     * (the phone speaker is always just "Speaker").
     */
    fun profileIdOf(device: AudioDeviceInfo?): String {
        val category = categoryOf(device)
        if (device == null || category == OutputProfilePreferences.CATEGORY_SPEAKER
                || !OutputProfilePreferences.isPerDeviceProfilesEnabled()) return category
        val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) device.address.orEmpty() else ""
        return OutputProfilePreferences.deviceProfileId(category, device.type, nameOf(device), address)
    }

    private fun nameOf(device: AudioDeviceInfo): String = device.productName?.toString().orEmpty()

    /**
     * Called whenever the active output device may have changed. If its profile differs from
     * the one the live settings belong to, the live settings are saved into the old profile and
     * the new one is loaded. A device seen for the first time starts from its category's profile.
     */
    fun onOutputDeviceChanged(device: AudioDeviceInfo?) {
        if (!OutputProfilePreferences.isPerOutputProfilesEnabled()) return

        val newId = profileIdOf(device)
        val oldId = OutputProfilePreferences.getLastCategory()
        if (oldId == newId) return

        // Record the new owner first so any re-entrant call sees no change and returns early.
        OutputProfilePreferences.setLastCategory(newId)
        if (device != null && OutputProfilePreferences.isDeviceProfile(newId)) {
            OutputProfilePreferences.setDeviceName(newId, nameOf(device))
        }

        if (oldId != null) {
            OutputProfilePreferences.saveCurrentInto(oldId)
        }

        val category = OutputProfilePreferences.categoryOf(newId)
        val restored = OutputProfilePreferences.restoreInto(newId)
                || (newId != category && OutputProfilePreferences.restoreInto(category))
        Log.i(TAG, "Output changed $oldId -> $newId (profile restored: $restored)")
    }

    /**
     * Called when the per-output switch is flipped. Enabling it makes the current EQ the
     * profile of the current output; nothing is swapped.
     */
    fun onFeatureToggled(device: AudioDeviceInfo?) {
        if (OutputProfilePreferences.isPerOutputProfilesEnabled()) {
            val id = profileIdOf(device)
            OutputProfilePreferences.setLastCategory(id)
            if (device != null && OutputProfilePreferences.isDeviceProfile(id)) {
                OutputProfilePreferences.setDeviceName(id, nameOf(device))
            }
            OutputProfilePreferences.saveCurrentInto(id)
        } else {
            OutputProfilePreferences.setLastCategory(null)
        }
    }
}
