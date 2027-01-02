package com.rawbridge.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rawbridge.backend.history.ExportAction
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

@Composable
internal fun HomeScreen(
    uiState: RawBridgeUiState,
    onRunTransfer: () -> Unit,
    onExportPhoto: (String, ExportAction) -> Unit,
    onShareHandled: () -> Unit,
    onClearExport: (String?) -> Unit,
    onVisibleCaptures: suspend (List<String>) -> Unit,
    onStopTransfer: () -> Unit,
    onColumnsChanged: (GalleryColumns) -> Unit,
    onCaptureFilterSelected: (CapturePickerFilter) -> Unit,
    onFocusedCaptureChanged: (String) -> Unit,
    onCaptureSelectionToggled: (String) -> Unit,
    onSelectVisibleCaptures: () -> Unit,
    onClearSelection: () -> Unit,
    onToggleMultiSelect: () -> Unit,
) {
    val transferLocked = uiState.activeTransfer != null

    val reviewing = uiState.captureFilter == CapturePickerFilter.Selected
    var previousFilter by rememberSaveable { mutableStateOf(CapturePickerFilter.All) }
    val selectFilter: (CapturePickerFilter) -> Unit = { filter ->
        if (!reviewing) previousFilter = uiState.captureFilter
        onCaptureFilterSelected(filter)
    }
    // Keep the original browsing position when going back from the selection.
    val grids = CapturePickerFilter.entries.map { rememberLazyGridState() }
    val grid = grids[uiState.captureFilter.ordinal]
    val columns = uiState.galleryColumns
    val gap = when (columns) {
        GalleryColumns.Two -> 6.dp
        GalleryColumns.Three -> 4.dp
        GalleryColumns.Five -> 2.dp
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            GalleryToolbar(
                uiState = uiState,
                transferLocked = transferLocked,
                onColumnsChanged = onColumnsChanged,
                onCaptureFilterSelected = selectFilter,
                onSelectVisibleCaptures = onSelectVisibleCaptures,
                onToggleMultiSelect = onToggleMultiSelect,
            )
        }

        if (uiState.filteredCaptureLibrary.isEmpty()) {
            HomeGalleryEmptyState(
                modifier = Modifier.fillMaxWidth().weight(1f),
                reviewing = reviewing,
                onReturnToGallery = { selectFilter(previousFilter) },
            )
        } else {
            var previewId by rememberSaveable { mutableStateOf<String?>(null) }
            val photos = uiState.filteredCaptureLibrary
            previewId?.let { id ->
                val index = photos.indexOfFirst { it.id == id }
                if (index >= 0) {
                    PhotoPreviewDialog(
                        photos = photos,
                        initialPage = index,
                        exports = uiState.photoExports,
                        onPageChanged = { current ->
                            previewId = current
                            onFocusedCaptureChanged(current)
                        },
                        onExport = onExportPhoto,
                        onShareHandled = onShareHandled,
                        onClearExport = onClearExport,
                        onClose = {
                            onClearExport(null)
                            previewId = null
                        },
                    )
                    val nearby = listOfNotNull(id, photos.getOrNull(index + 1)?.id, photos.getOrNull(index - 1)?.id)
                    LaunchedEffect(nearby, uiState.clearingPreviewCache) {
                        if (!uiState.clearingPreviewCache) onVisibleCaptures(nearby)
                    }
                } else {
                    LaunchedEffect(id) {
                        onClearExport(null)
                        previewId = null
                    }
                }
            }
            LaunchedEffect(grid, uiState.captureFilter, uiState.clearingPreviewCache, previewId != null) {
                if (uiState.clearingPreviewCache || previewId != null) return@LaunchedEffect
                snapshotFlow {
                    grid.layoutInfo.visibleItemsInfo.mapNotNull { it.key as? String }
                }.collectLatest { ids ->
                    // Avoid downloading previews for tiles that moved past during a fling or scan.
                    delay(300)
                    onVisibleCaptures(ids)
                }
            }
            LazyVerticalGrid(
                state = grid,
                columns = GridCells.Fixed(columns.count),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(horizontal = gap, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(gap),
                verticalArrangement = Arrangement.spacedBy(gap),
            ) {
                items(uiState.filteredCaptureLibrary, key = { it.id }) { capture ->
                    GalleryCaptureCard(
                        capture = capture,
                        columns = columns,
                        multiSelect = uiState.isMultiSelectMode,
                        selected = capture.id in uiState.selectedCaptureIds,
                        focused = uiState.focusedCapture?.id == capture.id && !uiState.isMultiSelectMode,
                        transferLocked = transferLocked,
                        onClick = {
                            if (uiState.isMultiSelectMode) {
                                onCaptureSelectionToggled(capture.id)
                            } else {
                                onFocusedCaptureChanged(capture.id)
                                previewId = capture.id
                            }
                        },
                    )
                }
            }
        }

        HomeTransferDock(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            uiState = uiState,
            onReviewSelection = { selectFilter(if (reviewing) previousFilter else CapturePickerFilter.Selected) },
            onClearSelection = onClearSelection,
            onRunTransfer = onRunTransfer,
            onStopTransfer = onStopTransfer,
        )
    }
}

