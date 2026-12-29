package org.hamconfig.usb

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.Ch34xSerialDriver
import com.hoho.android.usbserial.driver.ChromeCcdSerialDriver
import com.hoho.android.usbserial.driver.CdcAcmSerialDriver
import com.hoho.android.usbserial.driver.Cp21xxSerialDriver
import com.hoho.android.usbserial.driver.FtdiSerialDriver
import com.hoho.android.usbserial.driver.GsmModemSerialDriver
import com.hoho.android.usbserial.driver.ProlificSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialDriver
import com.hoho.android.usbserial.driver.UsbSerialPort
import com.hoho.android.usbserial.driver.UsbSerialProber
import java.util.Locale

class UsbDeviceLister(private val usbManager: UsbManager) {
    fun list(): List<UsbDeviceSummary> {
        val drivers = runCatching {
            UsbSerialProber.getDefaultProber().findAllDrivers(usbManager)
        }.getOrDefault(emptyList())
        val driverByDeviceId = drivers.associateBy { it.device.deviceId }

        return usbManager.deviceList.values
            .map { device ->
                val driver = driverByDeviceId[device.deviceId]
                UsbDeviceSummary(
                    deviceId = device.deviceId,
                    vendorId = device.vendorId,
                    productId = device.productId,
                    productName = device.productName,
                    manufacturerName = device.manufacturerName,
                    driverName = driver?.let(::driverLabel),
                    portCount = driver?.ports?.size ?: 0,
                    hasPermission = usbManager.hasPermission(device),
                    interfaceSummary = interfaceSummary(device),
                    endpointSummary = endpointSummary(device),
                )
            }
            .sortedWith(
                compareBy<UsbDeviceSummary>(
                    { it.driverName == null },
                    { it.productName ?: "" },
                    { it.vendorId },
                    { it.productId },
                )
            )
    }

    fun findPort(deviceId: Int): UsbSerialPort? {
        val device = usbManager.deviceList.values.firstOrNull { it.deviceId == deviceId }
            ?: return null
        val driver = UsbSerialProber.getDefaultProber().probeDevice(device) ?: return null
        return driver.ports.firstOrNull()
    }

    private fun driverLabel(driver: UsbSerialDriver): String = when (driver) {
        is CdcAcmSerialDriver -> "CDC ACM"
        is Ch34xSerialDriver -> "CH34x"
        is ChromeCcdSerialDriver -> "Chrome CCD"
        is Cp21xxSerialDriver -> "CP21xx"
        is FtdiSerialDriver -> "FTDI"
        is GsmModemSerialDriver -> "GSM modem"
        is ProlificSerialDriver -> "PL2303"
        else -> driver.javaClass.simpleName
    }

    private fun interfaceSummary(device: UsbDevice): String? {
        if (device.interfaceCount == 0) return null
        val usbInterface = device.getInterface(0)
        return String.format(
            Locale.ROOT,
            "class 0x%02X / subclass 0x%02X / protocol 0x%02X",
            usbInterface.interfaceClass,
            usbInterface.interfaceSubclass,
            usbInterface.interfaceProtocol,
        )
    }

    private fun endpointSummary(device: UsbDevice): String? {
        val endpoints = mutableListOf<String>()
        for (interfaceIndex in 0 until device.interfaceCount) {
            val usbInterface = device.getInterface(interfaceIndex)
            for (endpointIndex in 0 until usbInterface.endpointCount) {
                val endpoint = usbInterface.getEndpoint(endpointIndex)
                val direction = if (endpoint.direction == UsbConstants.USB_DIR_IN) "IN" else "OUT"
                val type = when (endpoint.type) {
                    UsbConstants.USB_ENDPOINT_XFER_BULK -> "BULK"
                    UsbConstants.USB_ENDPOINT_XFER_INT -> "INT"
                    UsbConstants.USB_ENDPOINT_XFER_CONTROL -> "CONTROL"
                    UsbConstants.USB_ENDPOINT_XFER_ISOC -> "ISOC"
                    else -> "TYPE_${endpoint.type}"
                }
                endpoints += String.format(
                    Locale.ROOT,
                    "0x%02X %s %s (%d B)",
                    endpoint.address,
                    direction,
                    type,
                    endpoint.maxPacketSize,
                )
            }
        }
        return endpoints.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }
}
