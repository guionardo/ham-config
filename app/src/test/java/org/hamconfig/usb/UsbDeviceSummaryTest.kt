package org.hamconfig.usb

import org.junit.Assert.assertEquals
import org.junit.Test

class UsbDeviceSummaryTest {
    @Test
    fun `formats ch340 vid and pid as lowercase four digit hex`() {
        assertEquals("1a86:7523", formatVidPid(0x1a86, 0x7523))
    }

    @Test
    fun `formats small ids with leading zeroes`() {
        assertEquals("0001:000a", formatVidPid(1, 10))
    }

    @Test
    fun `uses generic display name when product name is missing or blank`() {
        val base = UsbDeviceSummary(
            deviceId = 1,
            vendorId = 1,
            productId = 2,
            productName = null,
            manufacturerName = null,
            driverName = null,
            portCount = 0,
            hasPermission = false,
            interfaceSummary = null,
            endpointSummary = null,
        )
        assertEquals("USB device", base.displayName)
        assertEquals("USB device", base.copy(productName = "   ").displayName)
        assertEquals("USB2.0-Serial", base.copy(productName = "USB2.0-Serial").displayName)
    }
}
