package com.madmax.player.core.dsp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.log10

class DvcPolicyTest {

    @Test
    fun shouldBeActiveRespectsOutputAndUntouchedGuards() {
        assertFalse(DvcPolicy.shouldBeActive(dvcEnabled = false, dvcBluetoothEnabled = true, isBluetooth = false))
        assertTrue(DvcPolicy.shouldBeActive(dvcEnabled = true, dvcBluetoothEnabled = false, isBluetooth = false))
        assertFalse(DvcPolicy.shouldBeActive(dvcEnabled = true, dvcBluetoothEnabled = false, isBluetooth = true))
        assertTrue(DvcPolicy.shouldBeActive(dvcEnabled = true, dvcBluetoothEnabled = true, isBluetooth = true))
        assertFalse(DvcPolicy.shouldBeActive(dvcEnabled = true, dvcBluetoothEnabled = true, isBluetooth = false, untouchedOutput = true))
    }

    @Test
    fun stepToLinearCoversMuteRangeAndBoost() {
        assertEquals(0.0, DvcPolicy.stepToLinear(0, 0f), 0.0)
        assertEquals(1.0, DvcPolicy.stepToLinear(100, 0f), 1e-6)
        assertEquals(6.0, 20.0 * log10(DvcPolicy.stepToLinear(100, 6f)), 1e-4)
        assertTrue(DvcPolicy.stepToLinear(50, 0f) < DvcPolicy.stepToLinear(75, 0f))
    }

    @Test
    fun compensationAppliesOnlyOnAndroid15Plus() {
        assertEquals(0.0, DvcPolicy.compensationDb(true, 34), 0.0)
        assertEquals(6.0, DvcPolicy.compensationDb(true, 35), 0.0)
        assertEquals(0.0, DvcPolicy.compensationDb(false, 35), 0.0)

        val noComp = DvcPolicy.dvcGainLinear(80, 0f, false, 35, false, 0.0)
        val withComp = DvcPolicy.dvcGainLinear(80, 0f, true, 35, false, 0.0)
        assertEquals(6.0, 20.0 * log10(withComp / noComp), 1e-4)
    }

    @Test
    fun resolveUsbVolumeModeSelectsHardwareOrSoftwareSafely() {
        assertEquals(DvcPolicy.USB_VOLUME_HARDWARE, DvcPolicy.resolveUsbVolumeMode(DvcPolicy.USB_VOLUME_AUTO, true))
        assertEquals(DvcPolicy.USB_VOLUME_SOFTWARE, DvcPolicy.resolveUsbVolumeMode(DvcPolicy.USB_VOLUME_AUTO, false))
        assertEquals(DvcPolicy.USB_VOLUME_SOFTWARE, DvcPolicy.resolveUsbVolumeMode(DvcPolicy.USB_VOLUME_HARDWARE, false))
        assertEquals(DvcPolicy.USB_VOLUME_FIXED, DvcPolicy.resolveUsbVolumeMode(DvcPolicy.USB_VOLUME_FIXED, true))
    }
}
