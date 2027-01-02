package com.rawbridge.app

import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.withResumed
import coil.compose.AsyncImage
import com.rawbridge.backend.history.ExportAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun PhotoPreviewDialog(
    photos: List<CapturePreviewItem>,
    initialPage: Int,
    exports: Map<String, PhotoExport>,
    onPageChanged: (String) -> Unit,
    onExport: (String, ExportAction) -> Unit,
    onShareHandled: () -> Unit,
    onClearExport: (String) -> Unit,
    onClose: () -> Unit,
) {
    val pager = rememberPagerState(initialPage = initialPage) { photos.size }
    val index = pager.settledPage.coerceIn(photos.indices)
    val capture = photos[index]
    val export = exports[capture.id]
    LaunchedEffect(capture.id) { onPageChanged(capture.id) }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
            HorizontalPager(
                state = pager,
                key = { photos[it].id },
                beyondViewportPageCount = 1,
                userScrollEnabled = export?.busy != true,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                PreviewPage(
                    capture = photos[page],
                    position = "${page + 1} / ${photos.size}",
                    onClose = onClose,
                )
            }
            OriginalActions(
                capture = capture,
                export = export,
                enabled = !pager.isScrollInProgress,
                onExport = { action -> onExport(capture.id, action) },
                onShareHandled = onShareHandled,
                onClearExport = { onClearExport(capture.id) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}

@Composable
private fun PreviewPage(
    capture: CapturePreviewItem,
    position: String,
    onClose: () -> Unit,
) {
    val close by rememberUpdatedState(onClose)
    val uri = capture.thumbnailUri
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var imageSize by remember(uri) { mutableStateOf(Size.Zero) }
    var failed by remember(uri) { mutableStateOf(false) }
    // Insets can settle after the first zoom gesture. Keep the zoom for this photo.
    var scale by remember(uri) { mutableFloatStateOf(1f) }
    var offset by remember(uri) { mutableStateOf(Offset.Zero) }
    val center = Offset(viewport.width / 2f, viewport.height / 2f)

    fun transform(anchor: Offset, pan: Offset, factor: Float) {
        if (imageSize == Size.Zero) return
        val next = (scale * factor).coerceIn(1f, 5f)
        val focus = anchor - center
        val moved = focus + (offset - focus) * (next / scale) + pan
        val fit = minOf(viewport.width / imageSize.width, viewport.height / imageSize.height)
        val dx = (imageSize.width * fit * next / 2 - center.x).coerceAtLeast(0f)
        val dy = (imageSize.height * fit * next / 2 - center.y).coerceAtLeast(0f)
        offset = Offset(moved.x.coerceIn(-dx, dx), moved.y.coerceIn(-dy, dy))
        scale = next
    }
    fun toggleZoom(point: Offset) = transform(point, Offset.Zero, if (scale > 1f) 1f / scale else 2.5f)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier.fillMaxSize().padding(top = 56.dp, bottom = 72.dp)
                .onSizeChanged { viewport = it; offset = Offset.Zero }
                .pointerInput(capture.id, uri, viewport) {
                    detectTapGestures(onDoubleTap = ::toggleZoom, onTap = { close() })
                }
                .pointerInput(capture.id, uri, viewport) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var transforming = false
                        do {
                            val event = awaitPointerEvent()
                            val multi = event.changes.size > 1
                            val delta = event.changes.first().position - down.position
                            // Leave horizontal drags to the pager until a pinch or zoomed pan takes over.
                            if (multi || (scale > 1f && delta.getDistance() > viewConfiguration.touchSlop)) {
                                transforming = true
                            }
                            if (transforming) {
                                if (event.changes.any { it.pressed && it.previousPressed }) {
                                    transform(event.calculateCentroid(false), event.calculatePan(), event.calculateZoom())
                                }
                                event.changes.forEach { it.consume() }
                            } else if (delta.getDistance() > viewConfiguration.touchSlop) {
                                // A drag at either end of the gallery must not become a tap to close.
                                awaitPointerEvent(PointerEventPass.Final).changes.forEach { it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            if (failed || (uri == null && capture.shotNote == "无预览")) {
                Text("暂无可用缩略图", color = Color.White)
            } else if (uri == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                AsyncImage(
                    model = uri,
                    contentDescription = capture.fileName,
                    contentScale = ContentScale.Fit,
                    onSuccess = { imageSize = it.painter.intrinsicSize },
                    onError = { failed = true },
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
                )
            }
        }
        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f)).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "关闭预览", tint = Color.White) }
            Text(
                capture.fileName, Modifier.weight(1f).padding(horizontal = 8.dp), color = Color.White,
                style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(position, color = Color.LightGray, style = MaterialTheme.typography.labelMedium)
            if (imageSize != Size.Zero) {
                IconButton(onClick = { toggleZoom(center) }) {
                    if (scale > 1f) Icon(Icons.Outlined.ZoomOut, "还原大小", tint = Color.White)
                    else Icon(Icons.Outlined.ZoomIn, "放大缩略图", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun OriginalActions(
    capture: CapturePreviewItem,
    export: PhotoExport?,
    enabled: Boolean,
    onExport: (ExportAction) -> Unit,
    onShareHandled: () -> Unit,
    onClearExport: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var message by remember(capture.id) { mutableStateOf<String?>(null) }
    val saved = export?.saved
    val pending = saved?.takeIf { export.sharePending }
    val busy = export?.saving == true || pending != null

    LaunchedEffect(pending) {
        val uri = pending?.contentUri?.let(Uri::parse) ?: return@LaunchedEffect
        val readable = withContext(Dispatchers.IO) {
            uri.scheme == "content" && runCatching {
                context.contentResolver.openFileDescriptor(uri, "r")?.use { it.statSize != 0L } == true
            }.getOrDefault(false)
        }
        lifecycle.withResumed {
            if (!readable) {
                onClearExport()
                message = "无法读取本地原片，请重新保存"
                return@withResumed
            }
            onShareHandled()
            val send = originalShareIntent(uri, capture.fileName)
            if (!context.launchChooser(send, "分享原片")) message = "原片已保存，未能打开分享面板"
        }
    }

    Column(
        modifier = modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        (export?.error ?: message)?.let { Text(it, color = Color.White, style = MaterialTheme.typography.bodySmall) }
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val padding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
            OutlinedButton(
                enabled = enabled && !busy && saved == null,
                onClick = {
                    message = null
                    onExport(ExportAction.Save)
                },
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.65f)),
                contentPadding = padding,
            ) {
                val saving = export?.saving == true && export.action == ExportAction.Save
                when {
                    saving -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                    saved != null -> Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = Color.White)
                    else -> Icon(Icons.Outlined.FileDownload, null, Modifier.size(18.dp), tint = Color.White)
                }
                Text(
                    when {
                        saving -> "保存中…"
                        saved != null -> "已保存"
                        else -> "保存"
                    },
                    modifier = Modifier.padding(start = 6.dp),
                    color = Color.White,
                )
            }
            Button(
                enabled = enabled && !busy,
                onClick = {
                    message = null
                    onExport(ExportAction.SaveAndShare)
                },
                contentPadding = padding,
            ) {
                val sharing = busy && (pending != null || export.action == ExportAction.SaveAndShare)
                if (sharing) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White)
                else Icon(Icons.Outlined.Share, null, modifier = Modifier.size(18.dp))
                Text(
                    when {
                        pending != null -> "打开分享…"
                        sharing -> "正在保存原片…"
                        saved != null -> "分享已保存的原片"
                        else -> "保存并分享原片"
                    },
                    modifier = Modifier.padding(start = 6.dp),
                    color = if (busy) Color.White else Color.Unspecified,
                )
            }
        }
    }
}
