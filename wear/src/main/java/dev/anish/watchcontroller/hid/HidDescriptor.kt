package dev.anish.watchcontroller.hid

import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppQosSettings
import android.bluetooth.BluetoothHidDeviceAppSdpSettings

/**
 * Composite report descriptor: mouse (report 1) + consumer control (report 2).
 *
 * The mouse was registered before the pointer existed: hosts cache the
 * descriptor at pairing time, so changing it later means removing and re-pairing on both
 * computers. No keyboard collection: it would trigger the Mac keyboard setup assistant.
 */
object HidDescriptor {
    const val ID_MOUSE = 1
    const val ID_CONSUMER = 2

    /** Report payload sizes, excluding the report ID byte (the stack adds it). */
    const val MOUSE_LEN = 4
    const val CONSUMER_LEN = 2

    val BYTES: ByteArray = bytes(
        // Mouse: 3 buttons, relative X, Y, wheel (int8 each)
        0x05, 0x01,       // Usage Page (Generic Desktop)
        0x09, 0x02,       // Usage (Mouse)
        0xA1, 0x01,       // Collection (Application)
        0x85, ID_MOUSE,   //   Report ID
        0x09, 0x01,       //   Usage (Pointer)
        0xA1, 0x00,       //   Collection (Physical)
        0x05, 0x09,       //     Usage Page (Button)
        0x19, 0x01,       //     Usage Minimum (1)
        0x29, 0x03,       //     Usage Maximum (3)
        0x15, 0x00,       //     Logical Minimum (0)
        0x25, 0x01,       //     Logical Maximum (1)
        0x95, 0x03,       //     Report Count (3)
        0x75, 0x01,       //     Report Size (1)
        0x81, 0x02,       //     Input (Data, Var, Abs)
        0x95, 0x01,       //     Report Count (1)
        0x75, 0x05,       //     Report Size (5)
        0x81, 0x03,       //     Input (Const) padding
        0x05, 0x01,       //     Usage Page (Generic Desktop)
        0x09, 0x30,       //     Usage (X)
        0x09, 0x31,       //     Usage (Y)
        0x09, 0x38,       //     Usage (Wheel)
        0x15, 0x81,       //     Logical Minimum (-127)
        0x25, 0x7F,       //     Logical Maximum (127)
        0x75, 0x08,       //     Report Size (8)
        0x95, 0x03,       //     Report Count (3)
        0x81, 0x06,       //     Input (Data, Var, Rel)
        0xC0,             //   End Collection
        0xC0,             // End Collection

        // Consumer control: one 16-bit usage, 0 = released. Any consumer usage can be sent.
        0x05, 0x0C,       // Usage Page (Consumer)
        0x09, 0x01,       // Usage (Consumer Control)
        0xA1, 0x01,       // Collection (Application)
        0x85, ID_CONSUMER,//   Report ID
        0x15, 0x00,       //   Logical Minimum (0)
        0x26, 0xFF, 0x03, //   Logical Maximum (0x3FF)
        0x19, 0x00,       //   Usage Minimum (0)
        0x2A, 0xFF, 0x03, //   Usage Maximum (0x3FF)
        0x75, 0x10,       //   Report Size (16)
        0x95, 0x01,       //   Report Count (1)
        0x81, 0x00,       //   Input (Data, Array, Abs)
        0xC0,             // End Collection
    )

    // Lazy so JVM unit tests can touch BYTES without constructing framework classes.
    val sdp by lazy {
        BluetoothHidDeviceAppSdpSettings(
            "Watch Controller",
            "Pixel Watch media and pointer",
            "dev.anish",
            BluetoothHidDevice.SUBCLASS1_MOUSE,
            BYTES,
        )
    }

    /** Low-latency outgoing QoS, the values WearMouse uses for its air mouse. */
    val qosOut by lazy {
        BluetoothHidDeviceAppQosSettings(
            BluetoothHidDeviceAppQosSettings.SERVICE_BEST_EFFORT,
            800, 9, 0, 11250,
            BluetoothHidDeviceAppQosSettings.MAX,
        )
    }

    fun consumer(usage: Int): ByteArray =
        byteArrayOf((usage and 0xFF).toByte(), ((usage shr 8) and 0xFF).toByte())

    fun mouse(buttons: Int, dx: Int, dy: Int, wheel: Int): ByteArray = byteArrayOf(
        (buttons and 0x07).toByte(),
        dx.coerceIn(-127, 127).toByte(),
        dy.coerceIn(-127, 127).toByte(),
        wheel.coerceIn(-127, 127).toByte(),
    )

    /** Idle report for a host GET_REPORT, or null for an unknown ID. */
    fun idleReport(id: Int): ByteArray? = when (id) {
        ID_MOUSE -> ByteArray(MOUSE_LEN)
        ID_CONSUMER -> ByteArray(CONSUMER_LEN)
        else -> null
    }

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }
}

/** Consumer page usages (HID Usage Tables, section 15). */
object Consumer {
    const val PLAY_PAUSE = 0xCD
    const val NEXT = 0xB5
    const val PREVIOUS = 0xB6
    const val MUTE = 0xE2
    const val VOLUME_UP = 0xE9
    const val VOLUME_DOWN = 0xEA
}
