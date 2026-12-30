package com.rawbridge.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
private fun HomeStatusCard(
    uiState: RawBridgeUiState,
    onStartReceiver: () -> Unit,
    onStopReceiver: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    SurfaceCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = when {
                            uiState.activeTransfer != null -> "\u5bfc\u5165\u8fdb\u884c\u4e2d"
                            uiState.serviceState == ReceiverServiceState.Ready -> "\u5df2\u8fde\u63a5\u76f8\u673a"
                            uiState.isConfigured -> "\u7b49\u5f85\u8fde\u63a5\u76f8\u673a"
                            else -> "\u5c1a\u672a\u5b8c\u6210\u914d\u7f6e"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = when {
                            uiState.activeTransfer != null -> "\u5f53\u524d\u6b63\u5728\u4ece\u76f8\u673a\u5bfc\u5165\u539f\u56fe\uff0c\u53ef\u5728\u5e95\u90e8\u67e5\u770b\u8fdb\u5ea6\u3002"
                            uiState.serviceState == ReceiverServiceState.Ready -> "\u5df2\u8fde\u63a5\uff0c\u53ef\u6d4f\u89c8\u76f8\u673a\u4e2d\u7684 RAW / JPEG \u7f29\u7565\u56fe\u5e76\u6309\u9700\u5bfc\u5165\u3002"
                            uiState.isConfigured -> "\u914d\u7f6e\u5df2\u4fdd\u5b58\uff0c\u8fde\u63a5\u76f8\u673a\u540e\u4f1a\u81ea\u52a8\u8fdb\u5165\u53ef\u6d4f\u89c8\u72b6\u6001\u3002"
                            else -> "\u524d\u5f80 USB \u914d\u7f6e\u9875\u5b8c\u6210\u9996\u6b21\u8fde\u63a5\u8bbe\u7f6e\u3002"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                ServiceStateChip(serviceState = uiState.serviceState)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricCard(
                    modifier = Modifier.weight(1f),
                    label = "\u8bbe\u5907",
                    value = uiState.config.connectedDeviceName ?: "\u672a\u68c0\u6d4b\u5230",
                    icon = Icons.Outlined.Lan,
                )
                MetricCard(
                    modifier = Modifier.weight(1f),
                    label = "\u5df2\u9009",
                    value = uiState.selectedCaptureCount.toString(),
                    icon = Icons.Outlined.PhotoLibrary,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when {
                    uiState.activeTransfer != null -> {
                        Button(onClick = onStopReceiver, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("\u505c\u6b62")
                        }
                        OutlinedButton(onClick = onOpenHistory, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.History, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("\u8bb0\u5f55")
                        }
                    }

                    !uiState.isConfigured -> {
                        Button(onClick = onOpenSetup, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Settings, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("\u53bb\u914d\u7f6e")
                        }
                        OutlinedButton(onClick = onOpenHistory, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.History, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("\u8bb0\u5f55")
                        }
                    }

                    uiState.serviceState == ReceiverServiceState.Ready -> {
                        Button(onClick = onStopReceiver, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Stop, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("\u505c\u6b62")
                        }
                        OutlinedButton(onClick = onOpenSetup, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Settings, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("\u914d\u7f6e")
                        }
                    }

                    else -> {
                        Button(onClick = onStartReceiver, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.PlayArrow, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("\u5f00\u59cb")
                        }
                        OutlinedButton(onClick = onOpenSetup, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Outlined.Settings, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("\u914d\u7f6e")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CaptureWorkspaceCard(
    uiState: RawBridgeUiState,
    onCaptureFilterSelected: (CapturePickerFilter) -> Unit,
    onFocusedCaptureChanged: (String) -> Unit,
    onCaptureSelectionToggled: (String) -> Unit,
    onSelectVisibleCaptures: () -> Unit,
    onClearSelection: () -> Unit,
    onRunTransfer: () -> Unit,
) {
    val focusedCapture = uiState.focusedCapture
    val transferLocked = uiState.activeTransfer != null

    SurfaceCard {
        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "\u76f8\u673a\u56fe\u5e93",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "RAW \u4e0e JPEG \u4ee5\u7f29\u7565\u56fe\u5f62\u5f0f\u6d4f\u89c8\uff0c\u539f\u6587\u4ef6\u4ec5\u5728\u5bfc\u5165\u65f6\u62c9\u53d6\u3002",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MiniPill(
                    text = "${uiState.selectedCaptureCount} \u5f20",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(CapturePickerFilter.entries) { filter ->
                    FilterChip(
                        selected = uiState.captureFilter == filter,
                        onClick = { onCaptureFilterSelected(filter) },
                        label = { Text(filter.label) },
                        enabled = !transferLocked,
                    )
                }
            }

            if (uiState.filteredCaptureLibrary.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(28.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "\u5f53\u524d\u7b5b\u9009\u4e0b\u65e0\u56fe\u7247",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = "\u53ef\u5207\u6362\u7b5b\u9009\u6761\u4ef6\uff0c\u6216\u5728\u914d\u7f6e\u9875\u91cd\u65b0\u626b\u63cf\u76f8\u673a\u3002",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(uiState.filteredCaptureLibrary, key = { it.id }) { capture ->
                        CaptureStripCard(
                            capture = capture,
                            focused = focusedCapture?.id == capture.id,
                            selected = capture.id in uiState.selectedCaptureIds,
                            enabled = !transferLocked,
                            onClick = { onFocusedCaptureChanged(capture.id) },
                        )
                    }
                }

                focusedCapture?.let { capture ->
                    FocusedCapturePanel(
                        capture = capture,
                        selected = capture.id in uiState.selectedCaptureIds,
                        transferLocked = transferLocked,
                        onToggleSelection = { onCaptureSelectionToggled(capture.id) },
                    )
                }
            }

            HorizontalDivider()

            SelectionSummaryBlock(
                uiState = uiState,
                transferLocked = transferLocked,
                onRunTransfer = onRunTransfer,
                onSelectVisibleCaptures = onSelectVisibleCaptures,
                onClearSelection = onClearSelection,
            )
        }
    }
}

@Composable
private fun CaptureStripCard(
    capture: CapturePreviewItem,
    focused: Boolean,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = when {
        focused -> MaterialTheme.colorScheme.primary
        selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.48f)
        else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
    }

    Surface(
        modifier = Modifier
            .width(156.dp)
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(128.dp)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(capture.previewBrush()),
            ) {
                CapturePreviewImage(capture = capture)

                MiniPill(
                    modifier = Modifier.padding(10.dp),
                    text = capture.fileType.label,
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                )

                capture.badgeText(selected)?.let { badgeText ->
                    MiniPill(
                        modifier = Modifier.align(Alignment.TopEnd),
                        text = badgeText,
                        containerColor = capture.badgeContainerColor(selected),
                        contentColor = capture.badgeContentColor(selected),
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = capture.shotTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                    Text(
                        text = capture.previewModeLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }

            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = capture.fileName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${capture.sizeLabel} ? ${capture.capturedAt.format(timeFormatter)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun FocusedCapturePanel(
    capture: CapturePreviewItem,
    selected: Boolean,
    transferLocked: Boolean,
    onToggleSelection: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(224.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(capture.previewBrush()),
            ) {
                CapturePreviewImage(capture = capture)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    MiniPill(
                        text = capture.fileType.label,
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )
                    capture.badgeText(selected)?.let { badgeText ->
                        MiniPill(
                            text = badgeText,
                            containerColor = capture.badgeContainerColor(selected),
                            contentColor = capture.badgeContentColor(selected),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = capture.shotTitle,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                    Text(
                        text = capture.shotNote,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.92f),
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = capture.fileName,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "${capture.fileType.label} ? ${capture.sizeLabel} ? ${capture.capturedAt.format(fullFormatter)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    MiniPill(
                        text = capture.previewModeLabel,
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
                item {
                    MiniPill(
                        text = capture.lensLabel,
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                item {
                    MiniPill(
                        text = "\u5b58\u50a8 ${capture.storageHint}",
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            OutlinedButton(
                onClick = onToggleSelection,
                enabled = !transferLocked,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (selected) "\u53d6\u6d88\u9009\u4e2d" else "\u9009\u4e2d\u5f53\u524d")
            }
        }
    }
}

@Composable
private fun SelectionSummaryBlock(
    uiState: RawBridgeUiState,
    transferLocked: Boolean,
    onRunTransfer: () -> Unit,
    onSelectVisibleCaptures: () -> Unit,
    onClearSelection: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
            text = "\u5df2\u9009\u6982\u89c8",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "\u5df2\u9009\u6570",
                value = uiState.selectedCaptureCount.toString(),
                icon = Icons.Outlined.CheckCircleOutline,
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "\u9884\u4f30\u5927\u5c0f",
                value = uiState.selectedPayloadLabel,
                icon = Icons.Outlined.PhotoLibrary,
            )
        }

        if (uiState.selectedCaptures.isEmpty()) {
            Text(
                text = "\u9009\u4e2d\u9700\u8981\u5bfc\u5165\u7684 RAW \u6216 JPEG\uff0c\u4e0b\u65b9\u4f1a\u6309\u5b9e\u9645\u9009\u4e2d\u5217\u51fa\u3002",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            uiState.selectedCaptures.take(3).forEach { capture ->
                ValueRow(
                    label = capture.fileName,
                    value = "${capture.fileType.label} / ${capture.sizeLabel} / ${capture.previewModeLabel}",
                    icon = Icons.Outlined.PhotoLibrary,
                )
            }
            if (uiState.selectedCaptureCount > 3) {
                Text(
                    text = "\u53e6\u6709 ${uiState.selectedCaptureCount - 3} \u5f20\u56fe\u7247\u5df2\u9009\u4e2d",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Button(
                onClick = onRunTransfer,
                enabled = !transferLocked && uiState.selectedCaptureCount > 0,
                modifier = Modifier.weight(1f),
            ) {
                Text(if (uiState.isConfigured) "\u5f00\u59cb\u5bfc\u5165" else "\u5148\u53bb\u914d\u7f6e")
            }
            OutlinedButton(
                onClick = onClearSelection,
                enabled = !transferLocked && uiState.selectedCaptureCount > 0,
                modifier = Modifier.weight(1f),
            ) {
                Text("\u6e05\u7a7a\u5df2\u9009")
            }
        }

        OutlinedButton(
            onClick = onSelectVisibleCaptures,
            enabled = !transferLocked && uiState.filteredCaptureLibrary.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("\u5168\u9009\u5f53\u524d")
        }

        Text(
            text = when {
                transferLocked -> "\u5bfc\u5165\u8fdb\u884c\u4e2d\uff0c\u6682\u65f6\u65e0\u6cd5\u66f4\u6539\u9009\u62e9\u3002"
                !uiState.isConfigured -> "\u8bf7\u5148\u5b8c\u6210 USB \u914d\u7f6e\uff0c\u7136\u540e\u518d\u5f00\u59cb\u5bfc\u5165\u3002"
                uiState.serviceState == ReceiverServiceState.Stopped -> "\u8bf7\u5148\u8fde\u63a5\u76f8\u673a\u5e76\u8fdb\u5165\u53ef\u6d4f\u89c8\u72b6\u6001\u3002"
                else -> "\u53ef\u76f4\u63a5\u4ece\u5df2\u9009\u5217\u8868\u53d1\u8d77\u539f\u56fe\u5bfc\u5165\u3002"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SavePolicyCard(config: ConnectionConfig) {
    SurfaceCard {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = "\u4fdd\u5b58\u7b56\u7565",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            ValueRow(label = "\u5b58\u50a8\u76ee\u5f55", value = config.saveDirectory, icon = Icons.Outlined.FolderOpen)
            ValueRow(
                label = "\u65e5\u671f\u5f52\u6863",
                value = if (config.autoCreateDateFolder) "\u5f00\u542f" else "\u5173\u95ed",
                icon = Icons.Outlined.Tune,
            )
            ValueRow(
                label = "RAW / JPEG \u5206\u5f00",
                value = if (config.splitRawAndJpeg) "\u5206\u76ee\u5f55" else "\u540c\u76ee\u5f55",
                icon = Icons.Outlined.PhotoLibrary,
            )
        }
    }
}

@Composable
private fun RecentSessionCard(
    session: TransferSessionSummary,
    onOpenHistory: () -> Unit,
) {
    SurfaceCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "\u6700\u8fd1\u4f1a\u8bdd",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "\u5b8c\u6210\u4e8e ${session.finishedAt.format(timeFormatter)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onOpenHistory) {
                    Text("\u8bb0\u5f55")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricCard(
                    modifier = Modifier.weight(1f),
                    label = "\u6210\u529f",
                    value = session.successCount.toString(),
                    icon = Icons.Outlined.CheckCircleOutline,
                )
                MetricCard(
                    modifier = Modifier.weight(1f),
                    label = "\u5931\u8d25",
                    value = session.failedCount.toString(),
                    icon = Icons.Outlined.ErrorOutline,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MetricCard(
                    modifier = Modifier.weight(1f),
                    label = "\u603b\u5927\u5c0f",
                    value = session.totalSizeLabel,
                    icon = Icons.Outlined.PhotoLibrary,
                )
                MetricCard(
                    modifier = Modifier.weight(1f),
                    label = "\u76ee\u6807\u76ee\u5f55",
                    value = session.destinationLabel,
                    icon = Icons.Outlined.FolderOpen,
                )
            }
        }
    }
}
