package org.hamconfig.usb

import java.util.Locale

data class UsbDeviceSummary(
    val deviceId: Int,
    val vendorId: Int,
    val productId: Int,
    val productName: String?,
    val manufacturerName: String?,
    val driverName: String?,
    val portCount: Int,
    val hasPermission: Boolean,
    val interfaceSummary: String?,
    val endpointSummary: String?,
) {
    val displayName: String
        get() = productName?.takeIf { it.isNotBlank() } ?: "USB device"

    val vidPid: String
        get() = formatVidPid(vendorId, productId)
}

fun formatVidPid(vendorId: Int, productId: Int): String =
    String.format(Locale.ROOT, "%04x:%04x", vendorId, productId)
