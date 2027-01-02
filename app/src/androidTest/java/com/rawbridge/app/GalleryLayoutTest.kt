package com.rawbridge.app

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.rawbridge.backend.history.ExportAction
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GalleryLayoutTest {
    private val automation get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun AccessibilityNodeInfo.tree(): Sequence<AccessibilityNodeInfo> = sequence {
        yield(this@tree)
        for (i in 0 until childCount) getChild(i)?.let { yieldAll(it.tree()) }
    }

    private fun awaitNodes(description: String, ready: (List<AccessibilityNodeInfo>) -> Boolean): List<AccessibilityNodeInfo> {
        val deadline = SystemClock.uptimeMillis() + 5000
        var nodes: List<AccessibilityNodeInfo>
        do {
            nodes = automation.rootInActiveWindow?.tree()?.filter { it.isVisibleToUser }?.toList().orEmpty()
            if (ready(nodes)) return nodes
            SystemClock.sleep(60)
        } while (SystemClock.uptimeMillis() < deadline)
        val labels = nodes.filter { it.packageName == InstrumentationRegistry.getInstrumentation().targetContext.packageName }
            .mapNotNull { it.contentDescription }.take(8)
        error("Timed out waiting for $description, visible controls $labels")
    }

    private fun click(node: AccessibilityNodeInfo) {
        val target = generateSequence(node) { it.parent }.first { it.isClickable }
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    @Test fun historyFiltersAndExpandsFileDetails() {
        val success = TransferHistoryRecord(
            "1", "sample.ARW", CaptureFileType.Raw, "1 MB", TransferResultStatus.Success,
            "Pictures/sample.ARW", LocalDateTime.of(2026, 6, 23, 12, 0),
        )
        val failure = success.copy(
            id = "2", fileName = "other.JPG", fileType = CaptureFileType.Jpeg,
            status = TransferResultStatus.Failed, savedPath = "", message = "连接中断",
        )
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    var state by remember { mutableStateOf(RawBridgeUiState(historyRecords = listOf(success, failure))) }
                    MaterialTheme {
                        HistoryScreen(
                            uiState = state,
                            onFilterSelected = { state = state.copy(historyFilter = it) },
                            onRecordExpanded = { state = state.copy(expandedRecordId = it) },
                            onClearHistory = { error("Unexpected clear") },
                        )
                    }
                }
            }
            fun tap(label: String) {
                val nodes = awaitNodes(label) { all -> all.any { it.text?.toString() == label } }
                click(nodes.first { it.text?.toString() == label })
            }
            fun awaitText(vararg expected: String, absent: String? = null) {
                awaitNodes(expected.joinToString()) { nodes ->
                    val labels = nodes.mapNotNull { it.text?.toString() }
                    labels.containsAll(expected.toList()) && absent !in labels
                }
            }
            tap("RAW")
            awaitText(success.fileName, absent = failure.fileName)
            tap(success.fileName)
            awaitText("保存路径", success.savedPath)
            tap("JPEG")
            awaitText(failure.fileName, absent = success.fileName)
            tap(failure.fileName)
            awaitText("失败原因", requireNotNull(failure.message))
        }
    }

    @Test fun cacheButtonClearsImmediatelyWithoutSavingConfiguration() {
        var clears = 0
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    var bytes by remember { mutableStateOf(2048L) }
                    MaterialTheme {
                        SetupScreen(
                            uiState = RawBridgeUiState(previewCacheBytes = bytes),
                            onThemeModeChanged = {}, onDirectoryChanged = {},
                            onAutoDateFolderChanged = {}, onSplitStorageChanged = {},
                            onClearPreviewCacheOnDisconnectChanged = {}, onRefreshPreviewCacheSize = {},
                            onClearPreviewCache = { clears++; bytes = 0L },
                            onSave = { error("Clearing cache should not save unrelated settings") },
                            onTestConnection = {}, onRefreshCatalog = {}, onOpenAbout = {},
                            onOpenUsbDebugLogs = {}, onClearUsbDebugLogs = {}, onBackHome = {},
                        )
                    }
                }
            }
            val status = awaitNodes("USB MTP") { nodes -> nodes.any { it.text?.toString() == "USB MTP" } }
            val protocol = status.first { it.text?.toString() == "USB MTP" }
            assertTrue(status.any { it.text?.toString() == "打开文件夹" })
            assertTrue(generateSequence(protocol) { it.parent }.none { it.isClickable })
            val button = "清除本机缓存"
            val nodes = awaitNodes(button) { nodes ->
                if (nodes.none { it.text?.toString() == button }) {
                    nodes.firstOrNull { it.isScrollable }?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    false
                } else true
            }
            click(nodes.first { it.text?.toString() == button })
            awaitNodes("empty preview cache") { all -> all.any { it.text?.startsWith("缩略图缓存 · 0") == true } }
            scenario.onActivity { assertEquals(1, clears) }
        }
    }

    @Test fun thumbnailOpensZoomablePreviewAndMultiSelectKeepsToggling() {
        val photo = CapturePreviewItem(
            "1", "DSC1.ARW", CaptureFileType.Raw, "47 MB", 47.0, "DSC1", "", "",
            LocalDateTime.of(2026, 6, 23, 12, 0), CapturePreviewMood.CoolSky,
            thumbnailUri = "android.resource://android/${android.R.drawable.ic_menu_gallery}",
        )
        var toggles = 0
        val requests = mutableListOf<Pair<String, ExportAction>>()
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    var selecting by remember { mutableStateOf(false) }
                    MaterialTheme {
                        HomeScreen(
                            uiState = RawBridgeUiState(captureLibrary = listOf(photo), isMultiSelectMode = selecting),
                            onExportPhoto = { id, action -> requests.add(id to action) },
                            onClearExport = {}, onShareHandled = {},
                            onRunTransfer = { error("Do not import") }, onVisibleCaptures = {}, onColumnsChanged = {},
                            onStopTransfer = {}, onCaptureFilterSelected = {}, onFocusedCaptureChanged = {},
                            onCaptureSelectionToggled = { toggles++ }, onSelectVisibleCaptures = {},
                            onClearSelection = {}, onToggleMultiSelect = { selecting = !selecting },
                        )
                    }
                }
            }
            fun tap(label: String) {
                val nodes = awaitNodes(label) { all -> all.any { it.contentDescription?.contains(label) == true } }
                click(nodes.first { it.contentDescription?.contains(label) == true })
            }
            val gallery = awaitNodes("initial gallery") { all -> all.any { it.contentDescription?.contains("进入多选") == true } }
            assertTrue(gallery.none { it.text?.toString() == "导出所选" })
            tap("DSC1.ARW，")
            tap("放大缩略图")
            tap("还原大小")
            click(awaitNodes("save original") { all ->
                all.any { it.text?.toString() == "保存" }
            }.first { it.text?.toString() == "保存" })
            click(awaitNodes("share original") { all ->
                all.any { it.text?.toString() == "保存并分享原片" }
            }.first { it.text?.toString() == "保存并分享原片" })
            scenario.onActivity {
                assertEquals(listOf(photo.id to ExportAction.Save, photo.id to ExportAction.SaveAndShare), requests)
            }
            tap("关闭预览")
            tap("进入多选")
            awaitNodes("batch export") { all -> all.any { it.text?.toString() == "导出所选" } }
            awaitNodes("multi selection") { all -> all.any { it.contentDescription?.contains("完成多选") == true } }
            tap("DSC1.ARW，")
            scenario.onActivity { assertEquals(1, toggles) }
        }
    }

    @Test fun reviewSelectionFromCountAndReturnToPreviousFilter() {
        val photos = List(4) { index ->
            CapturePreviewItem(
                "$index", "DSC$index.ARW", CaptureFileType.Raw, "47 MB", 47.0,
                "DSC$index", "", "", LocalDateTime.of(2026, 6, 23, 12, 0), CapturePreviewMood.CoolSky,
            )
        }
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    var state by remember {
                        mutableStateOf(RawBridgeUiState(captureLibrary = photos, isMultiSelectMode = true))
                    }
                    MaterialTheme {
                        HomeScreen(
                            onExportPhoto = { _, _ -> }, onClearExport = {}, onShareHandled = {},
                            uiState = state, onRunTransfer = { error("Unexpected import") }, onVisibleCaptures = {},
                            onColumnsChanged = {}, onStopTransfer = {}, onFocusedCaptureChanged = {},
                            onCaptureFilterSelected = { state = state.withGallerySelection(filter = it) },
                            onCaptureSelectionToggled = { id ->
                                val ids = state.selectedCaptureIds
                                state = state.withGallerySelection(ids = if (id in ids) ids - id else ids + id)
                            },
                            onSelectVisibleCaptures = {}, onClearSelection = {},
                            onToggleMultiSelect = { state = state.withGallerySelection(multiSelect = !state.isMultiSelectMode) },
                        )
                    }
                }
            }
            fun tap(label: String) {
                fun matches(node: AccessibilityNodeInfo) = node.text?.toString() == label ||
                    node.contentDescription?.contains(label) == true
                click(awaitNodes(label) { it.any(::matches) }.first(::matches))
            }
            fun expectTiles(count: Int) {
                awaitNodes("$count visible photos") { nodes ->
                    nodes.count { it.contentDescription?.contains(".ARW") == true } == count
                }
            }
            tap("已选 0 张")
            tap("返回选片")
            tap("DSC0.ARW")
            tap("DSC2.ARW")
            tap("已选 2 张")
            expectTiles(2)
            tap("完成多选")
            awaitNodes("selection retained") { nodes ->
                nodes.any { it.contentDescription?.contains("进入多选") == true } &&
                    nodes.none { it.text?.toString() == "导出所选" }
            }
            expectTiles(2)
            tap("进入多选")
            tap("已选 2 张")
            expectTiles(4)
            tap("已选 2 张")
            expectTiles(2)
            awaitNodes("selection editing") { nodes -> nodes.any { it.contentDescription?.contains("完成多选") == true } }
            tap("DSC0.ARW")
            expectTiles(1)
            tap("DSC2.ARW")
            tap("返回选片")
            expectTiles(4)
        }
    }

    @Test fun columnMenuReflowsTheGridAndPreservesSelection() {
        val photos = List(60) { index ->
            CapturePreviewItem(
                "$index", "DSC$index.ARW", CaptureFileType.Raw, "47 MB", 47.0,
                "DSC$index", "", "", LocalDateTime.of(2026, 6, 23, 12, 0), CapturePreviewMood.CoolSky,
            )
        }
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    var state by remember {
                        mutableStateOf(RawBridgeUiState(
                            captureLibrary = photos, isMultiSelectMode = true, selectedCaptureIds = setOf("0"),
                        ))
                    }
                    MaterialTheme {
                        HomeScreen(
                            onExportPhoto = { _, _ -> }, onClearExport = {}, onShareHandled = {},
                            uiState = state, onRunTransfer = {}, onVisibleCaptures = {},
                            onColumnsChanged = { state = state.copy(galleryColumns = it) },
                            onStopTransfer = {}, onCaptureFilterSelected = {}, onFocusedCaptureChanged = {},
                            onCaptureSelectionToggled = {}, onSelectVisibleCaptures = {}, onClearSelection = {},
                            onToggleMultiSelect = {},
                        )
                    }
                }
            }
            var current = 3
            for (count in listOf(2, 5, 3)) {
                val label = "当前每行 $current 张"
                val toolbar = awaitNodes(label) { nodes -> nodes.any { it.contentDescription?.contains(label) == true } }
                click(toolbar.first { it.contentDescription?.contains(label) == true })
                val option = "每行 $count 张"
                val menu = awaitNodes(option) { nodes -> nodes.any { it.text?.toString() == option } }
                click(menu.first { it.text?.toString() == option })
                val nodes = awaitNodes("$count columns") { nodes ->
                    val tiles = nodes.filter { it.contentDescription?.contains(".ARW") == true }
                    val tops = tiles.map { Rect().apply { it.getBoundsInScreen(this) }.top }
                    tops.isNotEmpty() && tops.count { it == tops.minOrNull() } == count
                }
                // Compose exposes non-tab selection as checked on the clickable parent.
                for (index in 0..1) {
                    val labelNode = nodes.first { it.contentDescription?.contains("DSC$index.ARW") == true }
                    val tile = generateSequence(labelNode) { it.parent }.first { it.isClickable }
                    assertTrue(tile.isCheckable)
                    assertEquals("DSC$index in $count columns", index == 0, tile.isChecked)
                }
                assertEquals(0, nodes.count { it.text?.contains("DSC") == true })
                current = count
            }
        }
    }
}
