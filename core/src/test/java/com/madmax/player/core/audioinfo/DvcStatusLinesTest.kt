package com.madmax.player.core.audioinfo

import org.junit.Assert.assertTrue
import org.junit.Test

class DvcStatusLinesTest {

    @Test
    fun showsNoDvcForBluetoothWhenBtDvcDisabled() {
        val text = DvcStatusLines.format(DvcStatusLines.Input(
                dvcEnabled = true,
                dvcBluetoothEnabled = false,
                bluetoothConnected = false,
                usbDacActive = false
        ))
        assertTrue(text.contains("Wired Headset/AUX → OpenSL ES Output  ✓"))
        assertTrue(text.contains("Speaker → OpenSL ES Output  ✓"))
        assertTrue(text.contains("Bluetooth → OpenSL ES Output  [No DVC]"))
        assertTrue(text.contains("Absolute Volume → Bluetooth is disconnected"))
    }

    @Test
    fun showsCheckmarkForBluetoothAndUsbWhenActiveAndEnabled() {
        val text = DvcStatusLines.format(DvcStatusLines.Input(
                dvcEnabled = true,
                dvcBluetoothEnabled = true,
                bluetoothConnected = true,
                bluetoothCodecSummary = "LDAC 96.0 kHz 24-bit",
                usbDacActive = true
        ))
        assertTrue(text.contains("Bluetooth → OpenSL ES Output  ✓"))
        assertTrue(text.contains("USB DAC → Direct USB  ✓"))
        assertTrue(text.contains("LDAC 96.0 kHz 24-bit"))
    }

    @Test
    fun showsNoDvcEverywhereWhenDvcDisabled() {
        val text = DvcStatusLines.format(DvcStatusLines.Input(
                dvcEnabled = false,
                dvcBluetoothEnabled = true,
                bluetoothConnected = false,
                noDvcHeadroomDb = -6.0f
        ))
        assertTrue(text.contains("Wired Headset/AUX → OpenSL ES Output  [No DVC]"))
        assertTrue(text.contains("Speaker → OpenSL ES Output  [No DVC]"))
        assertTrue(text.contains("Bluetooth → OpenSL ES Output  [No DVC]"))
        assertTrue(text.contains("Headroom → No-DVC -6.0 dB"))
    }

    @Test
    fun respectsSelectedOutputBackendAndUntouchedMode() {
        val aaudio = DvcStatusLines.format(DvcStatusLines.Input(
                dvcEnabled = true,
                dvcBluetoothEnabled = false,
                bluetoothConnected = false,
                outputLabel = "AAudio Output"
        ))
        assertTrue(aaudio.contains("Wired Headset/AUX → AAudio Output  ✓"))
        assertTrue(aaudio.contains("Headroom → Managed by DVC"))

        val untouched = DvcStatusLines.format(DvcStatusLines.Input(
                dvcEnabled = true,
                dvcBluetoothEnabled = true,
                bluetoothConnected = true,
                outputLabel = "AudioTrack Output",
                untouchedOutput = true
        ))
        assertTrue(untouched.contains("Wired Headset/AUX → AudioTrack Output  [Skipped: untouched]"))
        assertTrue(untouched.contains("Headroom → Bypassed (untouched output)"))
    }
}
