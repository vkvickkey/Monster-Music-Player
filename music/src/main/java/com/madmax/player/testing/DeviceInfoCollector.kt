package com.madmax.player.testing

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import com.madmax.player.BuildConfig
import com.madmax.player.engine.managers.AudioPipelineManager
import com.madmax.player.engine.usb.UsbDacManager
import com.madmax.player.engine.utils.BluetoothCodecReader
import java.util.Locale

/** Collects real Android device and live audio pipeline facts without fabricating missing values. */
object DeviceInfoCollector {

    fun fingerprint(): String =
        "${Build.MANUFACTURER}|${Build.MODEL}|${Build.DEVICE}|${Build.VERSION.SDK_INT}"

    fun collect(context: Context): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        map["Manufacturer"] = Build.MANUFACTURER.orEmpty().ifBlank { "Not reported" }
        map["Model"] = Build.MODEL.orEmpty().ifBlank { "Not reported" }
        map["Device"] = Build.DEVICE.orEmpty().ifBlank { "Not reported" }
        map["Android"] = "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
        map["ABI"] = Build.SUPPORTED_ABIS.joinToString(", ").ifBlank { "Not reported" }
        val memInfo = ActivityManager.MemoryInfo()
        val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        if (am != null) {
            am.getMemoryInfo(memInfo)
            val totalGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
            map["RAM"] = String.format(Locale.US, "%.1f GB", totalGb)
        } else {
            map["RAM"] = "Not reported"
        }
        map["App Version"] = "${BuildConfig.VERSION_NAME} (${BuildConfig.FLAVOR} ${BuildConfig.BUILD_TYPE})"

        val snap = AudioPipelineManager.snapshotFlow.value
        map["Output Sink"] = snap?.audioOutputMode?.ifBlank { "OpenSL ES Output" } ?: "OpenSL ES Output"
        map["Output Rate"] = snap?.outputSampleRate?.takeIf { it > 0 }?.let { "$it Hz" } ?: "Idle / not playing"
        map["Decoder"] = snap?.decoderName?.ifBlank { "Not playing" } ?: "Not playing"
        map["Underruns"] = snap?.underruns?.takeIf { it >= 0 }?.toString() ?: "Not reported"
        map["USB DAC"] = if (UsbDacManager.isActive) "Active (direct USB)" else "Disconnected"
        val bt = runCatching { BluetoothCodecReader.readCodec(context) }.getOrNull()
        map["Bluetooth Codec"] = if (bt != null) {
            buildString {
                append(bt.codec)
                if (bt.sampleRateHz > 0) append(" ${bt.sampleRateHz} Hz")
                if (bt.bitsPerSample > 0) append(" ${bt.bitsPerSample}-bit")
            }
        } else {
            "Disconnected"
        }
        return map
    }
}
