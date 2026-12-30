package com.rawbridge.backend.platform.usb

import android.content.Context
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import com.rawbridge.backend.config.TransferSettingsRepository
import com.rawbridge.backend.debug.UsbDebugLogger
import com.rawbridge.backend.platform.MTP_MODE
import com.rawbridge.backend.platform.UsbConnectionMonitor
import com.rawbridge.backend.storage.StoredFileType
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class AndroidUsbImportSessionEngine(
    context: Context,
    private val settingsRepository: TransferSettingsRepository,
    private val usbConnectionMonitor: UsbConnectionMonitor,
    private val browseClient: CameraBrowseClient,
) : UsbImportSessionEngine {
    private val appContext = context.applicationContext
    private val usbManager = appContext.getSystemService(Context.USB_SERVICE) as UsbManager

    private val _state = MutableStateFlow<UsbImportSessionState>(UsbImportSessionState.Stopped)
    override val state: StateFlow<UsbImportSessionState> = _state.asStateFlow()

    private val _catalog = MutableStateFlow<List<UsbCameraCatalogItem>>(emptyList())
    override val catalog: StateFlow<List<UsbCameraCatalogItem>> = _catalog.asStateFlow()

    private val sessionMutex = Mutex()

    private var catalogIndex = CameraCatalog()
    @Volatile private var visibleIds = emptyList<String>()

    private var activeRequest: UsbImportSessionStartRequest? = null
    private var activeDeviceName: String? = null
    private var activeDevice: UsbDevice? = null
    private var activeSession: CameraBrowseSession? = null
    private val previewCache by lazy { PreviewCache(appContext.cacheDir) }
    private var sessionGeneration: Long = 0L

    @Volatile
    private var stopRequested: Boolean = false

    override suspend fun start(request: UsbImportSessionStartRequest) {
        sessionMutex.withLock {
            val generation = beginNewSession(request)
            _state.value = UsbImportSessionState.Starting(request)
            UsbDebugLogger.d(
                DebugTag,
                "engine start requested mode=$MTP_MODE generation=$generation",
            )

            runCatching {
                startInternal(request, generation)
            }.onFailure { error ->
                UsbDebugLogger.e(DebugTag, "engine start failed generation=$generation", error)
                failActiveSession(
                    request = request,
                    reason = error.message ?: "无法建立 USB 浏览会话。",
                    generation = generation,
                    clearCatalog = true,
                )
            }
        }
    }

    override suspend fun refreshCatalog() {
        sessionMutex.withLock {
            val request = activeRequest ?: return
            val generation = sessionGeneration
            if (!isSessionActive(generation)) return

            UsbDebugLogger.d(DebugTag, "refreshCatalog requested generation=$generation")
            runCatching {
                refreshCatalogInternal(request, generation)
            }.onFailure { error ->
                UsbDebugLogger.e(DebugTag, "refreshCatalog failed generation=$generation", error)
                failActiveSession(
                    request = request,
                    reason = error.message ?: "刷新相机图库失败。",
                    generation = generation,
                    clearCatalog = false,
                )
            }
        }
    }

    override suspend fun importSelected(
        captureIds: List<String>,
        onEvent: suspend (UsbImportSessionEvent, checkActive: () -> Unit) -> Unit,
    ) {
        sessionMutex.withLock {
            val request = activeRequest ?: return
            val generation = sessionGeneration
            if (!isSessionActive(generation)) return

            val selection = captureIds.toHashSet()
            val targets = _catalog.value.filter { it.id in selection }
            val context = currentCoroutineContext()
            val checkActive = {
                context.ensureActive()
                if (stopRequested) throw CancellationException("已停止导入")
            }
            if (targets.isEmpty()) {
                UsbDebugLogger.w(DebugTag, "import skipped reason=no-targets selected=${captureIds.size}")
                return
            }

            val deviceName = activeDeviceName.orEmpty()
            val modeLabel = MTP_MODE

            try {
                importBatch(
                    targets, appContext.cacheDir, checkActive,
                    beforeRead = { index, item ->
                        _state.value = UsbImportSessionState.Importing(
                            deviceName = deviceName,
                            usbModeLabel = modeLabel,
                            captureId = item.id,
                            currentFileName = item.fileName,
                            currentIndex = index + 1,
                            totalCount = targets.size,
                        )
                    },
                    read = { item, file ->
                        readObjectToStaging(request, generation, item, file, checkActive)
                    },
                    deliver = { event -> onEvent(event, checkActive) },
                )
            } catch (cancelled: CancellationException) {
                if (!stopRequested) throw cancelled
            } finally {
                if (isSessionActive(generation) && _state.value is UsbImportSessionState.Importing) {
                    _state.value = UsbImportSessionState.Ready(deviceName, modeLabel)
                }
            }
        }
    }

    override suspend fun stop() {
        stopRequested = true
        sessionMutex.withLock {
            sessionGeneration += 1L
            activeRequest = null
            catalogIndex = CameraCatalog()
            visibleIds = emptyList()
            activeDeviceName = null
            activeDevice = null
            _catalog.value = emptyList()
            closeActiveSession()
            // The user may have saved a different cleanup preference after connecting.
            try {
                if (settingsRepository.current().clearPreviewCacheOnDisconnect && !previewCache.clear()) {
                    UsbDebugLogger.w(DebugTag, "部分缩略图缓存未能删除")
                }
            } catch (error: java.io.IOException) {
                UsbDebugLogger.w(DebugTag, "无法读取清理设置，保留缩略图缓存")
            }
            _state.value = UsbImportSessionState.Stopped
        }
    }

    private suspend fun readObjectToStaging(
        request: UsbImportSessionStartRequest,
        generation: Long,
        item: UsbCameraCatalogItem,
        stagingFile: File,
        checkActive: () -> Unit,
    ): CameraReadResult {
        val primarySession = ensureActiveSession(request) ?: error("USB 会话不可用。")
        return runCatching {
            withContext(Dispatchers.IO) {
                primarySession.readObjectToFile(
                    handle = item.objectHandle,
                    expectedSizeBytes = item.sizeBytes,
                    target = stagingFile,
                    checkActive = checkActive,
                )
            }
        }.recoverCatching { error ->
            if (error is CancellationException) throw error
            checkActive()
            UsbDebugLogger.w(
                DebugTag,
                "import retry requested handle=${item.objectHandle} file=${item.fileName} reason=${error.message.orEmpty()}",
            )
            reopenActiveSession(generation)
            checkActive()
            val retrySession = ensureActiveSession(request) ?: error("USB 会话重建失败。")
            withContext(Dispatchers.IO) {
                retrySession.readObjectToFile(
                    handle = item.objectHandle,
                    expectedSizeBytes = item.sizeBytes,
                    target = stagingFile,
                    checkActive = checkActive,
                )
            }
        }.getOrThrow()
    }

    private suspend fun startInternal(
        request: UsbImportSessionStartRequest,
        generation: Long,
    ) {
        val snapshot = usbConnectionMonitor.current()
        if (!snapshot.isConnected) {
            _state.value = UsbImportSessionState.Error(
                reason = snapshot.unavailableReason ?: "未检测到可用相机。",
                request = request,
            )
            return
        }
        if (!snapshot.hasPermission) {
            _state.value = UsbImportSessionState.Error(
                reason = snapshot.unavailableReason ?: "还没有 USB 访问权限。",
                request = request,
            )
            return
        }
        if (!snapshot.isReadyToBrowse) {
            _state.value = UsbImportSessionState.Error(
                reason = snapshot.unavailableReason ?: "当前 USB 会话暂时不可浏览。",
                request = request,
            )
            return
        }

        val device = selectCameraDevice()
        if (device == null) {
            _state.value = UsbImportSessionState.Error(
                reason = "未找到可用相机设备。",
                request = request,
            )
            return
        }

        val session = withContext(Dispatchers.IO) {
            browseClient.openSession(device)
        }
        if (!isSessionActive(generation)) {
            session.close()
            return
        }

        activeDevice = device
        activeSession = session
        activeDeviceName = snapshot.deviceName ?: "USB Camera"
        refreshCatalogInternal(request, generation)
        if (!isSessionActive(generation)) return

        _state.value = UsbImportSessionState.Ready(
            deviceName = activeDeviceName.orEmpty(),
            usbModeLabel = MTP_MODE,
        )
    }

    private suspend fun refreshCatalogInternal(
        request: UsbImportSessionStartRequest,
        generation: Long,
    ) {
        val session = ensureActiveSession(request) ?: return
        val modeLabel = MTP_MODE
        val publishIncrementally = _catalog.value.isEmpty()
        val items = withContext(Dispatchers.IO) {
            enumerateCatalog(
                session = session,
                device = activeDevice,
                modeLabel = modeLabel,
                generation = generation,
                publishIncrementally = publishIncrementally,
            )
        }
        if (!isSessionActive(generation)) return

        if (!publishIncrementally || _catalog.value != items) {
            _catalog.value = items
        }
        UsbDebugLogger.d(
            DebugTag,
            "refreshCatalog published count=${items.size} incremental=$publishIncrementally generation=$generation",
        )
        if (_state.value !is UsbImportSessionState.Importing) {
            _state.value = UsbImportSessionState.Ready(
                deviceName = activeDeviceName.orEmpty(),
                usbModeLabel = modeLabel,
            )
        }
    }

    private suspend fun ensureActiveSession(
        request: UsbImportSessionStartRequest,
    ): CameraBrowseSession? {
        val snapshot = usbConnectionMonitor.current()
        if (!snapshot.isReadyToBrowse) {
            _catalog.value = emptyList()
            _state.value = UsbImportSessionState.Error(
                reason = snapshot.unavailableReason ?: "USB 会话不可用。",
                request = request,
            )
            closeActiveSession()
            return null
        }

        val currentSession = activeSession
        if (currentSession != null) return currentSession

        val device = selectCameraDevice()
        if (device == null) {
            _state.value = UsbImportSessionState.Error(
                reason = "未找到可用相机设备。",
                request = request,
            )
            return null
        }

        return runCatching {
            withContext(Dispatchers.IO) {
                browseClient.openSession(device)
            }.also { session ->
                activeDevice = device
                activeSession = session
                activeDeviceName = snapshot.deviceName ?: activeDeviceName ?: "USB Camera"
                UsbDebugLogger.d(
                    DebugTag,
                    "session reopened for active engine device=${device.deviceName}",
                )
            }
        }.getOrElse { error ->
            UsbDebugLogger.e(
                DebugTag,
                "ensureActiveSession failed device=${device.deviceName} mode=$MTP_MODE",
                error,
            )
            _state.value = UsbImportSessionState.Error(
                reason = error.message ?: "重新建立 USB 会话失败。",
                request = request,
            )
            null
        }
    }

    private suspend fun reopenActiveSession(generation: Long) {
        if (!isSessionActive(generation)) return
        closeActiveSession()
        val device = selectCameraDevice() ?: error("未找到可用相机设备。")
        val session = withContext(Dispatchers.IO) {
            browseClient.openSession(device)
        }
        if (!isSessionActive(generation)) {
            session.close()
            return
        }
        activeDevice = device
        activeSession = session
        if (activeDeviceName.isNullOrBlank()) {
            activeDeviceName = usbConnectionMonitor.current().deviceName ?: "USB Camera"
        }
    }

    private fun enumerateCatalog(
        session: CameraBrowseSession,
        device: UsbDevice?,
        modeLabel: String,
        generation: Long,
        publishIncrementally: Boolean,
    ): List<UsbCameraCatalogItem> {
        UsbDebugLogger.d(
            DebugTag,
            "enumerateCatalog start device=${device?.deviceName ?: "unknown"} mode=$modeLabel generation=$generation incremental=$publishIncrementally",
        )
        val index = CameraCatalog()
        val publisher = CatalogProgressPublisher(generation, publishIncrementally, index)

        logDeviceCapabilities(device, modeLabel, session)
        if (session.storageIds.isEmpty()) {
            UsbDebugLogger.w(
                DebugTag,
                "enumerateCatalog storageIds-empty mode=$modeLabel device=${device?.deviceName ?: "unknown"}",
            )
        }
        session.storageIds.forEach { storageId ->
            runCatching {
                UsbDebugLogger.d(
                    DebugTag,
                    "enumerateCatalog storageId=$storageId (${storageId.toHexString()}) rootParent=${UsbBulkMtpProtocol.RootParentHandle}",
                )
                logStorageInfo(session.getStorageInfo(storageId))
                collectObjects(
                    session = session,
                    storageId = storageId,
                    parentHandle = UsbBulkMtpProtocol.RootParentHandle,
                    generation = generation,
                    index = index,
                    publisher = publisher,
                    visitedHandles = mutableSetOf(),
                )
            }.onFailure { error ->
                UsbDebugLogger.e(
                    DebugTag,
                    "enumerateCatalog storage failed storageId=$storageId generation=$generation",
                    error,
                )
            }
        }

        // A refresh may keep the same visible keys and produce no grid scroll event.
        for (id in visibleIds) {
            if (!isSessionActive(generation)) break
            index.resolve(id) { loadThumbnail(session, it) }
        }
        catalogIndex = index
        if (index.size == 0) {
            UsbDebugLogger.w(
                DebugTag,
                "enumerateCatalog empty-result storageCount=${session.storageIds.size} device=${device?.deviceName ?: "unknown"} mode=$modeLabel",
            )
        }
        UsbDebugLogger.d(
            DebugTag,
            "enumerateCatalog done rows=${index.size} storageCount=${session.storageIds.size}",
        )
        return index.snapshot()
    }

    private fun collectObjects(
        session: CameraBrowseSession,
        storageId: Int,
        parentHandle: Int,
        generation: Long,
        index: CameraCatalog,
        publisher: CatalogProgressPublisher,
        visitedHandles: MutableSet<Int>,
    ) {
        if (!isSessionActive(generation)) return

        val handles = session.getObjectHandles(storageId, parentHandle)
        UsbDebugLogger.d(
            DebugTag,
            "collectObjects handles=${handles.size} storageId=$storageId (${storageId.toHexString()}) parentHandle=$parentHandle",
        )
        // Sony returns a flat list for parent 0, including dated folders and their children.
        // Newer handles usually come last. Display order still uses capture timestamps.
        val folders = mutableListOf<Int>()
        var includesDescendants = false
        handles.reverse()
        handles.forEach { handle ->
            if (!isSessionActive(generation)) return
            if (!visitedHandles.add(handle)) return@forEach

            val info = session.getObjectInfo(handle)
            if (info == null) {
                UsbDebugLogger.w(
                    DebugTag,
                    "object skip handle=$handle storageId=$storageId parentHandle=$parentHandle reason=objectInfo-null",
                )
                return@forEach
            }
            if (parentHandle == UsbBulkMtpProtocol.RootParentHandle &&
                info.parentHandle != 0 && info.parentHandle != UsbBulkMtpProtocol.RootParentHandle
            ) includesDescendants = true
            logObjectInfo(storageId, info.parentHandle, handle, info)
            if (isAssociation(info)) {
                folders.add(handle)
                return@forEach
            }

            val fileName = info.fileName
            if (fileName.isBlank()) {
                UsbDebugLogger.w(
                    DebugTag,
                    "object skip handle=$handle storageId=$storageId reason=blank-name format=${info.formatCode.toFormatLabel()}",
                )
                return@forEach
            }

            val fileType = detectFileType(info)
            if (fileType == null) {
                UsbDebugLogger.w(
                    DebugTag,
                    "object skip handle=$handle storageId=$storageId name=$fileName format=${info.formatCode.toFormatLabel()} reason=unsupported-format",
                )
                return@forEach
            }

            val row = UsbCameraCatalogItem(
                id = "$storageId:$handle",
                objectHandle = handle,
                storageId = storageId,
                fileName = fileName,
                fileType = fileType,
                sizeBytes = info.compressedSizeBytes,
                capturedAtEpochMillis = ((info.dateCreatedEpochSeconds ?: info.dateModifiedEpochSeconds)
                    ?.times(1000L)) ?: System.currentTimeMillis(),
                thumbnailUri = null,
                previewSourceLabel = "待加载",
            )
            index.add(row, info.parentHandle)
            if (index.size <= FirstScreenPublishCount) {
                index.resolve(row.id) { loadThumbnail(session, it) }
            }
            if (publisher.shouldPublish()) {
                // Honour viewport changes even while the scanner still owns the USB session.
                for (id in visibleIds) {
                    if (!isSessionActive(generation)) return
                    index.resolve(id) { loadThumbnail(session, it) }
                }
                publisher.publish()
            }
        }

        // GetObjectHandles(parent=0) is already recursive on Sony. Reopening virtual
        // associations as directories can stall the USB endpoints on the ILCE-7M3.
        if (includesDescendants) return
        for (folder in folders) {
            if (!isSessionActive(generation)) return
            collectObjects(session, storageId, folder, generation, index, publisher, visitedHandles)
        }
    }

    override suspend fun loadPreviews(ids: List<String>) {
        visibleIds = ids
        withContext(Dispatchers.IO) {
            for (batch in ids.chunked(4)) {
                sessionMutex.withLock {
                    val session = activeSession ?: return@withContext
                    if (stopRequested || visibleIds !== ids) return@withContext
                    var changed = false
                    try {
                        for (id in batch) {
                            currentCoroutineContext().ensureActive()
                            if (stopRequested || visibleIds !== ids) break
                            if (catalogIndex.resolve(id) { loadThumbnail(session, it) }) changed = true
                        }
                    } finally {
                        if (changed && !stopRequested) _catalog.value = catalogIndex.snapshot()
                    }
                }
            }
        }
    }

    override suspend fun previewCacheSize(): Long = withContext(Dispatchers.IO) {
        previewCache.sizeBytes()
    }

    override suspend fun clearPreviewCache(): Boolean = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            val cleared = previewCache.clear()
            catalogIndex.clearPreviews()
            if (_catalog.value.isNotEmpty()) _catalog.value = catalogIndex.snapshot()
            cleared
        }
    }

    private fun loadThumbnail(session: CameraBrowseSession, item: UsbCameraCatalogItem): String? {
        if (stopRequested) return null
        val camera = session.deviceDescriptor.run { "$manufacturer:$model:$serialNumber" }
        return try {
            previewCache.getOrLoad(camera, item.storageId, item.fileName, orientation = {
                if (stopRequested) null else session.getOrientation(item.objectHandle)
            }) {
                session.getThumbnail(item.objectHandle)?.bytes
            }?.toUriString()
        } catch (error: java.io.IOException) {
            UsbDebugLogger.w(DebugTag, "缩略图缓存写入失败 handle=${item.objectHandle} error=${error.message}")
            null
        }
    }

    private fun detectFileType(info: CameraObjectDescriptor): StoredFileType? {
        return when (info.formatCode) {
            UsbBulkMtpProtocol.ObjectFormatExifJpeg,
            UsbBulkMtpProtocol.ObjectFormatJfif,
            UsbBulkMtpProtocol.ObjectFormatPng,
            -> StoredFileType.JPEG
            UsbBulkMtpProtocol.ObjectFormatDng,
            UsbBulkMtpProtocol.ObjectFormatSonyRaw,
            -> StoredFileType.RAW
            else -> detectFileTypeFromExtension(info.fileName)
        }
    }

    private fun detectFileTypeFromExtension(fileName: String): StoredFileType? {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg", "png" -> StoredFileType.JPEG
            "arw", "raw", "dng" -> StoredFileType.RAW
            else -> null
        }
    }

    private fun logObjectInfo(
        storageId: Int,
        parentHandle: Int,
        handle: Int,
        info: CameraObjectDescriptor,
    ) {
        UsbDebugLogger.d(
            DebugTag,
            "object info storageId=$storageId (${storageId.toHexString()}) parentHandle=$parentHandle handle=$handle name=${info.fileName} format=${info.formatCode.toFormatLabel()} size=${info.compressedSizeBytes} thumbFormat=${info.thumbFormatCode.toFormatLabel()} thumbSize=${info.thumbCompressedSizeBytes} sequence=${info.sequenceNumber}",
        )
    }

    private fun logDeviceCapabilities(
        device: UsbDevice?,
        modeLabel: String,
        session: CameraBrowseSession,
    ) {
        val info = session.deviceDescriptor
        UsbDebugLogger.d(
            DebugTag,
            "device info mode=$modeLabel deviceName=${device?.deviceName ?: "unknown"} manufacturer=${device?.manufacturerName.orEmpty()} product=${device?.productName.orEmpty()} interfaces=${device?.interfaceCount ?: 0} backend=${session.backendLabel} storageIds=${session.storageIds.joinToString(prefix = "[", postfix = "]")}",
        )
        UsbDebugLogger.d(
            DebugTag,
            "device capabilities manufacturer=${info.manufacturer} model=${info.model} version=${info.version} operations=${info.operationsSupported.joinToString { it.toString(16) }} events=${info.eventsSupported.size}",
        )
    }

    private fun logStorageInfo(info: CameraStorageDescriptor?) {
        if (info == null) {
            UsbDebugLogger.w(DebugTag, "storage info unavailable")
            return
        }
        UsbDebugLogger.d(
            DebugTag,
            "storage info id=${info.storageId} (${info.storageId.toHexString()}) description=${info.description} volume=${info.volumeIdentifier} freeSpace=${info.freeSpaceBytes} maxCapacity=${info.maxCapacityBytes}",
        )
    }

    private fun isAssociation(info: CameraObjectDescriptor): Boolean {
        return info.formatCode == UsbBulkMtpProtocol.ObjectFormatAssociation
    }

    private fun selectCameraDevice(): UsbDevice? {
        return usbManager.selectRawBridgeCameraDevice(requirePermission = true)
    }

    private fun closeActiveSession() {
        runCatching { activeSession?.close() }
        activeSession = null
    }

    private fun beginNewSession(request: UsbImportSessionStartRequest): Long {
        closeActiveSession()
        sessionGeneration += 1L
        stopRequested = false
        activeRequest = request
        return sessionGeneration
    }

    private fun failActiveSession(
        request: UsbImportSessionStartRequest,
        reason: String,
        generation: Long,
        clearCatalog: Boolean,
    ) {
        if (!isSessionActive(generation)) return
        if (clearCatalog) {
            _catalog.value = emptyList()
        }
        closeActiveSession()
        _state.value = UsbImportSessionState.Error(
            reason = reason,
            request = request,
        )
    }

    private fun isSessionActive(generation: Long): Boolean {
        return !stopRequested &&
            generation == sessionGeneration &&
            activeRequest != null
    }

    private inner class CatalogProgressPublisher(
        private val generation: Long,
        private val enabled: Boolean,
        private val index: CameraCatalog,
    ) {
        private var lastPublished = 0L

        fun shouldPublish(): Boolean = enabled && isSessionActive(generation) &&
            (index.size <= FirstScreenPublishCount ||
                System.nanoTime() - lastPublished >= 250_000_000L)

        fun publish() {
            if (!isSessionActive(generation)) return
            _catalog.value = index.snapshot()
            lastPublished = System.nanoTime()
        }
    }

    private companion object {
        const val DebugTag = "RawBridgeUsbDebug"
        const val FirstScreenPublishCount = 8
    }
}

private fun Int.toHexString(): String = "0x${toString(16).uppercase()}"

private fun Int.toFormatLabel(): String = "$this (${toHexString()})"
