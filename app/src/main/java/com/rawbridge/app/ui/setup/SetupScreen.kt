package com.rawbridge.app

import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
internal fun SetupScreen(
    uiState: RawBridgeUiState,
    onThemeModeChanged: (ThemeMode) -> Unit,
    onDirectoryChanged: (String) -> Unit,
    onAutoDateFolderChanged: (Boolean) -> Unit,
    onSplitStorageChanged: (Boolean) -> Unit,
    onClearPreviewCacheOnDisconnectChanged: (Boolean) -> Unit,
    onRefreshPreviewCacheSize: suspend () -> Unit,
    onClearPreviewCache: () -> Unit,
    onSave: () -> Unit,
    onTestConnection: () -> Unit,
    onRefreshCatalog: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenUsbDebugLogs: () -> Unit,
    onClearUsbDebugLogs: () -> Unit,
    onBackHome: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val connectedDevice = uiState.config.connectedDeviceName ?: "\u672a\u68c0\u6d4b\u5230\u8bbe\u5907"
    val showUsbDebugEntry = context.isDebuggableApp()

    if (uiState.setupDestination == SetupDestination.About) {
        SetupAboutScreen(
            versionLabel = appVersionLabel(context),
            deviceModel = deviceModelLabel(),
            githubUrl = RawBridgeGithubUrl,
            onOpenGithub = { openExternalLink(context, RawBridgeGithubUrl) },
        )
        return
    }

    if (uiState.setupDestination == SetupDestination.UsbDebugLogs) {
        UsbDebugLogsScreen(
            logs = uiState.usbDebugLogs,
            onRefreshCatalog = onRefreshCatalog,
            onClearLogs = onClearUsbDebugLogs,
        )
        return
    }

    LaunchedEffect(uiState.serviceState, uiState.clearingPreviewCache) {
        if (!uiState.clearingPreviewCache) onRefreshPreviewCacheSize()
    }

    ScrollScreen {
        Text(
            text = "\u8fde\u63a5\u8bbe\u7f6e",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )

        SurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "\u5f53\u524d\u72b6\u6001",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    ServiceStateChip(serviceState = uiState.serviceState)
                }
                ValueRow(
                    label = "\u8bbe\u5907",
                    value = connectedDevice,
                    icon = Icons.Outlined.Lan,
                )
                ValueRow(
                    label = "传输协议",
                    value = "USB MTP",
                    icon = Icons.Outlined.CheckCircleOutline,
                )
                ValueRow(
                    label = "\u5bfc\u51fa\u76ee\u5f55",
                    value = uiState.exportRoot,
                    icon = Icons.Outlined.FolderOpen,
                )
                OutlinedButton(
                    onClick = { scope.launch { openExportFolder(context, uiState.exportRoot) } },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("打开文件夹")
                }
            }
        }

        SurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Text(
                    text = "\u8fde\u63a5\u4e0e\u5b58\u50a8",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = uiState.config.saveDirectory,
                    onValueChange = onDirectoryChanged,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("\u4fdd\u5b58\u76ee\u5f55") },
                    singleLine = true,
                )
                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider()
                ToggleRow(
                    title = "\u6309\u65e5\u671f\u5efa\u76ee\u5f55",
                    checked = uiState.config.autoCreateDateFolder,
                    onCheckedChange = onAutoDateFolderChanged,
                )
                HorizontalDivider()
                ToggleRow(
                    title = "RAW / JPEG \u5206\u5f00\u4fdd\u5b58",
                    checked = uiState.config.splitRawAndJpeg,
                    onCheckedChange = onSplitStorageChanged,
                )
                HorizontalDivider()
                ToggleRow(
                    title = "\u65ad\u5f00\u540e\u6e05\u7406\u7f29\u7565\u56fe\u7f13\u5b58",
                    checked = uiState.config.clearPreviewCacheOnDisconnect,
                    onCheckedChange = onClearPreviewCacheOnDisconnectChanged,
                )
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        val size = uiState.previewCacheBytes?.let { Formatter.formatShortFileSize(context, it) }
                        Text(
                            text = if (size == null) "缩略图缓存" else "缩略图缓存 · $size",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = if (uiState.clearingPreviewCache) "等待相机读写完成后清除" else "保留原片和导出记录",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    OutlinedButton(
                        enabled = !uiState.clearingPreviewCache,
                        onClick = onClearPreviewCache,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Text(if (uiState.clearingPreviewCache) "正在清除…" else "清除本机缓存")
                    }
                }
            }
        }

        SurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Text(
                    text = "显示主题",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = uiState.themeMode == mode,
                            onClick = { onThemeModeChanged(mode) },
                            label = {
                                Box(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }

        SurfaceCard {
            Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                Text(
                    text = "更多",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(6.dp))
                SettingsActionRow(
                    title = "关于",
                    icon = Icons.Outlined.Info,
                    onClick = onOpenAbout,
                )
                HorizontalDivider()
                SettingsActionRow(
                    title = "使用文档",
                    icon = Icons.AutoMirrored.Outlined.MenuBook,
                    onClick = { openExternalLink(context, RawBridgeDocsUrl) },
                    trailingIcon = Icons.AutoMirrored.Outlined.OpenInNew,
                )
                HorizontalDivider()
                SettingsActionRow(
                    title = "分享",
                    icon = Icons.Outlined.Share,
                    onClick = { sharePlainText(context, RawBridgeShareText) },
                )
            }
        }

        if (showUsbDebugEntry) {
            SurfaceCard {
                SettingsActionRow(
                    title = "USB 调试日志",
                    icon = Icons.Outlined.Security,
                    supportingText = "查看相机枚举返回值",
                    onClick = onOpenUsbDebugLogs,
                )
            }
        }

        ConnectionCheckBanner(state = uiState.connectionCheckState)

        Button(
            onClick = onSave,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 12.dp),
        ) {
            Text("\u4fdd\u5b58")
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FilledTonalButton(
                onClick = onTestConnection,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 11.dp),
            ) {
                Text("\u68c0\u6d4b\u8fde\u63a5")
            }
            OutlinedButton(
                onClick = onRefreshCatalog,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(vertical = 11.dp),
            ) {
                Text("\u91cd\u65b0\u626b\u63cf")
            }
        }

        OutlinedButton(
            onClick = onBackHome,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 13.dp),
        ) {
            Text("\u8fd4\u56de\u4e3b\u9875")
        }

        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    icon: ImageVector,
    onClick: () -> Unit,
    supportingText: String? = null,
    trailingIcon: ImageVector? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            modifier = Modifier.size(32.dp),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.primary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (!supportingText.isNullOrBlank()) {
                Text(
                    text = supportingText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailingIcon?.let { trailing ->
            Icon(
                imageVector = trailing,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    body: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            if (!body.isNullOrBlank()) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
