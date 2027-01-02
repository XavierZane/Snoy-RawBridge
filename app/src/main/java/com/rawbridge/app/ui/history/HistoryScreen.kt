package com.rawbridge.app

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rawbridge.backend.history.ExportAction

@Composable
internal fun HistoryScreen(
    uiState: RawBridgeUiState,
    onFilterSelected: (HistoryFilter) -> Unit,
    onRecordExpanded: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    val filteredRecords = uiState.filteredHistory

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 820.dp)
                .fillMaxWidth(),
            contentPadding = PaddingValues(
                start = 16.dp,
                top = 12.dp,
                end = 16.dp,
                bottom = 18.dp + 78.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionHeader(title = "\u5bfc\u51fa\u8bb0\u5f55")
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(HistoryFilter.entries) { filter ->
                        FilterChip(
                            selected = uiState.historyFilter == filter,
                            onClick = { onFilterSelected(filter) },
                            label = {
                                Text(
                                    text = filter.label,
                                    style = MaterialTheme.typography.labelLarge,
                                )
                            },
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        label = "\u8bb0\u5f55\u603b\u6570",
                        value = filteredRecords.size.toString(),
                        icon = Icons.Outlined.History,
                    )
                    MetricCard(
                        modifier = Modifier.weight(1f),
                        label = "\u5931\u8d25\u6570",
                        value = filteredRecords.count { it.status == TransferResultStatus.Failed }.toString(),
                        icon = Icons.Outlined.ErrorOutline,
                    )
                }
            }

            if (filteredRecords.isEmpty()) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = if (uiState.historyRecords.isEmpty()) "暂无导出记录" else "没有符合筛选条件的记录",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            } else {
                items(filteredRecords, key = { it.id }) { record ->
                    HistoryRecordCard(
                        record = record,
                        expanded = uiState.expandedRecordId == record.id,
                        onClick = { onRecordExpanded(record.id) },
                    )
                }
            }

            item {
                OutlinedButton(
                    onClick = onClearHistory,
                    enabled = uiState.activeTransfer == null && filteredRecords.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("清空全部记录")
                }
            }
        }
    }
}

@Composable
private fun HistoryRecordCard(
    record: TransferHistoryRecord,
    expanded: Boolean,
    onClick: () -> Unit,
) {
    val action = when (record.action) {
        ExportAction.Export -> "导出"
        ExportAction.Save -> "保存"
        ExportAction.SaveAndShare -> "保存并分享"
    }
    SurfaceCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .animateContentSize(),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = record.fileName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "$action · ${record.fileType.label} · ${record.sizeLabel} · ${record.transferredAt.format(fullFormatter)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (!expanded) {
                        Text(
                            text = record.savedPath.ifBlank { record.message ?: "未保存" },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                ResultChip(status = record.status)
            }

            if (expanded) {
                HorizontalDivider()
                if (record.savedPath.isNotBlank()) {
                    ValueRow(label = "保存路径", value = record.savedPath, icon = Icons.Outlined.FolderOpen)
                }
                if (record.action == ExportAction.SaveAndShare && record.status == TransferResultStatus.Success) {
                    Text(
                        "原片已保存到手机。发送结果请在接收应用中查看。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                record.message?.let {
                    ValueRow(label = "失败原因", value = it, icon = Icons.Outlined.ErrorOutline)
                }
            }
        }
    }
}
