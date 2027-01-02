package com.rawbridge.app

import android.os.SystemClock
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.rawbridge.backend.history.ExportAction
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class PreviewGesturesTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val requests = mutableListOf<Pair<String, ExportAction>>()

    private fun withPreview(test: () -> Unit) {
        val items = (1..4).map { index ->
            val jpeg = index == 2
            CapturePreviewItem(
                "$index", if (jpeg) "DSC2.JPG" else "DSC$index.ARW",
                if (jpeg) CaptureFileType.Jpeg else CaptureFileType.Raw,
                "1 MB", 1.0, "DSC$index", "", "",
                LocalDateTime.of(2026, 6, 23, 12, 0), CapturePreviewMood.CoolSky,
                thumbnailUri = "android.resource://android/${android.R.drawable.ic_menu_gallery}",
            )
        }
        val state = RawBridgeUiState(captureLibrary = items, captureFilter = CapturePickerFilter.Raw)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    MaterialTheme {
                        HomeScreen(
                            uiState = state, onExportPhoto = { id, action -> requests.add(id to action) },
                            onClearExport = {}, onShareHandled = {}, onRunTransfer = {}, onVisibleCaptures = {},
                            onColumnsChanged = {}, onStopTransfer = {}, onCaptureFilterSelected = {},
                            onFocusedCaptureChanged = {}, onCaptureSelectionToggled = {}, onSelectVisibleCaptures = {},
                            onClearSelection = {}, onToggleMultiSelect = {},
                        )
                    }
                }
            }
            tap("DSC3.ARW，")
            awaitLabel("放大缩略图")
            test()
        }
    }

    private fun AccessibilityNodeInfo.tree(): Sequence<AccessibilityNodeInfo> = sequence {
        yield(this@tree)
        for (i in 0 until childCount) getChild(i)?.let { yieldAll(it.tree()) }
    }

    private fun awaitLabel(label: String): AccessibilityNodeInfo {
        val deadline = SystemClock.uptimeMillis() + 5000
        do {
            val root = instrumentation.uiAutomation.rootInActiveWindow
            val match = root?.tree()?.firstOrNull {
                it.isVisibleToUser && (it.text?.toString() == label || it.contentDescription?.contains(label) == true)
            }
            if (match != null) return match
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Timed out waiting for $label")
    }

    private fun tap(label: String) {
        val deadline = SystemClock.uptimeMillis() + 5000
        do {
            val node = generateSequence(awaitLabel(label)) { it.parent }.firstOrNull { it.isClickable }
            if (node?.isEnabled == true && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return
            SystemClock.sleep(50)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Cannot click $label")
    }

    // Dispatch only to the test app's dialog. Espresso cannot inject on some Android 17 devices.
    private fun gesture(from: Float = 0.5f, to: Float = from) {
        val start = SystemClock.uptimeMillis()
        val steps = if (from == to) 1 else 14
        for (step in 0..steps) {
            val action = when (step) {
                0 -> MotionEvent.ACTION_DOWN
                steps -> MotionEvent.ACTION_UP
                else -> MotionEvent.ACTION_MOVE
            }
            instrumentation.runOnMainSync {
                val window = WindowInspector.getGlobalWindowViews().last { it.hasWindowFocus() }
                val x = window.width * (from + (to - from) * step / steps)
                val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, x, window.height / 2f, 0)
                window.dispatchTouchEvent(event)
                event.recycle()
            }
            SystemClock.sleep(16)
        }
        // Allow page settling for swipes and respect the minimum interval between taps.
        SystemClock.sleep(if (steps > 1) 550 else 85)
    }

    @Test fun swipeFollowsFilteredOrderAndActionsTargetVisiblePhoto() = withPreview {
        gesture(0.15f, 0.85f)
        awaitLabel("DSC1.ARW")
        tap("保存")
        gesture(0.85f, 0.15f)
        awaitLabel("DSC3.ARW")
        gesture(0.85f, 0.15f)
        awaitLabel("DSC4.ARW")
        tap("保存并分享原片")
        gesture(0.85f, 0.15f)
        awaitLabel("DSC4.ARW")
        assertEquals(listOf("1" to ExportAction.Save, "4" to ExportAction.SaveAndShare), requests)
    }

    @Test fun doubleTapZoomsPanStaysOnPhotoAndSingleTapDismisses() = withPreview {
        gesture()
        gesture()
        awaitLabel("还原大小")
        gesture(0.85f, 0.15f)
        awaitLabel("DSC3.ARW")
        gesture()
        gesture()
        awaitLabel("放大缩略图")
        gesture()
        awaitLabel("进入多选")
    }
}
