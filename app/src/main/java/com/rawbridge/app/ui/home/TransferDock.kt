package com.rawbridge.app

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
internal fun HomeTransferDock(
    modifier: Modifier = Modifier,
    uiState: RawBridgeUiState,
    onReviewSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onRunTransfer: () -> Unit,
    onStopTransfer: () -> Unit,
) {
    if (!uiState.isMultiSelectMode && uiState.activeTransfer == null) return

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.08f),
        ),
    ) {
        if (uiState.activeTransfer != null) {
            ActiveTransferDock(
                transfer = uiState.activeTransfer,
                onStopTransfer = onStopTransfer,
            )
        } else {
            SelectionTransferDock(
                uiState = uiState,
                onReviewSelection = onReviewSelection,
                onClearSelection = onClearSelection,
                onRunTransfer = onRunTransfer,
            )
        }
    }
}

@Composable
private fun SelectionTransferDock(
    uiState: RawBridgeUiState,
    onReviewSelection: () -> Unit,
    onClearSelection: () -> Unit,
    onRunTransfer: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (uiState.shouldShowSelectedFilter) {
                        FilterChip(
                            selected = uiState.captureFilter == CapturePickerFilter.Selected,
                            onClick = onReviewSelection,
                            label = { Text("已选 ${uiState.selectedCaptureCount} 张") },
                        )
                        Spacer(Modifier.weight(1f))
                    } else {
                        Text(
                            text = "未选择图片",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    if (uiState.hasSelectedCaptures) {
                        TextButton(
                            onClick = onClearSelection,
                            contentPadding = PaddingValues(0.dp),
                        ) {
                            Text("\u6e05\u7a7a")
                        }
                    }
                }
                Text(
                    text = if (uiState.hasSelectedCaptures) {
                        "\u9884\u8ba1\u5bfc\u51fa ${uiState.selectedPayloadLabel}"
                    } else if (uiState.isConfigured) {
                        "\u9009\u62e9\u56fe\u7247\u540e\u53ef\u5f00\u59cb\u5bfc\u51fa"
                    } else {
                        "\u8bf7\u5148\u5b8c\u6210\u6709\u7ebf\u914d\u7f6e"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            MiniPill(
                text = if (uiState.isConfigured) "\u5df2\u914d\u7f6e" else "\u5f85\u914d\u7f6e",
                containerColor = if (uiState.isConfigured) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.errorContainer
                },
                contentColor = if (uiState.isConfigured) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onErrorContainer
                },
            )
        }

        Button(
            onClick = onRunTransfer,
            enabled = uiState.hasSelectedCaptures,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 11.dp),
        ) {
            Text("\u5bfc\u51fa\u6240\u9009")
        }
    }
}

@Composable
private fun ActiveTransferDock(
    transfer: ActiveTransfer,
    onStopTransfer: () -> Unit,
) {
    Column(
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "\u6b63\u5728\u5bfc\u51fa ${transfer.receivedCount}/${transfer.targetCount}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = transfer.currentFileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MiniPill(
                text = "${transfer.successCount} \u6210\u529f / ${transfer.failedCount} \u5931\u8d25",
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }

        LinearProgressIndicator(
            progress = { transfer.progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp)),
        )

        Text(
            text = "${(transfer.progress * 100f).toInt()}% / \u603b\u5927\u5c0f ${transfer.totalSizeLabel}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Button(
            onClick = onStopTransfer,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
            contentPadding = PaddingValues(vertical = 11.dp),
        ) {
            Icon(Icons.Outlined.Stop, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("\u505c\u6b62\u5bfc\u51fa")
        }
    }
}