@Composable
private fun GalleryToolbar(
    uiState: RawBridgeUiState,
    transferLocked: Boolean,
    onColumnsChanged: (GalleryColumns) -> Unit,
    onCaptureFilterSelected: (CapturePickerFilter) -> Unit,
    onSelectVisibleCaptures: () -> Unit,
    onToggleMultiSelect: () -> Unit,
) {
    val toolbarFilters = buildList {
        add(CapturePickerFilter.All)
        add(CapturePickerFilter.Raw)
        add(CapturePickerFilter.Jpeg)
        if (uiState.shouldShowSelectedFilter) {
            add(CapturePickerFilter.Selected)
        }
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.08f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val filterRow = rememberLazyListState()
            LaunchedEffect(uiState.captureFilter, uiState.isMultiSelectMode) {
                val index = toolbarFilters.indexOf(uiState.captureFilter)
                if (index >= 0) filterRow.scrollToItem(index)
            }
            LazyRow(
                state = filterRow,
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(toolbarFilters, key = { it.name }) { filter ->
                    FilterChip(
                        selected = uiState.captureFilter == filter,
                        onClick = { onCaptureFilterSelected(filter) },
                        label = {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        },
                        enabled = !transferLocked,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(
                        width = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.06f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GalleryColumnMenu(uiState.galleryColumns, onColumnsChanged)
                        if (uiState.isMultiSelectMode) {
                            if (uiState.captureFilter != CapturePickerFilter.Selected) {
                                IconButton(
                                    onClick = onSelectVisibleCaptures,
                                    enabled = !transferLocked && uiState.filteredCaptureLibrary.isNotEmpty(),
                                ) {
                                    Icon(
                                        imageVector = if (uiState.allVisibleCapturesSelected) {
                                            Icons.Outlined.CheckBox
                                        } else {
                                            Icons.Outlined.DoneAll
                                        },
                                        contentDescription = if (uiState.allVisibleCapturesSelected) {
                                            "\u53d6\u6d88\u5f53\u524d\u5168\u9009"
                                        } else {
                                            "\u5168\u9009\u5f53\u524d"
                                        },
                                    )
                                }
                            }
                            IconButton(
                                onClick = onToggleMultiSelect,
                                enabled = !transferLocked,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Done,
                                    contentDescription = "\u5b8c\u6210\u591a\u9009",
                                )
                            }
                        } else {
                            IconButton(
                                onClick = onToggleMultiSelect,
                                enabled = !transferLocked,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.CheckBoxOutlineBlank,
                                    contentDescription = "\u8fdb\u5165\u591a\u9009",
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GalleryColumnMenu(
    columns: GalleryColumns,
    onColumnsChanged: (GalleryColumns) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(
            onClick = { expanded = true },
            contentPadding = PaddingValues(horizontal = 6.dp),
            modifier = Modifier.semantics { contentDescription = "设置每行照片数，当前每行 ${columns.count} 张" },
        ) {
            Text("${columns.count} 列", maxLines = 1)
            Icon(Icons.Outlined.ArrowDropDown, contentDescription = null, modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            GalleryColumns.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text("每行 ${option.count} 张") },
                    trailingIcon = {
                        if (option == columns) {
                            Icon(Icons.Outlined.Done, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                    },
                    modifier = Modifier.semantics { selected = option == columns },
                    onClick = {
                        expanded = false
                        onColumnsChanged(option)
                    },
                )
            }
        }
    }
}

@Composable
private fun HomeGalleryEmptyState(
    modifier: Modifier = Modifier,
    reviewing: Boolean,
    onReturnToGallery: () -> Unit,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 320.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                modifier = Modifier.size(24.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = if (reviewing) "还没有选中照片" else "暂无相机图片",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            if (reviewing) {
                TextButton(onClick = onReturnToGallery) { Text("返回选片") }
            } else {
                Text(
                    text = "连接相机后，这里会显示 RAW / JPEG 缩略图。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun GalleryCaptureCard(
    capture: CapturePreviewItem,
    columns: GalleryColumns,
    multiSelect: Boolean,
    selected: Boolean,
    focused: Boolean,
    transferLocked: Boolean,
    onClick: () -> Unit,
) {
    val compact = columns == GalleryColumns.Five
    val corner = when (columns) {
        GalleryColumns.Two -> 12.dp
        GalleryColumns.Three -> 8.dp
        GalleryColumns.Five -> 4.dp
    }
    val border = when {
        selected -> BorderStroke(3.dp, MaterialTheme.colorScheme.primary)
        focused -> BorderStroke(2.dp, MaterialTheme.colorScheme.secondary)
        else -> null
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .semantics {
                contentDescription = "${capture.fileName}，${capture.sizeLabel}，${capture.capturedAt.format(timeFormatter)}"
                if (multiSelect) this.selected = selected
            }
            .clickable(
                enabled = !transferLocked,
                role = Role.Button,
                onClickLabel = if (multiSelect) null else "放大预览",
                onClick = onClick,
            ),
        shape = RoundedCornerShape(corner),
        border = border,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(capture.previewBrush())
                .clearAndSetSemantics {},
        ) {
            CapturePreviewImage(capture)
            Text(
                text = capture.fileType.label,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(if (compact) 3.dp else 5.dp)
                    .background(Color.Black.copy(alpha = 0.64f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                fontSize = if (compact) 9.sp else 11.sp,
                lineHeight = if (compact) 12.sp else 14.sp,
                maxLines = 1,
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.Done,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(if (compact) 4.dp else 6.dp)
                        .size(if (compact) 18.dp else 24.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                        .padding(2.dp),
                )
            }
        }
    }
}
