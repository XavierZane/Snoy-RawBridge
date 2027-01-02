package com.rawbridge.backend.runtime

import android.app.Activity.RESULT_CANCELED
import android.app.Activity.RESULT_OK
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import android.os.ResultReceiver
import androidx.core.content.IntentCompat
import androidx.core.app.NotificationCompat
import com.rawbridge.backend.TransferBackendGraph
import com.rawbridge.backend.debug.UsbDebugLogger
import com.rawbridge.backend.history.ExportAction
import com.rawbridge.backend.history.SessionLifecycleStatus
import com.rawbridge.backend.platform.MTP_MODE
import com.rawbridge.backend.platform.UsbConnectionSnapshot
import com.rawbridge.backend.platform.usb.UsbImportSessionEvent
import com.rawbridge.backend.platform.usb.UsbImportSessionStartRequest
import com.rawbridge.backend.platform.usb.UsbImportSessionState
import com.rawbridge.backend.storage.SaveIncomingFileRequest
import java.io.File
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class TransferReceiverService : Service() {
    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO.limitedParallelism(1),
    )
    private val graph by lazy { TransferBackendGraph.services(applicationContext) }

    private var stateJob: Job? = null
    private var usbSnapshotJob: Job? = null

    private var stopping = false
    private var sessionTracker: TransferSessionTracker? = null
    private var pendingImportCaptureIds: List<String>? = null
    private var pendingStoppedRuntimeState: ReceiverRuntimeState? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
        observeSessionState()
        observeUsbSnapshots()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ActionStop -> stopReceiver()
            ActionStart -> startReceiver()
            ActionRefreshCatalog -> refreshCatalog()
            ActionExportOriginal -> {
                val reply = IntentCompat.getParcelableExtra(intent, ExtraReply, ResultReceiver::class.java)
                val id = intent.getStringExtra(ExtraCaptureId)
                val action = if (intent.getBooleanExtra(ExtraShare, false)) ExportAction.SaveAndShare else ExportAction.Save
                if (reply != null && id != null) exportOriginal(id, action, reply)
            }
            ActionImportSelected -> importSelected(
                intent.getStringArrayExtra(ExtraCaptureIds).orEmpty().toList(),
            )
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stateJob?.cancel()
        usbSnapshotJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeSessionState() {
        stateJob = serviceScope.launch {
            graph.usbImportSessionEngine.state.collectLatest { state ->
                if (state is UsbImportSessionState.Error) {
                    finalizeActiveSession(
                        status = SessionLifecycleStatus.Failed,
                        lastErrorMessage = state.reason,
                    )
                    publishRuntimeState(state.toRuntimeState())
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                    return@collectLatest
                }

                val runtimeState = if (state is UsbImportSessionState.Stopped) {
                    pendingStoppedRuntimeState?.also { pendingStoppedRuntimeState = null }
                        ?: state.toRuntimeState()
                } else {
                    state.toRuntimeState()
                }
                publishRuntimeState(runtimeState)

                if (state is UsbImportSessionState.Ready) {
                    serviceScope.launch { consumePendingImportIfReady() }
                }
            }
        }
    }

    private fun observeUsbSnapshots() {
        usbSnapshotJob = serviceScope.launch {
            graph.usbConnectionMonitor.snapshots.collect { snapshot ->
                val currentState = graph.usbImportSessionEngine.state.value
                if (snapshot.isReadyToBrowse) {
                    if (currentState is UsbImportSessionState.Ready &&
                        graph.usbImportSessionEngine.catalog.value.isEmpty()
                    ) {
                        graph.usbImportSessionEngine.refreshCatalog()
                        serviceScope.launch { consumePendingImportIfReady() }
                    }
                    return@collect
                }

                if (currentState is UsbImportSessionState.Stopped) {
                    return@collect
                }

                if (stopping) return@collect
                stopping = true
                pendingImportCaptureIds = null
                val hadActiveBatch = sessionTracker != null
                val terminalState = ReceiverRuntimeState(
                    status = if (hadActiveBatch) {
                        ReceiverServiceStatus.Error
                    } else {
                        ReceiverServiceStatus.Stopped
                    },
                    connectedDeviceName = snapshot.deviceName,
                    usbModeLabel = snapshot.usbModeLabel,
                    message = snapshot.unavailableMessage(),
                )

                pendingStoppedRuntimeState = terminalState
                graph.usbImportSessionEngine.stop()
                if (hadActiveBatch) {
                    finalizeActiveSession(
                        status = SessionLifecycleStatus.Failed,
                        lastErrorMessage = terminalState.message,
                    )
                }

                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun startReceiver() {
        serviceScope.launch {
            runCatching {
                ensureReceiverSessionStarted()
            }.onFailure { error ->
                UsbDebugLogger.e(DebugTag, "service startReceiver failed", error)
                publishRuntimeState(
                    ReceiverRuntimeState(
                        status = ReceiverServiceStatus.Error,
                        connectedDeviceName = latestConnectedDeviceName(),
                        usbModeLabel = latestUsbModeLabel(),
                        message = error.message ?: "启动 USB 会话失败。",
                    ),
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun stopReceiver() {
        serviceScope.launch {
            if (stopping) return@launch
            stopping = true
            pendingImportCaptureIds = null

            pendingStoppedRuntimeState = ReceiverRuntimeState(
                status = ReceiverServiceStatus.Stopped,
                connectedDeviceName = latestConnectedDeviceName(),
                usbModeLabel = latestUsbModeLabel(),
                message = "\u5df2\u505c\u6b62 USB \u4f1a\u8bdd\u3002",
            )

            graph.usbImportSessionEngine.stop()
            finalizeActiveSession(status = SessionLifecycleStatus.Cancelled)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun refreshCatalog() {
        serviceScope.launch {
            runCatching {
                when (graph.usbImportSessionEngine.state.value) {
                    UsbImportSessionState.Stopped,
                    is UsbImportSessionState.Error,
                    -> {
                        if (ensureReceiverSessionStarted()) {
                            graph.usbImportSessionEngine.refreshCatalog()
                        }
                    }

                    is UsbImportSessionState.Starting -> Unit
                    is UsbImportSessionState.Ready,
                    is UsbImportSessionState.Importing,
                    -> graph.usbImportSessionEngine.refreshCatalog()
                }
            }.onFailure { error ->
                UsbDebugLogger.e(DebugTag, "service refreshCatalog failed", error)
                publishRuntimeState(
                    ReceiverRuntimeState(
                        status = ReceiverServiceStatus.Error,
                        connectedDeviceName = latestConnectedDeviceName(),
                        usbModeLabel = latestUsbModeLabel(),
                        message = error.message ?: "刷新相机图库失败。",
                    ),
                )
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun importSelected(captureIds: List<String>) {
        if (captureIds.isEmpty()) return

        UsbDebugLogger.d(
            DebugTag,
            "service importSelected requested count=${captureIds.size} ids=${captureIds.joinToString(prefix = "[", postfix = "]")}",
        )
        serviceScope.launch {
            when (graph.usbImportSessionEngine.state.value) {
                UsbImportSessionState.Stopped,
                is UsbImportSessionState.Error,
                -> {
                    UsbDebugLogger.d(
                        DebugTag,
                        "service importSelected state=StoppedOrError action=startReceiver",
                    )
                    pendingImportCaptureIds = captureIds
                    ensureReceiverSessionStarted()
                }

                is UsbImportSessionState.Starting -> {
                    UsbDebugLogger.d(
                        DebugTag,
                        "service importSelected state=Starting action=queuePending",
                    )
                    pendingImportCaptureIds = captureIds
                }

                is UsbImportSessionState.Ready -> {
                    UsbDebugLogger.d(
                        DebugTag,
                        "service importSelected state=Ready action=consumePending",
                    )
                    pendingImportCaptureIds = captureIds
                    serviceScope.launch { consumePendingImportIfReady() }
                }

                is UsbImportSessionState.Importing -> {
                    UsbDebugLogger.d(
                        DebugTag,
                        "service importSelected state=Importing action=ignore",
                    )
                }
            }
        }
    }

    private suspend fun ensureReceiverSessionStarted(): Boolean {
        when (graph.usbImportSessionEngine.state.value) {
            is UsbImportSessionState.Starting,
            is UsbImportSessionState.Ready,
            is UsbImportSessionState.Importing,
            -> return true

            UsbImportSessionState.Stopped,
            is UsbImportSessionState.Error,
            -> Unit
        }

        val settings = graph.settingsRepository.current()

        val startingState = ReceiverRuntimeState(
            status = ReceiverServiceStatus.Starting,
            usbModeLabel = MTP_MODE,
            message = "\u6b63\u5728\u542f\u52a8 USB \u4f1a\u8bdd\u2026",
        )
        TransferRuntimeBus.publish(startingState)
        startForeground(NotificationId, buildNotification(startingState))
        UsbDebugLogger.d(
            DebugTag,
            "ensureReceiverSessionStarted mode=$MTP_MODE",
        )

        val snapshot = graph.usbConnectionMonitor.current().takeIf { it.isReadyToBrowse }
            ?: graph.usbConnectionMonitor.refresh()
        if (!snapshot.isReadyToBrowse) {
            publishRuntimeState(
                ReceiverRuntimeState(
                    status = ReceiverServiceStatus.Stopped,
                    connectedDeviceName = snapshot.deviceName,
                    usbModeLabel = snapshot.usbModeLabel,
                    message = snapshot.startFailureMessage(),
                ),
            )
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return false
        }

        UsbDebugLogger.d(
            DebugTag,
            "ensureReceiverSessionStarted snapshot ready connected=${snapshot.isConnected} permission=${snapshot.hasPermission} mode=${snapshot.usbModeLabel.orEmpty()} backend=${snapshot.browseBackendLabel.orEmpty()}",
        )
        graph.usbImportSessionEngine.start(
            UsbImportSessionStartRequest(settings = settings),
        )
        return graph.usbImportSessionEngine.state.value !is UsbImportSessionState.Error
    }

    private suspend fun consumePendingImportIfReady() {
        if (stopping || sessionTracker != null) return
        val pendingIds = pendingImportCaptureIds ?: return
        if (graph.usbImportSessionEngine.state.value !is UsbImportSessionState.Ready) {
            UsbDebugLogger.d(
                DebugTag,
                "consumePendingImportIfReady skipped state=${graph.usbImportSessionEngine.state.value::class.simpleName}",
            )
            return
        }

        if (graph.usbImportSessionEngine.catalog.value.isEmpty()) {
            UsbDebugLogger.d(
                DebugTag,
                "consumePendingImportIfReady catalog-empty action=refreshCatalog",
            )
            graph.usbImportSessionEngine.refreshCatalog()
        }

        val available = graph.usbImportSessionEngine.catalog.value.mapTo(hashSetOf()) { it.id }
        val importIds = pendingIds.distinct().filter { it in available }
        if (stopping || pendingImportCaptureIds !== pendingIds) return
        pendingImportCaptureIds = null

        if (importIds.isEmpty()) {
            UsbDebugLogger.w(
                DebugTag,
                "consumePendingImportIfReady no-valid-ids pending=${pendingIds.joinToString(prefix = "[", postfix = "]")}",
            )
            UsbDebugLogger.e(
                DebugTag,
                "import aborted because selected items are missing from current camera catalog",
            )
            return
        }

        UsbDebugLogger.d(
            DebugTag,
            "consumePendingImportIfReady importIds=${importIds.joinToString(prefix = "[", postfix = "]")}",
        )
        runImportBatch(importIds)
    }

    private fun exportOriginal(captureId: String, action: ExportAction, reply: ResultReceiver) {
        serviceScope.launch {
            val result = Bundle()
            try {
                val engine = graph.usbImportSessionEngine
                val state = engine.state.first { it !is UsbImportSessionState.Starting }
                check(state !is UsbImportSessionState.Importing && pendingImportCaptureIds == null) {
                    "正在导出其他照片，请稍后重试"
                }
                check(state is UsbImportSessionState.Ready && engine.catalog.value.any { it.id == captureId }) {
                    "照片不可用，请检查相机连接"
                }
                val batch = runImportBatch(listOf(captureId), action) ?: error("导出已中断，请重试")
                val uri = batch.lastSavedUri ?: error(batch.runningSession().lastErrorMessage ?: "原片保存失败")
                result.putString(Intent.EXTRA_STREAM, uri)
                result.putString(ExtraSessionId, batch.sessionId)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                result.putString(Intent.EXTRA_TEXT, error.message ?: "无法导出原片")
            } finally {
                reply.send(if (result.containsKey(Intent.EXTRA_STREAM)) RESULT_OK else RESULT_CANCELED, result)
            }
        }
    }

    private suspend fun runImportBatch(
        importIds: List<String>,
        action: ExportAction = ExportAction.Export,
    ): TransferSessionTracker? {
        // The user may have changed the destination since connecting the camera.
        val settings = graph.settingsRepository.current()
        if (stopping || sessionTracker != null) return null
        val tracker = TransferSessionTracker(settings = settings, action = action).apply { startBatch(importIds.size) }
        sessionTracker = tracker
        try {
            graph.historyRepository.upsertSession(tracker.runningSession())
            if (stopping) return null
            graph.usbImportSessionEngine.importSelected(importIds) { event, checkActive ->
                val record = when (event) {
                    is UsbImportSessionEvent.FileImportFailed -> tracker.recordFailure(event)
                    is UsbImportSessionEvent.FileImported -> persistImportedFile(tracker, event, checkActive)
                }
                graph.historyRepository.recordProgress(tracker.runningSession(), record)
            }
            if (!stopping && tracker === sessionTracker) {
                if (tracker.completedCount() == importIds.size) {
                    finalizeActiveSession(SessionLifecycleStatus.Completed)
                    return tracker
                } else {
                    finalizeActiveSession(SessionLifecycleStatus.Failed, "导出未完成")
                }
            }
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            UsbDebugLogger.e(DebugTag, "import batch failed", error)
            if (!stopping) finalizeActiveSession(SessionLifecycleStatus.Failed, error.message)
        }
        return null
    }

    private suspend fun persistImportedFile(
        tracker: TransferSessionTracker,
        event: UsbImportSessionEvent.FileImported,
        checkActive: () -> Unit,
    ) = try {
        val saved = File(event.stagingPath).inputStream().use { source ->
            graph.incomingFileStore.saveIncomingFile(
                request = SaveIncomingFileRequest(
                    settings = tracker.settings,
                    originalFileName = event.fileName,
                    mimeType = event.fileName.toMimeType(),
                    receivedAt = Instant.ofEpochMilli(event.importedAtEpochMillis),
                ),
                source = source,
                expectedBytes = event.sizeBytes,
                checkActive = checkActive,
            )
        }
        tracker.recordSuccess(event.fileName, saved)
    } catch (error: Exception) {
        if (error is CancellationException) throw error
        UsbDebugLogger.e(DebugTag, "save failed file=${event.fileName}", error)
        tracker.recordFailure(
            UsbImportSessionEvent.FileImportFailed(
                event.captureId, event.fileName, error.message ?: "保存失败", event.importedAtEpochMillis,
            ),
        )
    }

    private suspend fun finalizeActiveSession(
        status: SessionLifecycleStatus,
        lastErrorMessage: String? = null,
    ) {
        val tracker = sessionTracker ?: return
        sessionTracker = null
        tracker.markError(lastErrorMessage)
        val finalSession = tracker.finishedSession(status)
        graph.historyRepository.finishSession(
            sessionId = finalSession.sessionId,
            status = finalSession.status,
            totalCount = finalSession.totalCount,
            successCount = finalSession.successCount,
            failedCount = finalSession.failedCount,
            totalBytes = finalSession.totalBytes,
            finishedAtEpochMillis = finalSession.finishedAtEpochMillis ?: System.currentTimeMillis(),
            lastErrorMessage = finalSession.lastErrorMessage,
        )
    }

    private fun publishRuntimeState(state: ReceiverRuntimeState) {
        TransferRuntimeBus.publish(state)
        if (state.status != ReceiverServiceStatus.Stopped) {
            getSystemService(NotificationManager::class.java).notify(
                NotificationId,
                buildNotification(state),
            )
        }
    }

    private fun buildNotification(state: ReceiverRuntimeState): Notification {
        val contentText = buildString {
            append(state.message)
            if (!state.connectedDeviceName.isNullOrBlank()) {
                append(" / ")
                append(state.connectedDeviceName)
            }
            if (!state.usbModeLabel.isNullOrBlank()) {
                append(" / ")
                append(state.usbModeLabel)
            }
        }

        return NotificationCompat.Builder(this, ChannelId)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle("RAWBridge USB")
            .setContentText(contentText)
            .setOngoing(state.status != ReceiverServiceStatus.Stopped)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(ChannelId) != null) return

        val channel = NotificationChannel(
            ChannelId,
            "RAWBridge USB",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "\u663e\u793a USB \u6d4f\u89c8\u4e0e\u5bfc\u51fa\u4f1a\u8bdd\u72b6\u6001\u3002"
        }
        manager.createNotificationChannel(channel)
    }

    private fun UsbImportSessionState.toRuntimeState(): ReceiverRuntimeState {
        val lockedTotalCount = sessionTracker?.totalCount() ?: 0
        return when (this) {
            UsbImportSessionState.Stopped -> ReceiverRuntimeState(
                status = ReceiverServiceStatus.Stopped,
                connectedDeviceName = latestConnectedDeviceName(),
                usbModeLabel = latestUsbModeLabel(),
                message = "\u672a\u542f\u52a8 USB \u4f1a\u8bdd\u3002",
            )

            is UsbImportSessionState.Starting -> ReceiverRuntimeState(
                status = ReceiverServiceStatus.Starting,
                usbModeLabel = MTP_MODE,
                message = "\u6b63\u5728\u5efa\u7acb $MTP_MODE \u4f1a\u8bdd\u2026",
            )

            is UsbImportSessionState.Ready -> ReceiverRuntimeState(
                status = ReceiverServiceStatus.Ready,
                connectedDeviceName = deviceName,
                usbModeLabel = usbModeLabel,
                totalCountHint = lockedTotalCount,
                message = "\u76f8\u673a\u5df2\u8fde\u63a5\uff0c\u53ef\u6d4f\u89c8\u5e76\u6309\u9700\u5bfc\u51fa\u3002",
            )

            is UsbImportSessionState.Importing -> ReceiverRuntimeState(
                status = ReceiverServiceStatus.Receiving,
                connectedDeviceName = deviceName,
                usbModeLabel = usbModeLabel,
                currentCaptureId = captureId,
                currentIndex = currentIndex,
                totalCountHint = lockedTotalCount.coerceAtLeast(totalCount),
                message = "\u6b63\u5728\u5bfc\u51fa $currentFileName",
            )

            is UsbImportSessionState.Error -> ReceiverRuntimeState(
                status = ReceiverServiceStatus.Error,
                connectedDeviceName = latestConnectedDeviceName(),
                usbModeLabel = latestUsbModeLabel(),
                totalCountHint = lockedTotalCount,
                message = reason,
            )
        }
    }

    private fun latestConnectedDeviceName(): String? {
        return when (val state = graph.usbImportSessionEngine.state.value) {
            is UsbImportSessionState.Ready -> state.deviceName
            is UsbImportSessionState.Importing -> state.deviceName
            else -> graph.usbConnectionMonitor.current().deviceName
        }
    }

    private fun latestUsbModeLabel(): String? = graph.usbConnectionMonitor.current().usbModeLabel

    private fun UsbConnectionSnapshot.startFailureMessage(): String {
        return when {
            !isConnected -> unavailableReason
                ?: "\u672a\u68c0\u6d4b\u5230\u901a\u8fc7 USB \u8fde\u63a5\u7684\u76f8\u673a\uff0c\u8bf7\u68c0\u67e5\u6570\u636e\u7ebf\u548c OTG\u3002"
            !hasPermission -> unavailableReason
                ?: "\u68c0\u6d4b\u5230\u76f8\u673a\uff0c\u4f46\u8fd8\u6ca1\u6709 USB \u8bbf\u95ee\u6743\u9650\uff0c\u8bf7\u5728\u7cfb\u7edf\u5f39\u7a97\u4e2d\u6388\u6743\u3002"
            !isBrowsable -> unavailableReason
                ?: "请将相机的 USB 连接模式设为 MTP，然后重新扫描。"
            else -> "\u5f53\u524d USB \u4f1a\u8bdd\u6682\u65f6\u4e0d\u53ef\u7528\u3002"
        }
    }

    private fun UsbConnectionSnapshot.unavailableMessage(): String {
        return when {
            !isConnected -> "\u76f8\u673a\u5df2\u65ad\u5f00\uff0cUSB \u4f1a\u8bdd\u5df2\u7ed3\u675f\u3002"
            !hasPermission -> "\u5df2\u4e22\u5931 USB \u8bbf\u95ee\u6743\u9650\uff0c\u8bf7\u91cd\u65b0\u6388\u6743\u540e\u518d\u626b\u63cf\u3002"
            !isBrowsable -> unavailableReason
                ?: "请将相机的 USB 连接模式设为 MTP，然后重新扫描。"
            else -> unavailableReason
                ?: "\u5f53\u524d USB \u4f1a\u8bdd\u4e0d\u53ef\u7528\u3002"
        }
    }

    private fun String.toMimeType(): String? {
        return when (substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "arw" -> "image/x-sony-arw"
            "dng" -> "image/x-adobe-dng"
            else -> null
        }
    }

    companion object {
        private const val DebugTag = "RawBridgeUsbDebug"
        private const val ChannelId = "rawbridge.receiver"
        private const val NotificationId = 62001
        private const val ActionStart = "com.rawbridge.backend.action.START_RECEIVER"
        private const val ActionStop = "com.rawbridge.backend.action.STOP_RECEIVER"
        private const val ActionRefreshCatalog = "com.rawbridge.backend.action.REFRESH_CATALOG"
        private const val ActionImportSelected = "com.rawbridge.backend.action.IMPORT_SELECTED"
        private const val ExtraCaptureIds = "capture_ids"
        private const val ActionExportOriginal = "com.rawbridge.backend.action.EXPORT_ORIGINAL"
        private const val ExtraShare = "share"
        internal const val ExtraSessionId = "session_id"
        private const val ExtraCaptureId = "capture_id"
        private const val ExtraReply = "reply"

        internal fun exportOriginalIntent(
            context: Context,
            captureId: String,
            action: ExportAction,
            reply: ResultReceiver,
        ): Intent = Intent(context, TransferReceiverService::class.java)
                .setAction(ActionExportOriginal)
                .putExtra(ExtraShare, action == ExportAction.SaveAndShare)
                .putExtra(ExtraCaptureId, captureId)
                .putExtra(ExtraReply, reply)

        fun startIntent(context: Context): Intent {
            return Intent(context, TransferReceiverService::class.java).setAction(ActionStart)
        }

        fun stopIntent(context: Context): Intent {
            return Intent(context, TransferReceiverService::class.java).setAction(ActionStop)
        }

        fun refreshCatalogIntent(context: Context): Intent {
            return Intent(context, TransferReceiverService::class.java)
                .setAction(ActionRefreshCatalog)
        }

        fun importSelectedIntent(
            context: Context,
            captureIds: List<String>,
        ): Intent {
            return Intent(context, TransferReceiverService::class.java)
                .setAction(ActionImportSelected)
                .putExtra(ExtraCaptureIds, captureIds.toTypedArray())
        }
    }
}
