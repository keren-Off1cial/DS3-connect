package com.ds3connect

import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager

/**
 * Read-only DualShock 3 Bluetooth-address reports over its USB HID interface.
 * This deliberately does not write the pairing address.
 */
object Ds3UsbFeatureReports {
    data class Addresses(
        val controllerBluetoothAddress: String?,
        val pairedHostBluetoothAddress: String?
    )

    fun readAddresses(manager: UsbManager, device: UsbDevice): Addresses {
        check(manager.hasPermission(device)) {
            "Android USB permission has not been granted for this device."
        }

        val hidInterface = (0 until device.interfaceCount)
            .map { device.getInterface(it) }
            .firstOrNull { it.interfaceClass == 3 }
            ?: error("No USB HID interface was found.")

        val connection: UsbDeviceConnection =
            manager.openDevice(device) ?: error("Android could not open the USB device.")

        try {
            check(connection.claimInterface(hidInterface, true)) {
                "Could not claim the controller's HID interface."
            }

            val controllerReport = readFeatureReport(
                connection, hidInterface.id, FEATURE_DEVICE_ADDRESS
            )
            val hostReport = readFeatureReport(
                connection, hidInterface.id, FEATURE_HOST_ADDRESS
            )

            return Addresses(
                controllerBluetoothAddress = parseAddress(controllerReport, 4),
                pairedHostBluetoothAddress = parseAddress(hostReport, 2)
            )
        } finally {
            connection.releaseInterface(hidInterface)
            connection.close()
        }
    }

    private fun readFeatureReport(
        connection: UsbDeviceConnection,
        interfaceId: Int,
        featureValue: Int
    ): ByteArray {
        val buffer = ByteArray(FEATURE_REPORT_LENGTH)
        val transferred = connection.controlTransfer(
            USB_CLASS_INTERFACE_IN,
            HID_GET_REPORT,
            featureValue,
            interfaceId,
            buffer,
            buffer.size,
            USB_TIMEOUT_MS
        )
        check(transferred >= 10) {
            "Feature report 0x%04X failed or was too short (result: %d)."
                .format(featureValue, transferred)
        }
        return buffer.copyOf(transferred)
    }

    private fun parseAddress(report: ByteArray, offset: Int): String? {
        if (report.size < offset + 6) return null
        val bytes = report.copyOfRange(offset, offset + 6)
        if (bytes.all { it.toInt() == 0 }) return "00:00:00:00:00:00"
        return bytes.joinToString(":") { "%02X".format(it.toInt() and 0xFF) }
    }

    private const val USB_CLASS_INTERFACE_IN = 0xA1
    private const val HID_GET_REPORT = 0x01
    private const val FEATURE_DEVICE_ADDRESS = 0x03F2
    private const val FEATURE_HOST_ADDRESS = 0x03F5
    private const val FEATURE_REPORT_LENGTH = 64
    private const val USB_TIMEOUT_MS = 3000
}
