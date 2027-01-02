package com.rawbridge.app

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.vector.ImageVector
import com.rawbridge.backend.ExportedOriginal
import com.rawbridge.backend.history.ExportAction
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

internal fun List<CapturePreviewItem>.filteredBy(
    filter: CapturePickerFilter,
    selectedIds: Set<String>,
): List<CapturePreviewItem> = when (filter) {
    CapturePickerFilter.All -> this
    CapturePickerFilter.Raw -> filter { it.fileType == CaptureFileType.Raw }
    CapturePickerFilter.Jpeg -> filter { it.fileType == CaptureFileType.Jpeg }
    CapturePickerFilter.Selected -> filter { it.id in selectedIds }
}

internal fun CapturePickerFilter.availableFor(multiSelect: Boolean, hasSelection: Boolean): CapturePickerFilter =
    if (this == CapturePickerFilter.Selected && !multiSelect && !hasSelection) CapturePickerFilter.All else this

internal fun RawBridgeUiState.withGallerySelection(
    filter: CapturePickerFilter = captureFilter,
    multiSelect: Boolean = isMultiSelectMode,
    ids: Set<String> = selectedCaptureIds,
    focusId: String? = focusedCaptureId,
): RawBridgeUiState {
    if (activeTransfer != null) return this
    val next = filter.availableFor(multiSelect, ids.isNotEmpty())
    val visible = captureLibrary.filteredBy(next, ids)
    return copy(
        captureFilter = next,
        isMultiSelectMode = multiSelect,
        selectedCaptureIds = ids,
        focusedCaptureId = focusId?.takeIf { id -> visible.any { it.id == id } } ?: visible.firstOrNull()?.id,
    )
}

internal fun formatMegabytes(value: Double): String {
    return when {
        value == 0.0 -> "0"
        value < 100 -> String.format(Locale.getDefault(), "%.1f", value)
        else -> value.toInt().toString()
    }
}

internal val timeFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
internal val fullFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

data class RawBridgeUiState(
    val galleryColumns: GalleryColumns = GalleryColumns.Three,
    val currentScreen: RawBridgeScreen = RawBridgeScreen.Home,
    val isConfigured: Boolean = false,
    val hasCompletedOnboarding: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.System,
    val setupDestination: SetupDestination = SetupDestination.Main,
    val isMultiSelectMode: Boolean = false,
    val config: ConnectionConfig = ConnectionConfig(),
    val exportRoot: String = config.saveDirectory,
    val photoExports: Map<String, PhotoExport> = emptyMap(),
    val previewCacheBytes: Long? = null,
    val clearingPreviewCache: Boolean = false,
    val serviceState: ReceiverServiceState = ReceiverServiceState.Stopped,
    val connectionCheckState: ConnectionCheckState = ConnectionCheckState.Idle,
    val captureLibrary: List<CapturePreviewItem> = emptyList(),
    val captureFilter: CapturePickerFilter = CapturePickerFilter.All,
    val selectedCaptureIds: Set<String> = emptySet(),
    val focusedCaptureId: String? = null,
    val activeTransfer: ActiveTransfer? = null,
    val recentSession: TransferSessionSummary? = null,
    val historyRecords: List<TransferHistoryRecord> = emptyList(),
    val historyFilter: HistoryFilter = HistoryFilter.All,
    val expandedRecordId: String? = null,
    val connectionNotice: ConnectionNotice? = null,
    val usbDebugLogs: List<UsbDebugLogLine> = emptyList(),
    val snackbarMessage: String? = null,
) {
    val filteredCaptureLibrary: List<CapturePreviewItem> by lazy(LazyThreadSafetyMode.NONE) {
        captureLibrary.filteredBy(captureFilter, selectedCaptureIds)
    }

    val focusedCapture: CapturePreviewItem? by lazy(LazyThreadSafetyMode.NONE) {
        captureLibrary.firstOrNull { it.id == focusedCaptureId }
            ?: filteredCaptureLibrary.firstOrNull()
            ?: captureLibrary.firstOrNull()
    }

    val selectedCaptures: List<CapturePreviewItem> by lazy(LazyThreadSafetyMode.NONE) {
        captureLibrary.filter { it.id in selectedCaptureIds }
    }

    val hasSelectedCaptures: Boolean
        get() = selectedCaptures.isNotEmpty()

    val selectedCaptureCount: Int
        get() = selectedCaptures.size

    val shouldShowSelectedFilter: Boolean
        get() = isMultiSelectMode || hasSelectedCaptures

    val allVisibleCapturesSelected: Boolean
        get() = filteredCaptureLibrary.isNotEmpty() &&
            filteredCaptureLibrary.all { it.id in selectedCaptureIds }

    val selectedPayloadLabel: String
        get() = "${formatMegabytes(selectedCaptures.sumOf { it.sizeInMegabytes })} MB"

    val filteredHistory: List<TransferHistoryRecord>
        get() = when (historyFilter) {
            HistoryFilter.All -> historyRecords
            HistoryFilter.Success -> historyRecords.filter { it.status == TransferResultStatus.Success }
            HistoryFilter.Failed -> historyRecords.filter { it.status == TransferResultStatus.Failed }
            HistoryFilter.Raw -> historyRecords.filter { it.fileType == CaptureFileType.Raw }
            HistoryFilter.Jpeg -> historyRecords.filter { it.fileType == CaptureFileType.Jpeg }
        }

    val topBarSupportingText: String
        get() = when {
            currentScreen == RawBridgeScreen.Setup && setupDestination == SetupDestination.About -> "\u5173\u4e8e"
            currentScreen == RawBridgeScreen.Setup && setupDestination == SetupDestination.UsbDebugLogs -> "USB 调试日志"
            else -> ""
        }
}

