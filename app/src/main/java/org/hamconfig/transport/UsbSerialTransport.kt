package org.hamconfig.transport

import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import com.hoho.android.usbserial.driver.UsbSerialPort
import java.io.IOException

class UsbSerialTransport(
    private val port: UsbSerialPort,
    private val usbManager: UsbManager,
    private val baudRate: Int = DEFAULT_BAUD_RATE,
) : SerialTransport {
    override val description: String
        get() = "USB serial port ${port.device.deviceName} (${baudRate} 8N1)"

    private var connection: UsbDeviceConnection? = null

    override fun open() {
        val device = port.device
        if (!usbManager.hasPermission(device)) {
            throw IOException("USB permission not granted for ${device.deviceName}")
        }
        val openedConnection = usbManager.openDevice(device)
            ?: throw IOException("Unable to open USB device ${device.deviceName}")
        try {
            port.open(openedConnection)
            port.setParameters(
                baudRate,
                UsbSerialPort.DATABITS_8,
                UsbSerialPort.STOPBITS_1,
                UsbSerialPort.PARITY_NONE,
            )
        } catch (error: Exception) {
            runCatching { port.close() }
            openedConnection.close()
            throw error
        }
        connection = openedConnection
    }

    override fun write(bytes: ByteArray) {
        port.write(bytes, WRITE_TIMEOUT_MS)
    }

    override fun read(timeoutMs: Int): ByteArray {
        val buffer = ByteArray(READ_BUFFER_SIZE)
        val count = port.read(buffer, timeoutMs)
        return if (count <= 0) ByteArray(0) else buffer.copyOf(count)
    }

    override fun close() {
        runCatching { port.close() }
        connection?.close()
        connection = null
    }

    companion object {
        const val DEFAULT_BAUD_RATE = 9600
        private const val WRITE_TIMEOUT_MS = 1_000
        private const val READ_BUFFER_SIZE = 256
    }
}
