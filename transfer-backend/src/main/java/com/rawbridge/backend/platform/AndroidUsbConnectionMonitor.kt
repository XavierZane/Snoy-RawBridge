package com.rawbridge.backend.platform

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import com.rawbridge.backend.debug.UsbDebugLogger
import com.rawbridge.backend.platform.usb.CameraBrowseClient
import com.rawbridge.backend.platform.usb.selectRawBridgeCameraDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class AndroidUsbConnectionMonitor(
    context: Context,
    private val browseClient: CameraBrowseClient,
) : UsbConnectionMonitor {
    private val appContext = context.applicationContext
    private val usbManager = appContext.getSystemService(Context.USB_SERVICE) as UsbManager
    private val monitorScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permissionIntent = PendingIntent.getBroadcast(
        appContext,
        30101,
        Intent(ActionUsbPermission).setPackage(appContext.packageName),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private val _snapshots = MutableStateFlow(disconnectedSnapshot())
    override val snapshots: StateFlow<UsbConnectionSnapshot> = _snapshots.asStateFlow()

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ActionUsbPermission,
                UsbManager.ACTION_USB_DEVICE_ATTACHED,
                UsbManager.ACTION_USB_DEVICE_DETACHED,
                -> {
                    val pendingResult = goAsync()
                    monitorScope.launch {
                        try {
                            _snapshots.value = safeBuildSnapshot()
                        } finally {
                            pendingResult.finish()
                        }
                    }
                }
            }
        }
    }

    init {
        val filter = IntentFilter().apply {
            addAction(ActionUsbPermission)
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun current(): UsbConnectionSnapshot = snapshots.value

    override fun refresh(): UsbConnectionSnapshot {
        val snapshot = safeBuildSnapshot()
        _snapshots.value = snapshot
        return snapshot
    }

    private fun safeBuildSnapshot(): UsbConnectionSnapshot {
        return runCatching {
            buildSnapshot()
        }.getOrElse { error ->
            UsbDebugLogger.e(DebugTag, "usb snapshot build failed", error)
            disconnectedSnapshot(
                unavailableReason = error.message ?: "USB 检测失败，请重新插拔数据线后再试。",
            )
        }
    }

    private fun buildSnapshot(): UsbConnectionSnapshot {
        val device = usbManager.selectRawBridgeCameraDevice()
            ?: return disconnectedSnapshot()

        val hasPermission = usbManager.hasPermission(device)
        if (!hasPermission) {
            usbManager.requestPermission(device, permissionIntent)
        }

        val probeResult = if (hasPermission) {
            runCatching {
                browseClient.probe(device)
            }.onFailure { error ->
                UsbDebugLogger.e(
                    DebugTag,
                    "usb probe failed device=${device.deviceName} mode=$MTP_MODE",
                    error,
                )
            }.getOrNull()
        } else {
            null
        }
        val protocolReady = probeResult?.protocolReady == true
        val unavailableReason = when {
            !hasPermission ->
                "检测到相机，但还没有 USB 访问权限，请在系统弹窗中授权。"
            !protocolReady -> probeResult?.errorMessage ?: "MTP 连接失败，请检查相机的 USB 模式并重新检测。"
            else -> null
        }

        UsbDebugLogger.d(
            DebugTag,
            "snapshot device=${device.deviceName} mode=$MTP_MODE hasPermission=$hasPermission protocolReady=$protocolReady backend=${probeResult?.browseBackendLabel ?: "none"}",
        )

        return UsbConnectionSnapshot(
            isConnected = true,
            deviceName = device.productName ?: buildFallbackDeviceName(device),
            usbModeLabel = MTP_MODE.takeIf { protocolReady },
            hasPermission = hasPermission,
            isBrowsable = protocolReady,
            protocolReady = protocolReady,
            browseBackendLabel = probeResult?.browseBackendLabel,
            unavailableReason = unavailableReason,
        )
    }

    private fun buildFallbackDeviceName(device: UsbDevice): String {
        return listOfNotNull(device.manufacturerName, device.productName)
            .joinToString(" ")
            .ifBlank { "USB Camera ${device.vendorId}:${device.productId}" }
    }

    private fun disconnectedSnapshot(
        unavailableReason: String = "未检测到通过 USB 连接的相机，请检查数据线和 OTG。",
    ): UsbConnectionSnapshot {
        return UsbConnectionSnapshot(isConnected = false, unavailableReason = unavailableReason)
    }

    private companion object {
        private const val DebugTag = "RawBridgeUsbDebug"
        private const val ActionUsbPermission = "com.rawbridge.backend.USB_PERMISSION"
    }
}
