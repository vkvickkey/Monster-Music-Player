package com.madmax.player.extensions.fragments

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.madmax.player.BuildConfig
import com.madmax.player.core.audioinfo.DiagnosticsReport
import com.madmax.player.core.backup.SettingsKeys
import com.madmax.player.dialogs.app.audioinfo.AudioInfoStages
import com.madmax.player.engine.managers.AudioPipelineManager
import com.madmax.player.manager.SettingsBackup
import com.madmax.player.manager.SettingsReset
import com.madmax.player.manager.SharedPreferences

/**
 * Settings > About > Save diagnostics. Device and output names are left out (a Bluetooth
 * headset is often named after its owner), and so are the song's name and path;
 * [DiagnosticsReport] also removes any path, URL or content URI left in the text.
 */
internal object SettingsDiagnostics {

    fun build(context: Context): String = DiagnosticsReport.build(listOf(
            "App" to app(),
            "Device" to device(),
            "Audio output" to output(context),
            "Audio Info" to audioInfo(),
            "Audio settings" to audioSettings()
    ))

    private fun app() = "MadMax ${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR}, ${BuildConfig.BUILD_TYPE})"

    private fun device() = buildString {
        append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        append("Android ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(")\n")
        append("ABIs: ").append(Build.SUPPORTED_ABIS.joinToString(", "))
    }

    private fun output(context: Context) = buildString {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return@buildString
        append("Mixer rate: ").append(am.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE) ?: "?").append(" Hz\n")
        append("Mixer frames per buffer: ").append(am.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER) ?: "?").append('\n')
        for (d in am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            append(typeName(d.type))
            if (d.sampleRates.isNotEmpty()) append(", rates ").append(d.sampleRates.joinToString("/"))
            if (d.encodings.isNotEmpty()) append(", encodings ").append(d.encodings.joinToString("/"))
            append('\n')
        }
    }

    private fun audioInfo(): String {
        val s = AudioPipelineManager.snapshotFlow.value ?: return "Nothing playing"
        // No song name or path, no output device name (often the owner's name).
        val anonymous = s.copy(fileName = "-", filePath = "", deviceName = "",
                presetLabel = s.presetLabel.substringBefore(" · "))
        return AudioInfoStages.toText(AudioInfoStages.build(anonymous))
    }

    private fun audioSettings(): String {
        val names = SettingsReset.CATEGORIES.flatMap { SettingsReset.names(it) }.toSet()
        val all = SharedPreferences.getSharedPreferences().all
        return DiagnosticsReport.settingsLines(all.filterKeys {
            SettingsKeys.matches(it, names) && SettingsBackup.isBackedUp(it)
        })
    }

    private fun typeName(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "Earpiece"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "Wired headphones"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Wired headset"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth A2DP"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth SCO"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB device"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB accessory"
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_TELEPHONY -> "Telephony"
        26 -> "Bluetooth LE headset"
        27 -> "Bluetooth LE speaker"
        else -> "Output type $type"
    }
}
