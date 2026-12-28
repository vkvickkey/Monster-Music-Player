package com.madmax.player.engine.output

import com.madmax.player.core.output.UsbQuirks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BitPerfectRulesTest {

    @Test
    fun dvcBlocksBitPerfectOnEveryOutput() {
        // DVC pins the device volume at maximum; skipping its gain would be full volume.
        assertNotNull(BitPerfectRules.volumeRefusal(dvcActive = true, usb = false, usbVolumeMode = UsbQuirks.VOLUME_HARDWARE))
        assertNotNull(BitPerfectRules.volumeRefusal(dvcActive = true, usb = true, usbVolumeMode = UsbQuirks.VOLUME_HARDWARE))
    }

    @Test
    fun usbSoftwareVolumeBlocksBitPerfect() {
        assertNotNull(BitPerfectRules.volumeRefusal(dvcActive = false, usb = true, usbVolumeMode = UsbQuirks.VOLUME_SOFTWARE))
        assertNull(BitPerfectRules.volumeRefusal(dvcActive = false, usb = true, usbVolumeMode = UsbQuirks.VOLUME_HARDWARE))
        assertNull(BitPerfectRules.volumeRefusal(dvcActive = false, usb = true, usbVolumeMode = UsbQuirks.VOLUME_FIXED))
        // The USB volume mode means nothing off the USB driver.
        assertNull(BitPerfectRules.volumeRefusal(dvcActive = false, usb = false, usbVolumeMode = UsbQuirks.VOLUME_SOFTWARE))
    }

    @Test
    fun deepTrackIsRefusedOnASixteenBitStreamOnly() {
        assertNotNull(BitPerfectRules.trackRefusal(floatStream = false, sourceBits = 24))
        assertNotNull(BitPerfectRules.trackRefusal(floatStream = false, sourceBits = 32))
        assertNull(BitPerfectRules.trackRefusal(floatStream = false, sourceBits = 16))
        assertNull(BitPerfectRules.trackRefusal(floatStream = true, sourceBits = 24))
        // Unknown depth (no track yet) is not refused here; the next track decides again.
        assertNull(BitPerfectRules.trackRefusal(floatStream = false, sourceBits = 0))
    }

    @Test
    fun refusalNamesTheDepth() {
        val reason = BitPerfectRules.trackRefusal(floatStream = false, sourceBits = 24)!!
        assertTrue(reason, reason.contains("24 bits"))
    }

    @Test
    fun multichannelTrackRefusesBitPerfectWhenStereoDownmixIsForced() {
        assertNull(BitPerfectRules.channelRefusal(forceStereo = false, channels = 6))
        assertNull(BitPerfectRules.channelRefusal(forceStereo = true, channels = 2))
        assertNull(BitPerfectRules.channelRefusal(forceStereo = true, channels = 1))
        val reason = BitPerfectRules.channelRefusal(forceStereo = true, channels = 6)
        assertNotNull(reason)
        assertTrue(reason!!.contains("6-channel"))
    }

    @Test
    fun depthClassSplitsAtSixteenBits() {
        assertFalse(BitPerfectRules.isDeep(0))
        assertFalse(BitPerfectRules.isDeep(16))
        assertTrue(BitPerfectRules.isDeep(24))
        assertTrue(BitPerfectRules.isDeep(32))
    }

    @Test
    fun usbStatusSaysWhereVolumeIs() {
        assertTrue(BitPerfectRules.usbActiveStatus(UsbQuirks.VOLUME_FIXED).contains("knob"))
        assertEquals(false, BitPerfectRules.usbActiveStatus(UsbQuirks.VOLUME_HARDWARE).contains("knob"))
        assertTrue(BitPerfectRules.usbActiveStatus(UsbQuirks.VOLUME_HARDWARE).contains("no DSP"))
    }
}
