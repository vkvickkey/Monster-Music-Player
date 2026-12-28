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
            val usbDacActive: Boolean = false,
            val outputLabel: String = "OpenSL ES Output",
            val untouchedOutput: Boolean = false,
            val noDvcHeadroomDb: Float = 0f,
            val noDvcHeadroomAuto: Boolean = false,
            val noDvcHeadroomBypass: Boolean = false
    )

    fun format(input: Input): String {
        val out = input.outputLabel.ifBlank { "OpenSL ES Output" }
        val dvcAllowed = input.dvcEnabled && !input.untouchedOutput
        val wired = if (input.untouchedOutput) "[Skipped: untouched]" else badge(dvcAllowed)
        val speaker = if (input.untouchedOutput) "[Skipped: untouched]" else badge(dvcAllowed)
        val bluetooth = when {
            input.untouchedOutput -> "[Skipped: untouched]"
            input.dvcEnabled && input.dvcBluetoothEnabled -> "✓"
            else -> "[No DVC]"
        }
        val usb = when {
            !input.usbDacActive -> "Disconnected"
            input.untouchedOutput -> "[Skipped: untouched]"
            else -> badge(dvcAllowed)
        }
        val btState = if (input.bluetoothConnected) {
            val codec = if (input.bluetoothCodecSummary.isNotBlank()) " (${input.bluetoothCodecSummary})" else ""
            val btDvc = when {
                input.untouchedOutput -> "Skipped (untouched output)"
                input.dvcEnabled && input.dvcBluetoothEnabled -> "On"
                else -> "No DVC"
            }
            "Bluetooth connected$codec · DVC: $btDvc"
        } else {
            "Absolute Volume → Bluetooth is disconnected"
        }
        val headroomLine = when {
            input.untouchedOutput -> "Headroom → Bypassed (untouched output)"
            dvcAllowed && (!input.bluetoothConnected || input.dvcBluetoothEnabled) ->
                "Headroom → Managed by DVC"
            input.noDvcHeadroomBypass -> "Headroom → No-DVC bypass (0.0 dB)"
            input.noDvcHeadroomAuto -> "Headroom → No-DVC auto"
            input.noDvcHeadroomDb < -0.05f ->
                "Headroom → No-DVC %.1f dB".format(java.util.Locale.US, input.noDvcHeadroomDb)
            else -> "Headroom → No-DVC off (0.0 dB)"
        }
        return buildString {
            append("Wired Headset/AUX → ").append(out).append("  ").append(wired).append('\n')
            append("Speaker → ").append(out).append("  ").append(speaker).append('\n')
            append("Bluetooth → ").append(out).append("  ").append(bluetooth).append('\n')
            append("USB DAC → Direct USB  ").append(usb).append('\n')
            append(btState).append('\n')
            append(headroomLine)
        }
    }

    private fun badge(active: Boolean): String = if (active) "✓" else "[No DVC]"
}
