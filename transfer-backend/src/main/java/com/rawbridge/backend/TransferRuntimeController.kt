package com.rawbridge.backend

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.ResultReceiver
import androidx.core.content.ContextCompat
import com.rawbridge.backend.history.ExportAction
import com.rawbridge.backend.runtime.TransferReceiverService
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine

data class ExportedOriginal(val contentUri: String, val sessionId: String)

interface TransferRuntimeController {
    fun startReceiver()
    fun stopReceiver()
    fun refreshCatalog()
    fun importSelected(captureIds: List<String>)
    suspend fun exportOriginal(captureId: String, action: ExportAction): ExportedOriginal
}

internal class AndroidTransferRuntimeController(
    private val appContext: Context,
) : TransferRuntimeController {
    override fun startReceiver() {
        ContextCompat.startForegroundService(
            appContext,
            TransferReceiverService.startIntent(appContext),
        )
    }

    override fun stopReceiver() {
        appContext.startService(TransferReceiverService.stopIntent(appContext))
    }

    override fun refreshCatalog() {
        appContext.startService(TransferReceiverService.refreshCatalogIntent(appContext))
    }

    override fun importSelected(captureIds: List<String>) {
        appContext.startService(
            TransferReceiverService.importSelectedIntent(appContext, captureIds),
        )
    }

    override suspend fun exportOriginal(
        captureId: String,
        action: ExportAction,
    ): ExportedOriginal = suspendCancellableCoroutine { pending ->
        // Each request gets its own reply, even when two camera files have the same name.
        val reply = object : ResultReceiver(null) {
            override fun onReceiveResult(resultCode: Int, resultData: Bundle?) {
                val uri = resultData?.getString(Intent.EXTRA_STREAM)
                val sessionId = resultData?.getString(TransferReceiverService.ExtraSessionId)
                if (resultCode == Activity.RESULT_OK && uri != null && sessionId != null) {
                    pending.resume(ExportedOriginal(uri, sessionId))
                } else {
                    pending.resumeWithException(
                        IllegalStateException(resultData?.getString(Intent.EXTRA_TEXT) ?: "原片保存失败"),
                    )
                }
            }
        }
        val intent = TransferReceiverService.exportOriginalIntent(appContext, captureId, action, reply)
        checkNotNull(appContext.startService(intent)) {
            "无法启动导出服务"
        }
    }
}
