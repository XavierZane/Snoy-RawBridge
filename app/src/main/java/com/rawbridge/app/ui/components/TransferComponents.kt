package com.rawbridge.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@Composable
private fun ActiveTransferContent(transfer: ActiveTransfer) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = transfer.currentFileName,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                LinearProgressIndicator(
                    progress = { transfer.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "${(transfer.progress * 100f).toInt()}% / ${transfer.receivedCount}/${transfer.targetCount} \u5f20",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "\u8fdb\u5ea6",
                value = "${transfer.receivedCount}/${transfer.targetCount}",
                icon = Icons.Outlined.Sync,
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "\u6210\u529f",
                value = transfer.successCount.toString(),
                icon = Icons.Outlined.CheckCircleOutline,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "\u5931\u8d25",
                value = transfer.failedCount.toString(),
                icon = Icons.Outlined.ErrorOutline,
            )
            MetricCard(
                modifier = Modifier.weight(1f),
                label = "\u603b\u5927\u5c0f",
                value = transfer.totalSizeLabel,
                icon = Icons.Outlined.PhotoLibrary,
            )
        }

        Text(
            text = "\u961f\u5217\u660e\u7ec6",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )

        transfer.batchItems.forEach { item ->
            QueueRow(item = item)
        }
    }
}

@Composable
internal fun ConnectionCheckBanner(state: ConnectionCheckState) {
    when (state) {
        ConnectionCheckState.Idle -> Unit
        ConnectionCheckState.Checking -> SurfaceCard {
            ValueRow(label = "\u68c0\u6d4b", value = "\u6b63\u5728\u6267\u884c USB \u8fde\u63a5\u68c0\u67e5...", icon = Icons.Outlined.Sync)
        }
        is ConnectionCheckState.Result -> {
            val container = if (state.success) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.errorContainer
            }
            val content = if (state.success) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onErrorContainer
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = container,
                contentColor = content,
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (state.success) Icons.Outlined.CheckCircleOutline else Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

@Composable
private fun QueueRow(item: TransferBatchItem) {
    val markerColor = when (item.status) {
        TransferItemStatus.Idle -> MaterialTheme.colorScheme.outline
        TransferItemStatus.Pending -> MaterialTheme.colorScheme.outline
        TransferItemStatus.Receiving -> MaterialTheme.colorScheme.primary
        TransferItemStatus.Success -> MaterialTheme.colorScheme.primary
        TransferItemStatus.Failed -> MaterialTheme.colorScheme.error
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(markerColor),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = item.fileName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "${item.fileType.label} / ${item.sizeLabel} / ${item.status.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
