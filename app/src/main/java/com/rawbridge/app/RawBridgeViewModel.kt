package com.rawbridge.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.rawbridge.backend.TransferBackend
import com.rawbridge.backend.config.ReceiverSettings
import com.rawbridge.backend.debug.UsbDebugLogLevel
import com.rawbridge.backend.debug.UsbDebugLogger
import com.rawbridge.backend.history.ExportAction
import com.rawbridge.backend.history.TransferFileRecord
import com.rawbridge.backend.history.TransferSession
import com.rawbridge.backend.platform.UsbConnectionSnapshot
import com.rawbridge.backend.platform.usb.UsbCameraCatalogItem
import com.rawbridge.backend.runtime.ReceiverRuntimeState
import com.rawbridge.backend.runtime.ReceiverServiceStatus
import com.rawbridge.backend.storage.StoragePolicyPlanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class RawBridgeViewModel(
    private val transferBackend: TransferBackend,
    private val uiPreferencesRepository: RawBridgeUiPreferencesRepository,
) : ViewModel() {
    private val _uiState = MutableStateFlow(initialBackendUiState())
    val uiState: StateFlow<RawBridgeUiState> = _uiState.asStateFlow()

    private var latestSettings: ReceiverSettings = ReceiverSettings()
    private var latestUiPreferences: RawBridgeUiPreferences = RawBridgeUiPreferences()
    private var latestRuntimeState: ReceiverRuntimeState = ReceiverRuntimeState()
    private var latestHistoryRecords: List<TransferFileRecord> = emptyList()
    private var latestSessions: List<TransferSession> = emptyList()
    private var latestCatalog: List<CapturePreviewItem> = emptyList()
    private var catalogIds: Set<String> = emptySet()
    private var pendingImportSelection: List<String>? = null
    private var lastObservedConnected: Boolean? = null
    private var lastObservedReadyToBrowse: Boolean? = null
    private var connectionNoticeCounter: Long = 0

    init {
        restoreUiPreferences()
        observeUsbSnapshots()
        observeSettings()
        observeRuntimeState()
        observeHistoryRecords()
        observeSessions()
        observeCatalog()
        observeUsbDebugLogs()
    }

    fun selectScreen(screen: RawBridgeScreen) {
        _uiState.update {
            it.copy(
                currentScreen = screen,
                setupDestination = SetupDestination.Main,
            )
        }
    }

    fun openSetupAbout() {
        _uiState.update {
            it.copy(
                currentScreen = RawBridgeScreen.Setup,
                setupDestination = SetupDestination.About,
            )
        }
    }

    fun closeSetupAbout() {
        _uiState.update { it.copy(setupDestination = SetupDestination.Main) }
    }

    fun openUsbDebugLogs() {
        _uiState.update {
            it.copy(
                currentScreen = RawBridgeScreen.Setup,
                setupDestination = SetupDestination.UsbDebugLogs,
            )
        }
    }

    fun closeUsbDebugLogs() {
        _uiState.update { it.copy(setupDestination = SetupDestination.Main) }
    }

    fun clearUsbDebugLogs() {
        transferBackend.clearUsbDebugLogs()
    }

    fun updateDirectory(value: String) {
        _uiState.update { it.copy(config = it.config.copy(saveDirectory = value)) }
    }

    fun setThemeMode(themeMode: ThemeMode) {
        _uiState.update { it.copy(themeMode = themeMode) }
        persistUiPreferencesFromState()
    }

    fun setAutoDateFolder(enabled: Boolean) {
        _uiState.update { it.copy(config = it.config.copy(autoCreateDateFolder = enabled)) }
    }

    fun setSplitStorage(enabled: Boolean) {
        _uiState.update { it.copy(config = it.config.copy(splitRawAndJpeg = enabled)) }
    }

    fun setClearPreviewCacheOnDisconnect(enabled: Boolean) {
        _uiState.update { it.copy(config = it.config.copy(clearPreviewCacheOnDisconnect = enabled)) }
    }

    suspend fun refreshPreviewCacheSize() {
        val bytes = transferBackend.usbImportSessionEngine.previewCacheSize()
        _uiState.update { it.copy(previewCacheBytes = bytes) }
    }

    fun clearPreviewCache() {
        if (_uiState.value.clearingPreviewCache) return
        _uiState.update { it.copy(clearingPreviewCache = true) }
        viewModelScope.launch {
            val cleared = transferBackend.usbImportSessionEngine.clearPreviewCache()
            _uiState.update {
                it.copy(
                    clearingPreviewCache = false,
                    previewCacheBytes = if (cleared) 0L else null,
                    snackbarMessage = if (cleared) "已清除本机缩略图缓存" else "部分缓存未能清除，请重试",
                )
            }
        }
    }

    fun saveConfiguration() {
        val settings = _uiState.value.config.toReceiverSettings()
        viewModelScope.launch {
            transferBackend.settingsRepository.save(settings)
            latestSettings = settings
            persistUiPreferences(
                latestUiPreferences.copy(hasCompletedOnboarding = true),
            )
            maybeAutoManageUsbSession(transferBackend.usbConnectionMonitor.current())
            syncUiFromBackend(
                snackbarMessage = "配置已保存，可以返回主页开始导出。",
                forceScreen = RawBridgeScreen.Home,
                onboardingCompleted = true,
            )
        }
    }

    fun runConnectionCheck() {
        _uiState.update { it.copy(connectionCheckState = ConnectionCheckState.Checking) }
        viewModelScope.launch {
            UsbDebugLogger.d(
                UiDebugTag,
                "runConnectionCheck start mode=MTP",
            )
            val monitor = transferBackend.usbConnectionMonitor
            val active = latestRuntimeState.status in setOf(
                ReceiverServiceStatus.Starting, ReceiverServiceStatus.Ready, ReceiverServiceStatus.Receiving,
            )
            // A second probe would claim the endpoints owned by the active transfer.
            val snapshot = if (active) monitor.current() else withContext(Dispatchers.IO) {
                monitor.refresh()
            }
            val result = buildConnectionResult(snapshot)
            maybeAutoManageUsbSession(snapshot)
            UsbDebugLogger.d(
                UiDebugTag,
                "runConnectionCheck result connected=${snapshot.isConnected} permission=${snapshot.hasPermission} ready=${snapshot.isReadyToBrowse} message=${result.message}",
            )

            _uiState.update { state ->
                state.copy(
                    config = state.config.copy(
                        connectedDeviceName = snapshot.deviceName ?: state.config.connectedDeviceName,
                    ),
                    connectionCheckState = result,
                )
            }
        }
    }

    fun refreshCatalog() {
        val state = _uiState.value
        if (state.serviceState == ReceiverServiceState.Receiving) {
            _uiState.update {
                it.copy(snackbarMessage = "当前正在导出，请等待本轮完成后再重新扫描。")
            }
            return
        }

        _uiState.update {
            it.copy(
                connectionCheckState = ConnectionCheckState.Checking,
                snackbarMessage = "正在重新扫描相机文件…",
            )
        }

        if (latestRuntimeState.status == ReceiverServiceStatus.Stopped ||
            latestRuntimeState.status == ReceiverServiceStatus.Error
        ) {
            startReceiver()
        } else {
            transferBackend.runtimeController.refreshCatalog()
        }
    }

    fun startReceiver() {
        val state = _uiState.value
        if (!state.isConfigured) {
            _uiState.update {
                it.copy(
                    currentScreen = RawBridgeScreen.Setup,
                    snackbarMessage = "请先保存 USB 导出参数，再启动会话。",
                )
            }
            return
        }
        if (latestRuntimeState.status == ReceiverServiceStatus.Starting ||
            state.serviceState == ReceiverServiceState.Ready ||
            state.serviceState == ReceiverServiceState.Receiving
        ) {
            return
        }

        transferBackend.runtimeController.startReceiver()
        _uiState.update {
            it.copy(
                currentScreen = RawBridgeScreen.Home,
                snackbarMessage = "正在启动 USB 会话，请稍候…",
            )
        }
    }

    fun stopReceiver() {
        pendingImportSelection = null
        transferBackend.runtimeController.stopReceiver()
        _uiState.update {
            it.copy(
                currentScreen = RawBridgeScreen.Home,
                snackbarMessage = "正在停止 USB 会话。",
            )
        }
    }

    fun setGalleryColumns(columns: GalleryColumns) {
        if (_uiState.value.galleryColumns == columns) return
        _uiState.update { it.copy(galleryColumns = columns) }
        persistUiPreferencesFromState()
    }

    fun selectCaptureFilter(filter: CapturePickerFilter) {
        _uiState.update { it.withGallerySelection(filter = filter) }
        persistUiPreferencesFromState()
    }

    fun focusCapture(captureId: String) {
        _uiState.update { state ->
            if (state.captureLibrary.none { it.id == captureId }) {
                state
            } else {
                state.copy(focusedCaptureId = captureId)
            }
        }
    }

    fun toggleMultiSelectMode() {
        _uiState.update { it.withGallerySelection(multiSelect = !it.isMultiSelectMode) }
        persistUiPreferencesFromState()
    }

    fun toggleCaptureSelection(captureId: String) {
        _uiState.update { state ->
            if (state.filteredCaptureLibrary.none { it.id == captureId }) return@update state
            val ids = state.selectedCaptureIds.toMutableSet()
            if (!ids.add(captureId)) ids.remove(captureId)
            state.withGallerySelection(multiSelect = true, ids = ids, focusId = captureId)
        }
        persistUiPreferencesFromState()
    }

    fun selectAllVisibleCaptures() {
        _uiState.update { state ->
            val visible = state.filteredCaptureLibrary.mapTo(hashSetOf()) { it.id }
            if (visible.isEmpty()) return@update state
            val ids = if (state.allVisibleCapturesSelected) {
                state.selectedCaptureIds - visible
            } else {
                state.selectedCaptureIds + visible
            }
            state.withGallerySelection(multiSelect = true, ids = ids)
        }
        persistUiPreferencesFromState()
    }

    fun clearSelectedCaptures() {
        _uiState.update { it.withGallerySelection(multiSelect = false, ids = emptySet()) }
        persistUiPreferencesFromState()
    }

    fun exportPhoto(captureId: String, action: ExportAction) {
        val state = _uiState.value
        val previous = state.photoExports[captureId]
        if (state.photoExports.values.any { it.busy } || captureId !in catalogIds) return
        if (previous?.saved != null) {
            if (action == ExportAction.SaveAndShare) {
                _uiState.update { it.withPhotoExport(previous.copy(sharePending = true)) }
            }
            return
        }
        val request = PhotoExport(captureId, action)
        if (state.activeTransfer != null || pendingImportSelection != null) {
            _uiState.update { it.withPhotoExport(request.copy(error = "已有导出任务，请稍后重试")) }
            return
        }
        _uiState.update { it.withPhotoExport(request) }
        viewModelScope.launch {
            val result = try {
                request.copy(
                    saved = transferBackend.runtimeController.exportOriginal(captureId, action),
                    sharePending = action == ExportAction.SaveAndShare,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                request.copy(error = error.message ?: "原片保存失败，请检查连接和手机空间")
            }
            _uiState.update { if (it.photoExports[captureId] === request) it.withPhotoExport(result) else it }
        }
    }

    fun shareHandled() {
        val export = _uiState.value.photoExports.values.firstOrNull { it.sharePending } ?: return
        val saved = export.saved ?: return
        _uiState.update { it.withPhotoExport(export.copy(action = ExportAction.SaveAndShare, sharePending = false)) }
        // Sharing a copy saved during this preview must not count as another file export.
        if (export.action == ExportAction.Save) {
            viewModelScope.launch {
                transferBackend.historyRepository.markShareRequested(saved.sessionId)
            }
        }
    }

    private fun RawBridgeUiState.withPhotoExport(export: PhotoExport) =
        copy(photoExports = photoExports + (export.captureId to export))

    fun clearPhotoExport(captureId: String? = null) {
        _uiState.update { it.copy(photoExports = if (captureId == null) emptyMap() else it.photoExports - captureId) }
    }

    fun runImportSelected() {
        val state = _uiState.value
        if (!state.isMultiSelectMode || state.activeTransfer != null) return
        if (state.selectedCaptureIds.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = "先从图库中选中要导出的 RAW 或 JPEG。")
            }
            return
        }

        when (state.serviceState) {
            ReceiverServiceState.Stopped -> {
                pendingImportSelection = state.selectedCaptureIds.toList()
                startReceiver()
                _uiState.update {
                    it.copy(snackbarMessage = "正在建立 USB 会话，就绪后会自动开始导出。")
                }
            }

            ReceiverServiceState.Ready -> {
                pendingImportSelection = null
                transferBackend.runtimeController.importSelected(state.selectedCaptureIds.toList())
                _uiState.update {
                    it.copy(snackbarMessage = "正在导出所选图片…")
                }
            }

            ReceiverServiceState.Receiving -> _uiState.update {
                it.copy(snackbarMessage = "当前已有导出进行中，请等待本轮完成。")
            }
        }
    }

    fun selectHistoryFilter(filter: HistoryFilter) {
        _uiState.update { it.copy(historyFilter = filter) }
    }

    fun toggleRecordExpanded(recordId: String) {
        _uiState.update {
            it.copy(expandedRecordId = if (it.expandedRecordId == recordId) null else recordId)
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            if (_uiState.value.activeTransfer != null) return@launch
            transferBackend.historyRepository.clearAll()
            latestHistoryRecords = emptyList()
            latestSessions = emptyList()
            syncUiFromBackend(snackbarMessage = "导出历史已清空。")
            _uiState.update { it.copy(expandedRecordId = null) }
        }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun consumeConnectionNotice() {
        _uiState.update { it.copy(connectionNotice = null) }
    }

    private fun restoreUiPreferences() {
        viewModelScope.launch {
            // This ViewModel is the sole writer. Replaying each asynchronous save here
            // could overwrite newer taps when the user selects several photos quickly.
            val initial = latestUiPreferences
            // Keep the selection across launches, but enter editing only on an explicit tap.
            val restored = uiPreferencesRepository.current().copy(isMultiSelectMode = false)
            if (latestUiPreferences !== initial) return@launch
            latestUiPreferences = restored
            syncUiFromBackend()
        }
    }

    private fun observeUsbSnapshots() {
        viewModelScope.launch {
            transferBackend.usbConnectionMonitor.snapshots.collect { snapshot ->
                maybeEmitConnectionNotice(snapshot)
                if (!snapshot.isReadyToBrowse) {
                    clearPhotoExport()
                    pendingImportSelection = null
                    if (latestUiPreferences.selectedCaptureIds.isNotEmpty() || latestUiPreferences.isMultiSelectMode) {
                        persistUiPreferences(
                            latestUiPreferences.copy(
                                captureFilter = latestUiPreferences.captureFilter.availableFor(false, false),
                                isMultiSelectMode = false,
                                selectedCaptureIds = emptySet(),
                            ),
                        )
                    }
                }
                maybeAutoManageUsbSession(snapshot)
                syncUiFromBackend()
            }
        }
    }

    private fun maybeEmitConnectionNotice(snapshot: UsbConnectionSnapshot) {
        val previousConnected = lastObservedConnected
        val previousReadyToBrowse = lastObservedReadyToBrowse

        if (previousConnected == null || previousReadyToBrowse == null) {
            lastObservedConnected = snapshot.isConnected
            lastObservedReadyToBrowse = snapshot.isReadyToBrowse
            return
        }

        when {
            previousConnected && !snapshot.isConnected -> {
                showConnectionNotice(
                    kind = ConnectionNoticeKind.Disconnected,
                    message = "\u5df2\u65ad\u5f00",
                )
            }

            !previousReadyToBrowse && snapshot.isReadyToBrowse -> {
                showConnectionNotice(
                    kind = ConnectionNoticeKind.Connected,
                    message = "\u5df2\u8fde\u63a5",
                )
            }
        }

        lastObservedConnected = snapshot.isConnected
        lastObservedReadyToBrowse = snapshot.isReadyToBrowse
    }

    private fun showConnectionNotice(
        kind: ConnectionNoticeKind,
        message: String,
    ) {
        connectionNoticeCounter += 1
        _uiState.update {
            it.copy(
                connectionNotice = ConnectionNotice(
                    id = connectionNoticeCounter,
                    kind = kind,
                    message = message,
                ),
            )
        }
    }

    private fun observeSettings() {
        viewModelScope.launch {
            transferBackend.settingsRepository.settings.collect { settings ->
                latestSettings = settings
                // Catalog updates must not reset unsaved edits in the settings screen.
                _uiState.update { it.copy(config = it.config.merge(settings)) }
                // A single probe owner prevents competing sessions when the app starts.
                val current = transferBackend.usbConnectionMonitor.current()
                if (!current.isReadyToBrowse) {
                    withContext(Dispatchers.IO) {
                        transferBackend.usbConnectionMonitor.refresh()
                    }
                }
                syncUiFromBackend()
            }
        }
    }

    private fun observeRuntimeState() {
        viewModelScope.launch {
            transferBackend.runtimeState.collect { runtimeState ->
                latestRuntimeState = runtimeState
                when (runtimeState.status) {
                    ReceiverServiceStatus.Ready -> runPendingImportIfNeeded()
                    ReceiverServiceStatus.Stopped,
                    ReceiverServiceStatus.Error,
                    -> pendingImportSelection = null
                    else -> Unit
                }
                syncUiFromBackend(
                    snackbarMessage = runtimeState.message.takeIf {
                        runtimeState.status == ReceiverServiceStatus.Error
                    },
                )
            }
        }
    }

    private fun observeHistoryRecords() {
        viewModelScope.launch {
            transferBackend.historyRepository.observeRecentRecords().collect { records ->
                latestHistoryRecords = records
                syncUiFromBackend()
            }
        }
    }

    private fun observeSessions() {
        viewModelScope.launch {
            transferBackend.historyRepository.observeRecentSessions(limit = 1).collect { sessions ->
                latestSessions = sessions
                syncUiFromBackend()
            }
        }
    }

    suspend fun loadPreviews(ids: List<String>) {
        transferBackend.usbImportSessionEngine.loadPreviews(ids)
    }

    private fun observeCatalog() {
        viewModelScope.launch {
            var cache = emptyMap<String, Pair<UsbCameraCatalogItem, CapturePreviewItem>>()
            transferBackend.usbImportSessionEngine.catalog.collect { catalog ->
                val (mapped, nextCache) = withContext(Dispatchers.Default) {
                    val index = HashMap<String, Pair<UsbCameraCatalogItem, CapturePreviewItem>>(catalog.size)
                    val rows = catalog.map { item ->
                        val entry = cache[item.id]?.takeIf { it.first == item } ?: (item to item.toUiModel())
                        index[item.id] = entry
                        entry.second
                    }
                    rows to index
                }
                if (catalog !== transferBackend.usbImportSessionEngine.catalog.value) return@collect
                cache = nextCache
                catalogIds = nextCache.keys
                if (_uiState.value.photoExports.keys.any { it !in catalogIds }) {
                    _uiState.update { it.copy(photoExports = it.photoExports.filterKeys { id -> id in catalogIds }) }
                }
                latestCatalog = mapped
                trimPersistedSelectionToCatalog()
                runPendingImportIfNeeded()
                syncUiFromBackend()
            }
        }
    }

    private fun observeUsbDebugLogs() {
        viewModelScope.launch {
            transferBackend.usbDebugLogs.collect { logs ->
                val visibleLogs = logs.filter { entry ->
                    entry.level != UsbDebugLogLevel.Debug
                }
                _uiState.update {
                    it.copy(usbDebugLogs = visibleLogs.asReversed().map { entry -> entry.toUiModel() })
                }
            }
        }
    }

    private fun syncUiFromBackend(
        snackbarMessage: String? = null,
        forceScreen: RawBridgeScreen? = null,
        onboardingCompleted: Boolean? = null,
    ) {
        val usbSnapshot = transferBackend.usbConnectionMonitor.current()
        val mostRecentSession = latestSessions.firstOrNull()

        _uiState.update { state ->
            val nextConfig = state.config
                .copy(
                    connectedDeviceName = latestRuntimeState.connectedDeviceName
                        ?: usbSnapshot.deviceName
                        ?: state.config.connectedDeviceName,
                )
            val nextLibrary = latestCatalog
            val validSelection = latestUiPreferences.selectedCaptureIds.filterTo(mutableSetOf()) { selectedId ->
                selectedId in catalogIds
            }
            val persistedMultiSelectMode = latestUiPreferences.isMultiSelectMode
            val nextFilter = latestUiPreferences.captureFilter.availableFor(
                persistedMultiSelectMode, validSelection.isNotEmpty(),
            )
            val nextFocus = state.focusedCaptureId?.takeIf { focusedId ->
                focusedId in catalogIds
            } ?: nextLibrary.firstOrNull()?.id
            val completedOnboarding = onboardingCompleted ?: latestUiPreferences.hasCompletedOnboarding

            state.copy(
                isConfigured = latestSettings.isValid(),
                hasCompletedOnboarding = completedOnboarding,
                themeMode = latestUiPreferences.themeMode,
                galleryColumns = latestUiPreferences.galleryColumns,
                currentScreen = forceScreen ?: state.currentScreen,
                config = nextConfig,
                exportRoot = StoragePolicyPlanner.normalizeSaveRoot(latestSettings.saveRoot),
                serviceState = latestRuntimeState.toUiState(),
                connectionCheckState = buildConnectionCheckState(
                    current = state.connectionCheckState,
                    snapshot = usbSnapshot,
                    hasCatalog = nextLibrary.isNotEmpty(),
                    runtimeState = latestRuntimeState,
                ),
                captureLibrary = nextLibrary,
                captureFilter = nextFilter,
                selectedCaptureIds = validSelection,
                focusedCaptureId = nextFocus,
                isMultiSelectMode = persistedMultiSelectMode,
                historyRecords = latestHistoryRecords.map { it.toUiModel() },
                recentSession = mostRecentSession?.toUiSummary(),
                activeTransfer = buildActiveTransfer(
                    runtimeState = latestRuntimeState,
                    session = mostRecentSession,
                    records = latestHistoryRecords,
                ),
                snackbarMessage = snackbarMessage ?: state.snackbarMessage,
            )
        }
    }

    private fun trimPersistedSelectionToCatalog() {
        if (latestCatalog.isEmpty() || latestRuntimeState.status == ReceiverServiceStatus.Starting) {
            return
        }
        val availableIds = catalogIds
        val trimmedSelection = latestUiPreferences.selectedCaptureIds.filterTo(mutableSetOf()) { it in availableIds }
        val trimmedFilter = latestUiPreferences.captureFilter.availableFor(
            latestUiPreferences.isMultiSelectMode, trimmedSelection.isNotEmpty(),
        )
        if (trimmedSelection != latestUiPreferences.selectedCaptureIds || trimmedFilter != latestUiPreferences.captureFilter) {
            persistUiPreferences(
                latestUiPreferences.copy(
                    captureFilter = trimmedFilter,
                    selectedCaptureIds = trimmedSelection,
                ),
            )
        }
    }

    private fun persistUiPreferencesFromState() {
        val snapshot = _uiState.value
        persistUiPreferences(
            latestUiPreferences.copy(
                hasCompletedOnboarding = snapshot.hasCompletedOnboarding,
                themeMode = snapshot.themeMode,
                galleryColumns = snapshot.galleryColumns,
                captureFilter = snapshot.captureFilter,
                isMultiSelectMode = snapshot.isMultiSelectMode,
                selectedCaptureIds = snapshot.selectedCaptureIds,
            ),
        )
    }

    private fun persistUiPreferences(preferences: RawBridgeUiPreferences) {
        latestUiPreferences = preferences
        viewModelScope.launch {
            uiPreferencesRepository.save(preferences)
        }
    }

    private fun maybeAutoManageUsbSession(snapshot: UsbConnectionSnapshot) {
        if (!latestSettings.canBrowse(snapshot)) {
            UsbDebugLogger.d(
                UiDebugTag,
                "autoManage skipped reason=not-ready connected=${snapshot.isConnected} permission=${snapshot.hasPermission} browsable=${snapshot.isBrowsable} protocolReady=${snapshot.protocolReady}",
            )
            return
        }

        when (latestRuntimeState.status) {
            ReceiverServiceStatus.Stopped,
            ReceiverServiceStatus.Error,
            -> {
                UsbDebugLogger.d(
                    UiDebugTag,
                    "autoManage action=startReceiver runtime=${latestRuntimeState.status}",
                )
                transferBackend.runtimeController.startReceiver()
            }

            ReceiverServiceStatus.Ready -> {
                if (latestCatalog.isEmpty()) {
                    UsbDebugLogger.d(
                        UiDebugTag,
                        "autoManage action=refreshCatalog runtime=${latestRuntimeState.status}",
                    )
                    transferBackend.runtimeController.refreshCatalog()
                }
            }

            ReceiverServiceStatus.Starting,
            ReceiverServiceStatus.Receiving,
            -> Unit
        }
    }

    private fun runPendingImportIfNeeded() {
        val pending = pendingImportSelection ?: return
        if (latestRuntimeState.status != ReceiverServiceStatus.Ready) {
            return
        }
        val current = transferBackend.usbImportSessionEngine.catalog.value
        if (current.isEmpty()) {
            transferBackend.runtimeController.refreshCatalog()
            return
        }

        val availableIds = current.mapTo(hashSetOf()) { it.id }
        val validPending = pending.filter { it in availableIds }
        pendingImportSelection = null

        if (validPending.isEmpty()) {
            _uiState.update {
                it.copy(snackbarMessage = "相机图库已刷新，但待导出文件已经不存在。")
            }
            return
        }

        transferBackend.runtimeController.importSelected(validPending)
    }

    companion object {
        private const val UiDebugTag = "RawBridgeUsbDebugUi"

        fun factory(
            transferBackend: TransferBackend,
            uiPreferencesRepository: RawBridgeUiPreferencesRepository,
        ): ViewModelProvider.Factory {
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    check(modelClass.isAssignableFrom(RawBridgeViewModel::class.java)) {
                        "Unsupported ViewModel class: ${modelClass.name}"
                    }
                    return RawBridgeViewModel(
                        transferBackend = transferBackend,
                        uiPreferencesRepository = uiPreferencesRepository,
                    ) as T
                }
            }
        }
    }
}