data class ConnectionNotice(
    val id: Long,
    val kind: ConnectionNoticeKind,
    val message: String,
)

enum class ConnectionNoticeKind {
    Connected,
    Disconnected,
}

data class ConnectionConfig(
    val connectedDeviceName: String? = null,
    val saveDirectory: String = "Pictures/RAWBridge",
    val autoCreateDateFolder: Boolean = true,
    val splitRawAndJpeg: Boolean = true,
    val clearPreviewCacheOnDisconnect: Boolean = false,
)

data class PhotoExport(
    val captureId: String,
    val action: ExportAction,
    val saved: ExportedOriginal? = null,
    val sharePending: Boolean = false,
    val error: String? = null,
) {
    val saving: Boolean get() = saved == null && error == null
    val busy: Boolean get() = saving || sharePending
}

data class CapturePreviewItem(
    val id: String,
    val fileName: String,
    val fileType: CaptureFileType,
    val sizeLabel: String,
    val sizeInMegabytes: Double,
    val shotTitle: String,
    val shotNote: String,
    val lensLabel: String,
    val capturedAt: LocalDateTime,
    val previewMood: CapturePreviewMood,
    val contentUri: String? = null,
    val thumbnailUri: String? = null,
    val transferState: TransferItemStatus = TransferItemStatus.Idle,
    val shouldFail: Boolean = false,
) {
    val previewModeLabel: String
        get() = if (fileType == CaptureFileType.Raw) "RAW \u5185\u5d4c\u9884\u89c8" else "JPEG \u7f29\u7565\u56fe"

    val storageHint: String
        get() = if (fileType == CaptureFileType.Raw) "RAW" else "JPEG"

    fun badgeText(selected: Boolean): String? {
        return when {
            transferState == TransferItemStatus.Receiving -> "\u5bfc\u51fa\u4e2d"
            transferState == TransferItemStatus.Pending -> "\u6392\u961f"
            transferState == TransferItemStatus.Success -> "\u5b8c\u6210"
            transferState == TransferItemStatus.Failed -> "\u5931\u8d25"
            selected -> "\u5df2\u9009"
            else -> null
        }
    }
}

data class TransferSessionSummary(
    val finishedAt: LocalDateTime,
    val successCount: Int,
    val failedCount: Int,
    val totalSizeLabel: String,
    val destinationLabel: String,
)

data class ActiveTransfer(
    val currentFileName: String,
    val progress: Float,
    val receivedCount: Int,
    val successCount: Int,
    val failedCount: Int,
    val totalSizeLabel: String,
    val targetCount: Int,
    val batchItems: List<TransferBatchItem>,
)

data class TransferBatchItem(
    val captureId: String,
    val fileName: String,
    val fileType: CaptureFileType,
    val sizeLabel: String,
    val status: TransferItemStatus,
)

data class TransferHistoryRecord(
    val id: String,
    val fileName: String,
    val fileType: CaptureFileType,
    val sizeLabel: String,
    val status: TransferResultStatus,
    val savedPath: String,
    val transferredAt: LocalDateTime,
    val message: String? = null,
    val action: ExportAction = ExportAction.Export,
)

data class UsbDebugLogLine(
    val id: Long,
    val time: String,
    val level: String,
    val tag: String,
    val message: String,
)

enum class RawBridgeScreen(
    val label: String,
    val supportingText: String,
    val icon: ImageVector,
) {
    Home("\u4e3b\u9875", "\u56fe\u5e93", Icons.Outlined.Home),
    Setup("\u914d\u7f6e", "USB \u8fde\u63a5", Icons.Outlined.Settings),
    History("\u8bb0\u5f55", "\u5bfc\u51fa\u5386\u53f2", Icons.Outlined.History),
}

enum class SetupDestination {
    Main,
    About,
    UsbDebugLogs,
}

enum class ReceiverServiceState(val label: String) {
    Stopped("\u672a\u8fde\u63a5"),
    Ready("\u5df2\u5c31\u7eea"),
    Receiving("\u5bfc\u51fa\u4e2d"),
}

enum class CapturePickerFilter(val label: String) {
    All("\u5168\u90e8"),
    Raw("RAW"),
    Jpeg("JPEG"),
    Selected("\u5df2\u9009"),
}

enum class TransferItemStatus(val label: String) {
    Idle("\u5f85\u547d"),
    Pending("\u6392\u961f"),
    Receiving("\u4f20\u8f93\u4e2d"),
    Success("\u5df2\u5b8c\u6210"),
    Failed("\u5931\u8d25"),
}

enum class TransferResultStatus(val label: String) {
    Success("\u6210\u529f"),
    Failed("\u5931\u8d25"),
}

enum class CaptureFileType(val label: String) {
    Jpeg("JPEG"),
    Raw("RAW"),
}

enum class HistoryFilter(val label: String) {
    All("\u5168\u90e8"),
    Success("\u6210\u529f"),
    Failed("\u5931\u8d25"),
    Raw("RAW"),
    Jpeg("JPEG"),
}

enum class CapturePreviewMood {
    WarmGlass,
    CoolSky,
    DeepSlate,
    SunsetRail,
    CityNight,
    FreshLeaf,
}

sealed interface ConnectionCheckState {
    val label: String

    data object Idle : ConnectionCheckState {
        override val label: String = "\u5f85\u68c0\u6d4b"
    }

    data object Checking : ConnectionCheckState {
        override val label: String = "\u68c0\u6d4b\u4e2d"
    }

    data class Result(
        val success: Boolean,
        val message: String,
    ) : ConnectionCheckState {
        override val label: String = if (success) "\u6210\u529f" else "\u5931\u8d25"
    }
}
