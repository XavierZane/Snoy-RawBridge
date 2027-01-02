package com.rawbridge.app

import com.rawbridge.backend.config.ReceiverSettings
import com.rawbridge.backend.debug.UsbDebugLogEntry
import com.rawbridge.backend.debug.UsbDebugLogLevel
import com.rawbridge.backend.history.SessionLifecycleStatus
import com.rawbridge.backend.history.TransferFileRecord
import com.rawbridge.backend.history.TransferRecordStatus
import com.rawbridge.backend.history.TransferSession
import com.rawbridge.backend.platform.UsbConnectionSnapshot
import com.rawbridge.backend.platform.usb.UsbCameraCatalogItem
import com.rawbridge.backend.runtime.ReceiverRuntimeState
import com.rawbridge.backend.runtime.ReceiverServiceStatus
import com.rawbridge.backend.storage.StoragePolicyPlanner
import com.rawbridge.backend.storage.StoredFileType
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal fun initialBackendUiState(): RawBridgeUiState {
    return RawBridgeUiState(
        currentScreen = RawBridgeScreen.Home,
    )
}

internal fun ConnectionConfig.merge(settings: ReceiverSettings): ConnectionConfig {
    return copy(
        saveDirectory = settings.saveRoot,
        autoCreateDateFolder = settings.autoCreateDateFolder,
        splitRawAndJpeg = settings.splitRawAndJpeg,
        clearPreviewCacheOnDisconnect = settings.clearPreviewCacheOnDisconnect,
    )
}

internal fun ConnectionConfig.toReceiverSettings(): ReceiverSettings {
    val defaults = ReceiverSettings()
    return ReceiverSettings(
        saveRoot = StoragePolicyPlanner.normalizeSaveRoot(
            saveDirectory.ifBlank { defaults.saveRoot },
        ),
        autoCreateDateFolder = autoCreateDateFolder,
        splitRawAndJpeg = splitRawAndJpeg,
        clearPreviewCacheOnDisconnect = clearPreviewCacheOnDisconnect,
    )
}

internal fun ReceiverSettings.isValid(): Boolean {
    return saveRoot.isNotBlank()
}

// Browsing requires a usable camera and a valid destination, not a previous settings write.
internal fun ReceiverSettings.canBrowse(snapshot: UsbConnectionSnapshot): Boolean =
    isValid() && snapshot.isReadyToBrowse

internal fun ReceiverRuntimeState.toUiState(): ReceiverServiceState {
    return when (status) {
        ReceiverServiceStatus.Stopped -> ReceiverServiceState.Stopped
        ReceiverServiceStatus.Starting -> ReceiverServiceState.Ready
        ReceiverServiceStatus.Ready -> ReceiverServiceState.Ready
        ReceiverServiceStatus.Receiving -> ReceiverServiceState.Receiving
        ReceiverServiceStatus.Error -> ReceiverServiceState.Stopped
    }
}

internal fun buildConnectionResult(snapshot: UsbConnectionSnapshot): ConnectionCheckState.Result {
    return when {
        !snapshot.isConnected -> ConnectionCheckState.Result(
            success = false,
            message = snapshot.unavailableReason ?: "未检测到相机，请检查 USB 线和 OTG。",
        )

        !snapshot.hasPermission -> ConnectionCheckState.Result(
            success = false,
            message = snapshot.unavailableReason ?: "相机已连接，但还没有 USB 访问权限。",
        )

        !snapshot.isReadyToBrowse -> ConnectionCheckState.Result(
            success = false,
            message = snapshot.unavailableReason ?: "请将相机的 USB 连接模式设为 MTP，然后重新检测。",
        )

        else -> ConnectionCheckState.Result(
            success = true,
            message = "USB MTP 已就绪。",
        )
    }
}

internal fun buildConnectionCheckState(
    current: ConnectionCheckState,
    snapshot: UsbConnectionSnapshot,
    hasCatalog: Boolean,
    runtimeState: ReceiverRuntimeState,
): ConnectionCheckState {
    return when {
        current is ConnectionCheckState.Checking &&
            runtimeState.status == ReceiverServiceStatus.Starting -> ConnectionCheckState.Checking
        runtimeState.status == ReceiverServiceStatus.Error -> ConnectionCheckState.Result(
            success = false,
            message = runtimeState.message,
        )
        !snapshot.isConnected -> ConnectionCheckState.Result(
            success = false,
            message = snapshot.unavailableReason ?: "未检测到相机，请检查 USB 连接。",
        )
        snapshot.isConnected && !snapshot.hasPermission -> ConnectionCheckState.Result(
            success = false,
            message = snapshot.unavailableReason ?: "请在系统弹窗中授权 USB 访问。",
        )
        !snapshot.isReadyToBrowse -> ConnectionCheckState.Result(
            success = false,
            message = snapshot.unavailableReason ?: "请将相机的 USB 连接模式设为 MTP，然后重新检测。",
        )
        hasCatalog || runtimeState.status == ReceiverServiceStatus.Ready ||
            runtimeState.status == ReceiverServiceStatus.Receiving -> ConnectionCheckState.Result(
            success = true,
            message = "USB 会话已就绪，可浏览并按需导出。",
        )
        else -> current
    }
}

internal fun TransferFileRecord.toUiModel(): TransferHistoryRecord {
    return TransferHistoryRecord(
        id = recordId,
        action = action,
        fileName = savedFileName.ifBlank { originalFileName },
        fileType = fileType.toUiFileType(),
        sizeLabel = formatBytes(sizeBytes),
        status = when (status) {
            TransferRecordStatus.Success -> TransferResultStatus.Success
            TransferRecordStatus.Failed -> TransferResultStatus.Failed
        },
        savedPath = savedPath.orEmpty(),
        transferredAt = receivedAtEpochMillis.toLocalDateTime(),
        message = errorMessage,
    )
}

