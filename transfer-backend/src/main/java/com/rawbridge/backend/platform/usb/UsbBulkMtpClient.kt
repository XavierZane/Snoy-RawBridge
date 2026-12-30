package com.rawbridge.backend.platform.usb

import android.content.Context
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.net.Uri
import com.rawbridge.backend.debug.UsbDebugLogger
import java.io.Closeable
import java.io.OutputStream
import java.util.concurrent.CancellationException
import java.io.File
import java.io.FileOutputStream

internal class UsbBulkMtpClient(
    context: Context,
) : CameraBrowseClient {
    private val appContext = context.applicationContext
    private val usbManager = appContext.getSystemService(Context.USB_SERVICE) as UsbManager

    override fun probe(device: UsbDevice): CameraBrowseProbeResult {
        if (!usbManager.hasPermission(device)) {
            return CameraBrowseProbeResult(
                protocolReady = false,
                browseBackendLabel = UsbBulkMtpProtocol.BackendLabel,
                errorMessage = "相机已连接，但还没有 USB 访问权限。",
            )
        }

        return runCatching {
            openSession(device).use { session ->
                val protocolReady = session.storageIds.isNotEmpty() ||
                    session.deviceDescriptor.operationsSupported.isNotEmpty() ||
                    session.deviceDescriptor.model.isNotBlank()
                CameraBrowseProbeResult(
                    protocolReady = protocolReady,
                    browseBackendLabel = session.backendLabel,
                    errorMessage = if (protocolReady) {
                        null
                    } else {
                        "低层 MTP 会话已建立，但相机暂未返回可浏览存储信息。"
                    },
                )
            }
        }.getOrElse { error ->
            UsbDebugLogger.e(DebugTag, "probe failed device=${device.deviceName}", error)
            CameraBrowseProbeResult(
                protocolReady = false,
                browseBackendLabel = UsbBulkMtpProtocol.BackendLabel,
                errorMessage = error.message ?: "低层 MTP 会话建立失败。",
            )
        }
    }

    override fun openSession(device: UsbDevice): CameraBrowseSession {
        val opened = openTransport(device)
        return runCatching {
            UsbBulkMtpSession(
                device = device,
                connection = opened.connection,
                claim = opened.claim,
            ).also { it.initialize() }
        }.getOrElse { error ->
            runCatching { opened.connection.releaseInterface(opened.claim.usbInterface) }
            opened.connection.close()
            throw error
        }
    }

    private fun openTransport(
        device: UsbDevice,
    ): OpenedUsbTransport {
        val connection = usbManager.openDevice(device)
            ?: error("无法打开 USB 设备连接。")
        val claim = runCatching {
            claimStillImageTransport(device, connection)
        }.getOrElse { error ->
            connection.close()
            throw error
        }
        return OpenedUsbTransport(
            connection = connection,
            claim = claim,
        )
    }

    private fun claimStillImageTransport(
        device: UsbDevice,
        connection: UsbDeviceConnection,
    ): ClaimedUsbTransport {
        val candidateInterfaces = (0 until device.interfaceCount)
            .map(device::getInterface)
            .sortedWith(
                compareByDescending<UsbInterface> {
                    it.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE
                }.thenBy { it.id },
            )

        candidateInterfaces.forEach { usbInterface ->
            val bulkIn = (0 until usbInterface.endpointCount)
                .map(usbInterface::getEndpoint)
                .firstOrNull { endpoint ->
                    endpoint.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                        endpoint.direction == UsbConstants.USB_DIR_IN
                }
            val bulkOut = (0 until usbInterface.endpointCount)
                .map(usbInterface::getEndpoint)
                .firstOrNull { endpoint ->
                    endpoint.type == UsbConstants.USB_ENDPOINT_XFER_BULK &&
                        endpoint.direction == UsbConstants.USB_DIR_OUT
                }
            val interruptIn = (0 until usbInterface.endpointCount)
                .map(usbInterface::getEndpoint)
                .firstOrNull { endpoint ->
                    endpoint.type == UsbConstants.USB_ENDPOINT_XFER_INT &&
                        endpoint.direction == UsbConstants.USB_DIR_IN
                }

            if (bulkIn == null || bulkOut == null) return@forEach
            if (!connection.claimInterface(usbInterface, true)) return@forEach

            UsbDebugLogger.d(
                DebugTag,
                "claim interface ok id=${usbInterface.id} class=${usbInterface.interfaceClass} bulkIn=${bulkIn.address} bulkOut=${bulkOut.address} interruptIn=${interruptIn?.address ?: -1}",
            )
            return ClaimedUsbTransport(
                usbInterface = usbInterface,
                bulkIn = bulkIn,
                bulkOut = bulkOut,
                interruptIn = interruptIn,
            )
        }

        error("没有找到可用的 Still Image bulk 端点。")
    }

    private inner class UsbBulkMtpSession(
        private val device: UsbDevice,
        private var connection: UsbDeviceConnection,
        private var claim: ClaimedUsbTransport,
    ) : CameraBrowseSession, Closeable {
        override val backendLabel: String = UsbBulkMtpProtocol.BackendLabel
        override lateinit var deviceDescriptor: CameraDeviceDescriptor
            private set
        override var storageIds: IntArray = intArrayOf()
            private set

        private var sessionId: Int = 1
        private var nextTransactionId: Int = 0
        private var isClosed: Boolean = false

        fun initialize() {
            val deviceInfo = transact(
                operationCode = UsbBulkMtpProtocol.OperationGetDeviceInfo,
                parameters = intArrayOf(),
            )
            deviceDescriptor = UsbBulkMtpProtocol.parseDeviceDescriptor(deviceInfo.dataPayload ?: byteArrayOf())

            val openSession = transact(
                operationCode = UsbBulkMtpProtocol.OperationOpenSession,
                parameters = intArrayOf(sessionId),
                acceptedResponseCodes = intArrayOf(
                    UsbBulkMtpProtocol.ResponseOk,
                    UsbBulkMtpProtocol.ResponseSessionAlreadyOpen,
                ),
            )
            if (openSession.responseCode == UsbBulkMtpProtocol.ResponseSessionAlreadyOpen) {
                openSession.responseParameters.firstOrNull()
                    ?.takeIf { it > 0 }
                    ?.let { reopenedId -> sessionId = reopenedId }
                UsbDebugLogger.d(
                    DebugTag,
                    "session already open, continue with sessionId=$sessionId",
                )
            }

            storageIds = runCatching {
                UsbBulkMtpProtocol.parseStorageIds(
                    transact(
                        operationCode = UsbBulkMtpProtocol.OperationGetStorageIds,
                        parameters = intArrayOf(),
                    ).dataPayload ?: byteArrayOf(),
                )
            }.getOrDefault(intArrayOf())

            UsbDebugLogger.d(
                DebugTag,
                "session ready backend=$backendLabel model=${deviceDescriptor.model} storageCount=${storageIds.size}",
            )
        }

        override fun getStorageInfo(storageId: Int): CameraStorageDescriptor? {
            return runCatching {
                val result = transactRecoveringTransport(
                    operationCode = UsbBulkMtpProtocol.OperationGetStorageInfo,
                    parameters = intArrayOf(storageId),
                )
                UsbBulkMtpProtocol.parseStorageDescriptor(
                    storageId = storageId,
                    payload = result.dataPayload ?: byteArrayOf(),
                )
            }.getOrElse { error ->
                UsbDebugLogger.w(
                    DebugTag,
                    "GetStorageInfo failed storageId=$storageId error=${error.message.orEmpty()}",
                )
                null
            }
        }

        override fun getObjectHandles(
            storageId: Int,
            parentHandle: Int,
        ): IntArray {
            return runCatching {
                val result = transactRecoveringTransport(
                    operationCode = UsbBulkMtpProtocol.OperationGetObjectHandles,
                    parameters = intArrayOf(
                        storageId,
                        0,
                        if (parentHandle == UsbBulkMtpProtocol.RootParentHandle) 0 else parentHandle,
                    ),
                )
                UsbBulkMtpProtocol.parseObjectHandles(result.dataPayload ?: byteArrayOf())
            }.getOrElse { error ->
                UsbDebugLogger.w(
                    DebugTag,
                    "GetObjectHandles failed storageId=$storageId parent=$parentHandle error=${error.message.orEmpty()}",
                )
                intArrayOf()
            }
        }

        override fun getObjectInfo(handle: Int): CameraObjectDescriptor? {
            return runCatching {
                val result = transactRecoveringTransport(
                    operationCode = UsbBulkMtpProtocol.OperationGetObjectInfo,
                    parameters = intArrayOf(handle),
                )
                UsbBulkMtpProtocol.parseObjectDescriptor(result.dataPayload ?: byteArrayOf())
                    .copy(objectHandle = handle)
            }.getOrElse { error ->
                UsbDebugLogger.w(
                    DebugTag,
                    "GetObjectInfo failed handle=$handle error=${error.message.orEmpty()}",
                )
                null
            }
        }

        override fun getThumbnail(handle: Int): CameraThumbnailResult? {
            return runCatching {
                val result = transactRecoveringTransport(
                    operationCode = UsbBulkMtpProtocol.OperationGetThumb,
                    parameters = intArrayOf(handle),
                )
                val payload = result.dataPayload ?: return null
                CameraThumbnailResult(
                    bytes = payload,
                    operationLabel = UsbBulkMtpProtocol.operationLabel(result.operationCode),
                )
            }.getOrElse { error ->
                UsbDebugLogger.w(
                    DebugTag,
                    "GetThumb failed handle=$handle error=${error.message.orEmpty()}",
                )
                null
            }
        }

        private fun partialOperation(): Int? {
            val operations = deviceDescriptor.operationsSupported
            return when {
                UsbBulkMtpProtocol.OperationGetPartialObject64 in operations -> UsbBulkMtpProtocol.OperationGetPartialObject64
                UsbBulkMtpProtocol.OperationGetPartialObject in operations -> UsbBulkMtpProtocol.OperationGetPartialObject
                else -> null
            }
        }

        private fun partialParams(operation: Int, handle: Int, offset: Long, count: Int): IntArray =
            if (operation == UsbBulkMtpProtocol.OperationGetPartialObject64) {
                intArrayOf(handle, offset.toInt(), (offset ushr 32).toInt(), count, 0)
            } else {
                intArrayOf(handle, offset.toInt(), count)
            }

        override fun getOrientation(handle: Int): Int? {
            // A preview must never fall back to fetching a complete RAW.
            val operation = partialOperation() ?: return null
            return try {
                val header = transactRecoveringTransport(operation, partialParams(operation, handle, 0, 4096))
                    .dataPayload ?: return null
                previewOrientation(header)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                UsbDebugLogger.w(DebugTag, "Orientation unavailable handle=$handle: $error")
                null
            }
        }

        // Only one transaction can use the claimed USB endpoints at a time.
        private var checkTransfer: () -> Unit = {}

        override fun readObjectToFile(
            handle: Int,
            expectedSizeBytes: Long,
            target: File,
            checkActive: () -> Unit,
        ): CameraReadResult {
            checkTransfer = checkActive
            try {
                checkActive()
                val partial = partialOperation()
                if (partial != null) {
                    try {
                        val size = FileOutputStream(target).use { output ->
                            readChunks(expectedSizeBytes, PartialChunkSize, output, checkActive) { offset, count ->
                                val params = partialParams(partial, handle, offset, count)
                                transact(partial, params).dataPayload ?: byteArrayOf()
                            }
                        }
                        return CameraReadResult(size, UsbBulkMtpProtocol.operationLabel(partial))
                    } catch (error: Exception) {
                        if (error is CancellationException) throw error
                        checkActive()
                        UsbDebugLogger.w(DebugTag, "partial read failed handle=$handle fallback=GetObject: $error")
                        reopenTransport()
                    }
                }
                checkActive()
                return readObjectToFileViaFullObject(handle, target).also {
                    verifyObjectSize(expectedSizeBytes, it.bytesRead)
                }
            } finally {
                checkTransfer = {}
            }
        }

        private fun readObjectToFileViaFullObject(
            handle: Int,
            target: File,
        ): CameraReadResult {
            val transactionId = nextTransactionId + 1
            nextTransactionId = transactionId
            writeBulkOut(
                UsbBulkMtpProtocol.buildCommandContainer(
                    code = UsbBulkMtpProtocol.OperationGetObject,
                    transactionId = transactionId,
                    parameters = intArrayOf(handle),
                ),
            )

            var responseCode: Int? = null
            var responseParameters = intArrayOf()
            var totalBytesRead = 0L

            FileOutputStream(target).use { output ->
                while (responseCode == null) {
                    val packet = readContainerPacket(transactionId, UsbBulkMtpProtocol.OperationGetObject, output)
                    when (packet.header.type) {
                        UsbBulkMtpProtocol.ContainerTypeData -> totalBytesRead += packet.header.length - 12

                        UsbBulkMtpProtocol.ContainerTypeResponse -> {
                            responseCode = packet.header.code
                            responseParameters = UsbBulkMtpProtocol.parseResponseParameters(packet.payload)
                        }

                        UsbBulkMtpProtocol.ContainerTypeEvent -> {
                            UsbDebugLogger.d(
                                DebugTag,
                                "mtp event code=${UsbBulkMtpProtocol.responseLabel(packet.header.code)} tx=${packet.header.transactionId}",
                            )
                        }
                    }
                }
            }

            logTransaction(
                operationCode = UsbBulkMtpProtocol.OperationGetObject,
                transactionId = transactionId,
                responseCode = responseCode ?: UsbBulkMtpProtocol.ResponseGeneralError,
                parameters = intArrayOf(handle),
                responseParameters = responseParameters,
                byteCount = totalBytesRead.toInt().coerceAtLeast(0),
            )
            if (responseCode != UsbBulkMtpProtocol.ResponseOk) {
                throw MtpOperationException(
                    operationCode = UsbBulkMtpProtocol.OperationGetObject,
                    responseCode = responseCode ?: UsbBulkMtpProtocol.ResponseGeneralError,
                    transactionId = transactionId,
                )
            }
            return CameraReadResult(
                bytesRead = totalBytesRead,
                operationLabel = "GetObject",
            )
        }

        private fun reopenTransport() {
            runCatching { connection.releaseInterface(claim.usbInterface) }
            runCatching { connection.close() }

            val reopened = runCatching {
                openTransport(device)
            }.getOrElse { error ->
                throw UsbTransportException(
                    error.message ?: "无法重新打开 USB 设备连接",
                )
            }

            connection = reopened.connection
            claim = reopened.claim
            val reopenResult = transact(
                operationCode = UsbBulkMtpProtocol.OperationOpenSession,
                parameters = intArrayOf(sessionId),
                acceptedResponseCodes = intArrayOf(
                    UsbBulkMtpProtocol.ResponseOk,
                    UsbBulkMtpProtocol.ResponseSessionAlreadyOpen,
                ),
            )
            if (reopenResult.responseCode == UsbBulkMtpProtocol.ResponseSessionAlreadyOpen) {
                reopenResult.responseParameters.firstOrNull()
                    ?.takeIf { it > 0 }
                    ?.let { reopenedId -> sessionId = reopenedId }
            }
            UsbDebugLogger.d(
                DebugTag,
                "usb connection reopened and session re-opened sessionId=$sessionId",
            )
        }

        private fun transactRecoveringTransport(
            operationCode: Int,
            parameters: IntArray,
            acceptedResponseCodes: IntArray = intArrayOf(UsbBulkMtpProtocol.ResponseOk),
        ): MtpOperationResult {
            return try {
                transact(
                    operationCode = operationCode,
                    parameters = parameters,
                    acceptedResponseCodes = acceptedResponseCodes,
                )
            } catch (error: Throwable) {
                if (!error.isTransportFailure()) {
                    throw error
                }
                UsbDebugLogger.w(
                    DebugTag,
                    "transport error during ${UsbBulkMtpProtocol.operationLabel(operationCode)}, retrying once reason=${error.message.orEmpty()}",
                )
                reopenTransport()
                transact(
                    operationCode = operationCode,
                    parameters = parameters,
                    acceptedResponseCodes = acceptedResponseCodes,
                )
            }
        }

        private fun transact(
            operationCode: Int,
            parameters: IntArray,
            acceptedResponseCodes: IntArray = intArrayOf(UsbBulkMtpProtocol.ResponseOk),
        ): MtpOperationResult {
            check(!isClosed) { "USB MTP 会话已经关闭。" }
            val transactionId = nextTransactionId + 1
            nextTransactionId = transactionId
            writeBulkOut(
                UsbBulkMtpProtocol.buildCommandContainer(
                    code = operationCode,
                    transactionId = transactionId,
                    parameters = parameters,
                ),
            )

            var dataPayload: ByteArray? = null
            var responseCode: Int? = null
            var responseParameters = intArrayOf()

            while (responseCode == null) {
                val packet = readContainerPacket(transactionId, operationCode)
                when (packet.header.type) {
                    UsbBulkMtpProtocol.ContainerTypeData -> dataPayload = packet.payload
                    UsbBulkMtpProtocol.ContainerTypeResponse -> {
                        responseCode = packet.header.code
                        responseParameters = UsbBulkMtpProtocol.parseResponseParameters(packet.payload)
                    }
                    UsbBulkMtpProtocol.ContainerTypeEvent -> {
                        UsbDebugLogger.d(
                            DebugTag,
                            "mtp event code=${UsbBulkMtpProtocol.responseLabel(packet.header.code)} tx=${packet.header.transactionId}",
                        )
                    }
                }
            }

            logTransaction(
                operationCode = operationCode,
                transactionId = transactionId,
                responseCode = responseCode,
                parameters = parameters,
                responseParameters = responseParameters,
                byteCount = dataPayload?.size ?: 0,
            )

            if (responseCode !in acceptedResponseCodes) {
                throw MtpOperationException(
                    operationCode = operationCode,
                    responseCode = responseCode,
                    transactionId = transactionId,
                )
            }

            return MtpOperationResult(
                operationCode = operationCode,
                transactionId = transactionId,
                responseCode = responseCode,
                responseParameters = responseParameters,
                dataPayload = dataPayload,
            )
        }

        private fun writeBulkOut(bytes: ByteArray) {
            checkTransfer()
            val written = connection.bulkTransfer(
                claim.bulkOut,
                bytes,
                bytes.size,
                TransferTimeoutMillis,
            )
            if (written != bytes.size) {
                throw UsbTransportException(
                    "USB bulk out 写入失败，expected=${bytes.size} actual=$written",
                )
            }
        }

        private fun readContainerPacket(
            transactionId: Int,
            operationCode: Int,
            destination: OutputStream? = null,
        ): MtpPacket = readMtpPacket(transactionId, operationCode, destination, checkTransfer) { buffer, count ->
            connection.bulkTransfer(claim.bulkIn, buffer, count, TransferTimeoutMillis)
        }

        private fun logTransaction(
            operationCode: Int,
            transactionId: Int,
            responseCode: Int,
            parameters: IntArray,
            responseParameters: IntArray,
            byteCount: Int,
        ) {
            UsbDebugLogger.d(
                DebugTag,
                buildString {
                    append("mtp ")
                    append(UsbBulkMtpProtocol.operationLabel(operationCode))
                    append(" opcode=0x")
                    append(operationCode.toHex16())
                    append(" tx=")
                    append(transactionId)
                    append(" resp=")
                    append(UsbBulkMtpProtocol.responseLabel(responseCode))
                    append("(0x")
                    append(responseCode.toHex16())
                    append(')')
                    append(" params=")
                    append(parameters.joinToString(prefix = "[", postfix = "]"))
                    append(" respParams=")
                    append(responseParameters.joinToString(prefix = "[", postfix = "]"))
                    append(" bytes=")
                    append(byteCount)
                },
            )
        }

        override fun close() {
            if (isClosed) return
            runCatching {
                if (::deviceDescriptor.isInitialized) {
                    transact(
                        operationCode = UsbBulkMtpProtocol.OperationCloseSession,
                        parameters = intArrayOf(),
                        acceptedResponseCodes = intArrayOf(
                            UsbBulkMtpProtocol.ResponseOk,
                            UsbBulkMtpProtocol.ResponseSessionNotOpen,
                        ),
                    )
                }
            }
            isClosed = true
            runCatching { connection.releaseInterface(claim.usbInterface) }
            connection.close()
        }
    }

    private data class OpenedUsbTransport(
        val connection: UsbDeviceConnection,
        val claim: ClaimedUsbTransport,
    )

    private data class ClaimedUsbTransport(
        val usbInterface: UsbInterface,
        val bulkIn: UsbEndpoint,
        val bulkOut: UsbEndpoint,
        val interruptIn: UsbEndpoint?,
    )

    private data class MtpOperationResult(
        val operationCode: Int,
        val transactionId: Int,
        val responseCode: Int,
        val responseParameters: IntArray,
        val dataPayload: ByteArray?,
    )

    private companion object {
        const val DebugTag = "RawBridgeUsbDebug"
        const val TransferTimeoutMillis = 4_000
    }
}

private fun Throwable.isTransportFailure(): Boolean {
    return this is UsbTransportException ||
        message?.contains("USB bulk", ignoreCase = true) == true ||
        message?.contains("USB 接口", ignoreCase = true) == true ||
        message?.contains("USB 设备连接", ignoreCase = true) == true
}

internal fun File.toUriString(): String = Uri.fromFile(this).toString()
