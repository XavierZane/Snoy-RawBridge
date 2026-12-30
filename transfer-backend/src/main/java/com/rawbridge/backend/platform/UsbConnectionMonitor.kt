package com.rawbridge.backend.platform

import kotlinx.coroutines.flow.StateFlow

const val MTP_MODE = "MTP"

data class UsbConnectionSnapshot(
    val isConnected: Boolean,
    val deviceName: String? = null,
    val usbModeLabel: String? = null,
    val hasPermission: Boolean = false,
    val isBrowsable: Boolean = false,
    val protocolReady: Boolean = false,
    val browseBackendLabel: String? = null,
    val unavailableReason: String? = null,
) {
    val isReadyToBrowse: Boolean
        get() = isConnected && hasPermission && isBrowsable && protocolReady && usbModeLabel == MTP_MODE
}

interface UsbConnectionMonitor {
    val snapshots: StateFlow<UsbConnectionSnapshot>

    fun current(): UsbConnectionSnapshot

    fun refresh(): UsbConnectionSnapshot
}
