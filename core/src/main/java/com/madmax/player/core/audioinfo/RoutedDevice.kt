package com.madmax.player.core.audioinfo

/**
 * Which output device the audio really goes to, and how MadMax knows. Audio Info used to show
 * the highest-priority connected device, which is wrong whenever Android routes media somewhere
 * else (a connected but idle Bluetooth headset, a USB DAC Android ignores, a call route).
 *
 * In order of trust: MadMax's own USB driver (it opened the DAC itself), the device the open
 * AAudio/Oboe stream reports, Android's media route (Android 13+), and only then the guess.
 */
object RoutedDevice {

    enum class Source(val label: String) {
        USB_DRIVER("opened by MadMax's USB driver"),
        STREAM("reported by the output stream"),
        MEDIA_ROUTE("Android's media route"),
        GUESS("guessed: Android doesn't report the route on this version"),
        NONE("")
    }

    /** An output device: Android's device id and type (AudioDeviceInfo.TYPE_*) and its name. */
    data class Device(val id: Int, val type: Int, val name: String)

    data class Choice(val device: Device?, val source: Source)

    /**
     * [usbDirect]: the DAC when MadMax's USB driver plays to it, else null. [streamDeviceId]: the
     * device id the open AAudio/Oboe stream reports (0 when none or unknown). [mediaRoute]: what
     * Android routes media to (empty when it can't say). [connected]: every output device.
     * [priority]: the guess's ranking of a device type.
     */
    fun choose(usbDirect: Device?, streamDeviceId: Int, mediaRoute: List<Device>,
               connected: List<Device>, priority: (Int) -> Int): Choice {
        if (usbDirect != null) return Choice(usbDirect, Source.USB_DRIVER)
        if (streamDeviceId > 0) {
            val byStream = connected.firstOrNull { it.id == streamDeviceId }
            if (byStream != null) return Choice(byStream, Source.STREAM)
        }
        val routed = mediaRoute.firstOrNull()
        if (routed != null) return Choice(connected.firstOrNull { it.id == routed.id } ?: routed, Source.MEDIA_ROUTE)
        val guess = connected.maxByOrNull { priority(it.type) }
        return if (guess != null) Choice(guess, Source.GUESS) else Choice(null, Source.NONE)
    }
}
