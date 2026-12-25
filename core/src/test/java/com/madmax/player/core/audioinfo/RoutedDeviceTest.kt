package com.madmax.player.core.audioinfo

import com.madmax.player.core.audioinfo.RoutedDevice.Device
import com.madmax.player.core.audioinfo.RoutedDevice.Source
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutedDeviceTest {

    private val speaker = Device(2, 2, "Phone speaker")
    private val bt = Device(7, 8, "Headphones")
    private val usb = Device(9, 11, "DAC")
    private val connected = listOf(speaker, bt, usb)
    private val priority: (Int) -> Int = { if (it == 11) 100 else if (it == 8) 80 else 10 }

    @Test
    fun usbDriverWinsBecauseMadMaxOpenedTheDacItself() {
        val c = RoutedDevice.choose(usb, 7, listOf(bt), connected, priority)
        assertEquals(usb, c.device)
        assertEquals(Source.USB_DRIVER, c.source)
    }

    @Test
    fun theStreamsOwnDeviceBeatsTheGuess() {
        // The USB DAC ranks highest, but the stream plays on the Bluetooth headphones.
        val c = RoutedDevice.choose(null, 7, emptyList(), connected, priority)
        assertEquals(bt, c.device)
        assertEquals(Source.STREAM, c.source)
    }

    @Test
    fun androidsMediaRouteIsUsedWhenTheStreamCantSay() {
        val c = RoutedDevice.choose(null, 0, listOf(Device(2, 2, "")), connected, priority)
        assertEquals(speaker, c.device) // the connected entry, with its name
        assertEquals(Source.MEDIA_ROUTE, c.source)
    }

    @Test
    fun anUnknownStreamIdFallsThrough() {
        val c = RoutedDevice.choose(null, 55, listOf(bt), connected, priority)
        assertEquals(bt, c.device)
        assertEquals(Source.MEDIA_ROUTE, c.source)
    }

    @Test
    fun theGuessIsLabelledAsAGuess() {
        val c = RoutedDevice.choose(null, 0, emptyList(), connected, priority)
        assertEquals(usb, c.device)
        assertEquals(Source.GUESS, c.source)
        assertEquals(true, c.source.label.startsWith("guessed"))
    }

    @Test
    fun nothingConnected() {
        val c = RoutedDevice.choose(null, 0, emptyList(), emptyList(), priority)
        assertNull(c.device)
        assertEquals(Source.NONE, c.source)
    }
}
