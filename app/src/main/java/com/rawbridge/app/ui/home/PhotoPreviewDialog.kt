package com.rawbridge.app

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage

@Composable
internal fun PhotoPreviewDialog(capture: CapturePreviewItem, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val uri = capture.thumbnailUri
        var viewport by remember { mutableStateOf(IntSize.Zero) }
        var imageSize by remember(uri) { mutableStateOf(Size.Zero) }
        var failed by remember(uri) { mutableStateOf(false) }
        var scale by remember(uri, viewport) { mutableFloatStateOf(1f) }
        var offset by remember(uri, viewport) { mutableStateOf(Offset.Zero) }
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

        Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding(), contentAlignment = Alignment.Center) {
            if (failed || (uri == null && capture.shotNote == "无预览")) {
                Text("暂无可用缩略图", color = Color.White)
            } else if (uri == null) {
                CircularProgressIndicator(color = Color.White)
            } else {
                Box(
                    Modifier.fillMaxSize().onSizeChanged { viewport = it }
                        .pointerInput(uri, viewport) { detectTapGestures(onDoubleTap = ::toggleZoom) }
                        .pointerInput(uri, viewport) {
                            detectTransformGestures { anchor, pan, zoom, _ -> transform(anchor, pan, zoom) }
                        },
                ) {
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
                if (imageSize != Size.Zero) {
                    IconButton(onClick = { toggleZoom(center) }) {
                        if (scale > 1f) Icon(Icons.Outlined.ZoomOut, "还原大小", tint = Color.White)
                        else Icon(Icons.Outlined.ZoomIn, "放大缩略图", tint = Color.White)
                    }
                }
            }
        }
    }
}