internal fun TransferSession.toUiSummary(): TransferSessionSummary? {
    val finishedAt = finishedAtEpochMillis ?: return null
    return TransferSessionSummary(
        finishedAt = finishedAt.toLocalDateTime(),
        successCount = successCount,
        failedCount = failedCount,
        totalSizeLabel = formatBytes(totalBytes),
        destinationLabel = targetDirectory,
    )
}

internal fun buildActiveTransfer(
    runtimeState: ReceiverRuntimeState,
    session: TransferSession?,
    records: List<TransferFileRecord>,
): ActiveTransfer? {
    val runningSession = session?.takeIf { it.status == SessionLifecycleStatus.Running } ?: return null
    val targetCount = runtimeState.totalCountHint
        .takeIf { it > 0 }
        ?: runningSession.totalCount
    if (runtimeState.status != ReceiverServiceStatus.Receiving && targetCount == 0) {
        return null
    }

    val sessionRecords = records
        .filter { it.sessionId == runningSession.sessionId }
        .sortedByDescending { it.receivedAtEpochMillis }
    val currentFileName = runtimeState.currentFileNameHint()
        ?: sessionRecords.firstOrNull()?.savedFileName
        ?: "等待下一张照片"
    val completedCount = runningSession.successCount + runningSession.failedCount
    val progress = when {
        targetCount <= 0 -> 0f
        else -> completedCount.toFloat() / targetCount.toFloat()
    }

    val batchItems = buildList {
        if (runtimeState.status == ReceiverServiceStatus.Receiving) {
            add(
                TransferBatchItem(
                    captureId = runtimeState.currentCaptureId ?: "receiving:$currentFileName",
                    fileName = currentFileName,
                    fileType = currentFileName.toUiFileType(),
                    sizeLabel = "--",
                    status = TransferItemStatus.Receiving,
                ),
            )
        }
        sessionRecords.take(6).forEach { record ->
            add(
                TransferBatchItem(
                    captureId = record.recordId,
                    fileName = record.savedFileName.ifBlank { record.originalFileName },
                    fileType = record.fileType.toUiFileType(),
                    sizeLabel = formatBytes(record.sizeBytes),
                    status = when (record.status) {
                        TransferRecordStatus.Success -> TransferItemStatus.Success
                        TransferRecordStatus.Failed -> TransferItemStatus.Failed
                    },
                ),
            )
        }
    }

    return ActiveTransfer(
        currentFileName = currentFileName,
        progress = progress.coerceIn(0f, 1f),
        receivedCount = completedCount,
        successCount = runningSession.successCount,
        failedCount = runningSession.failedCount,
        totalSizeLabel = formatBytes(runningSession.totalBytes),
        targetCount = targetCount.coerceAtLeast(1),
        batchItems = batchItems,
    )
}

private fun ReceiverRuntimeState.currentFileNameHint(): String? {
    if (status != ReceiverServiceStatus.Receiving) {
        return null
    }
    val prefix = "正在导出 "
    return if (message.startsWith(prefix) && message.length > prefix.length) {
        message.removePrefix(prefix)
    } else {
        null
    }
}

internal fun UsbCameraCatalogItem.toUiModel(): CapturePreviewItem {
    val capturedAt = capturedAtEpochMillis.toLocalDateTime()
    val previewMood = when (fileType) {
        StoredFileType.JPEG -> CapturePreviewMood.WarmGlass
        StoredFileType.RAW -> CapturePreviewMood.CoolSky
        StoredFileType.OTHER -> CapturePreviewMood.DeepSlate
    }
    return CapturePreviewItem(
        id = id,
        fileName = fileName,
        fileType = fileType.toUiFileType(),
        sizeLabel = formatBytes(sizeBytes),
        sizeInMegabytes = sizeBytes.toDouble() / 1024.0 / 1024.0,
        shotTitle = fileName.substringBeforeLast('.', fileName),
        shotNote = previewSourceLabel,
        lensLabel = previewSourceLabel,
        capturedAt = capturedAt,
        previewMood = previewMood,
        contentUri = null,
        thumbnailUri = thumbnailUri,
    )
}

private fun StoredFileType.toUiFileType(): CaptureFileType {
    return when (this) {
        StoredFileType.JPEG -> CaptureFileType.Jpeg
        StoredFileType.RAW -> CaptureFileType.Raw
        StoredFileType.OTHER -> CaptureFileType.Raw
    }
}

private fun String.toUiFileType(): CaptureFileType {
    return when (substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> CaptureFileType.Jpeg
        else -> CaptureFileType.Raw
    }
}

private fun Long.toLocalDateTime(): LocalDateTime {
    return LocalDateTime.ofInstant(Instant.ofEpochMilli(this), ZoneId.systemDefault())
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) {
        return "0 MB"
    }

    val megabytes = bytes.toDouble() / 1024.0 / 1024.0
    return if (megabytes >= 1.0) {
        "${formatMegabytes(megabytes)} MB"
    } else {
        val kilobytes = (bytes / 1024.0).toInt().coerceAtLeast(1)
        "$kilobytes KB"
    }
}

internal fun UsbDebugLogEntry.toUiModel(): UsbDebugLogLine {
    return UsbDebugLogLine(
        id = id,
        time = timestampMillis.toLocalDateTime().format(usbDebugTimeFormatter),
        level = when (level) {
            UsbDebugLogLevel.Debug -> "DEBUG"
            UsbDebugLogLevel.Warn -> "WARN"
            UsbDebugLogLevel.Error -> "ERROR"
        },
        tag = tag,
        message = message,
    )
}

private val usbDebugTimeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")
