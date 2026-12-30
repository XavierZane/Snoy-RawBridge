package com.rawbridge.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
internal fun ScrollScreen(content: @Composable ColumnScope.() -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .widthIn(max = 820.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 18.dp + 78.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
internal fun SectionHeader(title: String, subtitle: String? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun SurfaceCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.1f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}

@Composable
internal fun MetricCard(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    icon: ImageVector,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun ServiceStateChip(serviceState: ReceiverServiceState) {
    Surface(
        shape = CircleShape,
        color = serviceState.containerColor(),
        contentColor = serviceState.contentColor(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(serviceState.contentColor()),
            )
            Text(
                text = serviceState.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
internal fun ResultChip(status: TransferResultStatus) {
    val container = if (status == TransferResultStatus.Success) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val content = if (status == TransferResultStatus.Success) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    Surface(
        shape = CircleShape,
        color = container,
        contentColor = content,
    ) {
        Text(
            text = status.label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun MiniPill(
    text: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
internal fun ValueRow(
    label: String,
    value: String,
    icon: ImageVector,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top,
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
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SelectionContainer {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

@Composable
internal fun CapturePreviewImage(capture: CapturePreviewItem) {
    val model = capture.thumbnailUri ?: capture.contentUri
    if (model != null) {
        AsyncImage(
            model = model,
            contentDescription = capture.fileName,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop,
        )
    }
}

@Composable
private fun StepRow(
    step: String,
    title: String,
    body: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            modifier = Modifier.size(28.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = step,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
internal fun ReceiverServiceState.containerColor(): Color {
    return when (this) {
        ReceiverServiceState.Stopped -> MaterialTheme.colorScheme.surfaceVariant
        ReceiverServiceState.Ready -> MaterialTheme.colorScheme.primaryContainer
        ReceiverServiceState.Receiving -> MaterialTheme.colorScheme.secondaryContainer
    }
}

@Composable
internal fun ReceiverServiceState.contentColor(): Color {
    return when (this) {
        ReceiverServiceState.Stopped -> MaterialTheme.colorScheme.onSurfaceVariant
        ReceiverServiceState.Ready -> MaterialTheme.colorScheme.onPrimaryContainer
        ReceiverServiceState.Receiving -> MaterialTheme.colorScheme.onSecondaryContainer
    }
}

@Composable
internal fun CapturePreviewItem.previewBrush(): Brush {
    val colors = MaterialTheme.colorScheme
    return when (previewMood) {
        CapturePreviewMood.WarmGlass -> Brush.linearGradient(
            listOf(
                colors.tertiary.copy(alpha = 0.78f),
                colors.primary.copy(alpha = 0.48f),
                colors.secondaryContainer.copy(alpha = 0.82f),
            ),
        )

        CapturePreviewMood.CoolSky -> Brush.linearGradient(
            listOf(
                colors.primary.copy(alpha = 0.88f),
                colors.secondary.copy(alpha = 0.58f),
                colors.surfaceTint.copy(alpha = 0.26f),
            ),
        )

        CapturePreviewMood.DeepSlate -> Brush.linearGradient(
            listOf(
                colors.secondaryContainer.copy(alpha = 0.92f),
                colors.primary.copy(alpha = 0.52f),
                colors.surfaceTint.copy(alpha = 0.18f),
            ),
        )

        CapturePreviewMood.SunsetRail -> Brush.linearGradient(
            listOf(
                colors.tertiaryContainer.copy(alpha = 0.96f),
                colors.primary.copy(alpha = 0.40f),
                colors.secondary.copy(alpha = 0.34f),
            ),
        )

        CapturePreviewMood.CityNight -> Brush.linearGradient(
            listOf(
                colors.primary.copy(alpha = 0.94f),
                colors.tertiary.copy(alpha = 0.52f),
                colors.secondary.copy(alpha = 0.36f),
            ),
        )

        CapturePreviewMood.FreshLeaf -> Brush.linearGradient(
            listOf(
                colors.secondaryContainer.copy(alpha = 0.98f),
                colors.tertiaryContainer.copy(alpha = 0.92f),
                colors.primary.copy(alpha = 0.24f),
            ),
        )
    }
}

@Composable
internal fun CapturePreviewItem.badgeContainerColor(selected: Boolean): Color {
    return when {
        transferState == TransferItemStatus.Success -> MaterialTheme.colorScheme.primaryContainer
        transferState == TransferItemStatus.Failed -> MaterialTheme.colorScheme.errorContainer
        transferState == TransferItemStatus.Pending || transferState == TransferItemStatus.Receiving -> MaterialTheme.colorScheme.surface
        selected -> MaterialTheme.colorScheme.secondaryContainer
        else -> MaterialTheme.colorScheme.surface
    }
}

@Composable
internal fun CapturePreviewItem.badgeContentColor(selected: Boolean): Color {
    return when {
        transferState == TransferItemStatus.Success -> MaterialTheme.colorScheme.onPrimaryContainer
        transferState == TransferItemStatus.Failed -> MaterialTheme.colorScheme.onErrorContainer
        transferState == TransferItemStatus.Pending || transferState == TransferItemStatus.Receiving -> MaterialTheme.colorScheme.onSurface
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
}
