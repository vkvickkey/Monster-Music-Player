package com.madmax.player.core.audioinfo

/**
 * Formats live per-output Direct Volume Control (DVC) status lines for the DVC settings screen,
 * matching Poweramp's inline status summary under "Enable Direct Volume Control".
 */
object DvcStatusLines {

    data class Input(
            val dvcEnabled: Boolean,
            val dvcBluetoothEnabled: Boolean,
            val bluetoothConnected: Boolean,
            val bluetoothCodecSummary: String = "",
            val usbDacActive: Boolean = false
    )

    fun format(input: Input): String {
        val wired = badge(input.dvcEnabled)
        val speaker = badge(input.dvcEnabled)
        val bluetooth = badge(input.dvcEnabled && input.dvcBluetoothEnabled)
        val usb = if (input.usbDacActive) badge(input.dvcEnabled) else "Disconnected"
        val btState = if (input.bluetoothConnected) {
            val codec = if (input.bluetoothCodecSummary.isNotBlank()) " (${input.bluetoothCodecSummary})" else ""
            "Bluetooth connected$codec · DVC: ${if (input.dvcEnabled && input.dvcBluetoothEnabled) "On" else "No DVC"}"
        } else {
            "Absolute Volume → Bluetooth is disconnected"
        }
        return buildString {
            append("Wired Headset/AUX → OpenSL ES Output  ").append(wired).append('\n')
            append("Speaker → OpenSL ES Output  ").append(speaker).append('\n')
            append("Bluetooth → OpenSL ES Output  ").append(bluetooth).append('\n')
            append("USB DAC → Direct USB  ").append(usb).append('\n')
            append(btState)
        }
    }

    private fun badge(active: Boolean): String = if (active) "✓" else "[No DVC]"
}
