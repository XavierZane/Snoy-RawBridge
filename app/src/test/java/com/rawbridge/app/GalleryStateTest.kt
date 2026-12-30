package com.rawbridge.app

import java.time.LocalDateTime
import org.junit.Assert.*
import org.junit.Test

class GalleryStateTest {
    @Test fun automaticPreviewCleanupIsOptIn() {
        assertFalse(ConnectionConfig().clearPreviewCacheOnDisconnect)
        val defaults = com.rawbridge.backend.config.ReceiverSettings()
        assertFalse(defaults.clearPreviewCacheOnDisconnect)
        val enabled = ConnectionConfig(clearPreviewCacheOnDisconnect = true).toReceiverSettings()
        assertTrue(ConnectionConfig().merge(enabled).clearPreviewCacheOnDisconnect)
    }

    private val raw = CapturePreviewItem(
        "1:1", "A.ARW", CaptureFileType.Raw, "40 MB", 40.0, "A", "", "",
        LocalDateTime.of(2026, 6, 23, 12, 0), CapturePreviewMood.CoolSky,
    )
    private val jpeg = raw.copy(id = "1:2", fileName = "A.JPG", fileType = CaptureFileType.Jpeg)
    private val state = RawBridgeUiState(captureLibrary = listOf(raw, jpeg))

    @Test fun selectedFilterStaysAvailableAfterFinishingMultiSelect() {
        val done = state.copy(selectedCaptureIds = setOf(raw.id), isMultiSelectMode = false)
        assertTrue(done.shouldShowSelectedFilter)
        assertFalse(state.shouldShowSelectedFilter)
    }

    @Test fun emptySelectionCanBeReviewedWhileSelecting() {
        val selecting = state.copy(isMultiSelectMode = true, captureFilter = CapturePickerFilter.Selected)
        assertTrue(selecting.shouldShowSelectedFilter)
        assertTrue(selecting.filteredCaptureLibrary.isEmpty())
        assertFalse(selecting.allVisibleCapturesSelected)
        assertFalse(selecting.hasSelectedCaptures)
    }

    @Test fun reviewingSelectionPreservesModeCountsAndFocusAcrossFilters() {
        val both = state.withGallerySelection(multiSelect = true, ids = setOf(raw.id, jpeg.id))
        val rawOnly = both.withGallerySelection(filter = CapturePickerFilter.Raw)
        assertEquals(listOf(raw), rawOnly.filteredCaptureLibrary)
        assertEquals(2, rawOnly.selectedCaptureCount)
        val review = rawOnly.withGallerySelection(filter = CapturePickerFilter.Selected)
        assertEquals(listOf(raw, jpeg), review.filteredCaptureLibrary)
        val remaining = review.withGallerySelection(ids = setOf(jpeg.id), focusId = raw.id)
        assertEquals(jpeg, remaining.focusedCapture)
        assertEquals(1, remaining.selectedCaptureCount)
        val done = remaining.withGallerySelection(multiSelect = false)
        assertEquals(CapturePickerFilter.Selected, done.captureFilter)
        assertEquals(listOf(jpeg), done.filteredCaptureLibrary)
        assertTrue(done.shouldShowSelectedFilter)
        val empty = done.withGallerySelection(multiSelect = true, ids = emptySet())
        assertEquals(CapturePickerFilter.Selected, empty.captureFilter)
        assertFalse(empty.hasSelectedCaptures)
        assertEquals(CapturePickerFilter.All, empty.withGallerySelection(multiSelect = false).captureFilter)
    }

    @Test fun filterChangeInvalidatesCachedList() {
        assertEquals(2, state.filteredCaptureLibrary.size)
        val filtered = state.copy(captureFilter = CapturePickerFilter.Raw)
        assertEquals(listOf(raw), filtered.filteredCaptureLibrary)
        assertSame(filtered.filteredCaptureLibrary, filtered.filteredCaptureLibrary)
        assertEquals(listOf(jpeg), filtered.copy(captureFilter = CapturePickerFilter.Jpeg).filteredCaptureLibrary)
    }

    @Test fun selectionSurvivesPreviewUpdate() {
        val selected = state.copy(
            captureFilter = CapturePickerFilter.Selected,
            selectedCaptureIds = setOf(raw.id),
            focusedCaptureId = raw.id,
        )
        assertEquals(listOf(raw), selected.selectedCaptures)
        val loaded = raw.copy(thumbnailUri = "preview")
        val updated = selected.copy(captureLibrary = listOf(loaded, jpeg))
        assertEquals(loaded, updated.focusedCapture)
        assertEquals(listOf(loaded), updated.filteredCaptureLibrary)
        assertTrue(updated.allVisibleCapturesSelected)
        assertTrue(updated.copy(selectedCaptureIds = emptySet()).selectedCaptures.isEmpty())
    }

    @Test fun galleryColumnsRestoreAndFallBackToThree() {
        assertEquals(listOf(2, 3, 5), GalleryColumns.entries.map { it.count })
        GalleryColumns.entries.forEach { assertEquals(it, GalleryColumns.fromStorage(it.count)) }
        assertEquals(GalleryColumns.Three, GalleryColumns.fromStorage(null))
        assertEquals(GalleryColumns.Three, GalleryColumns.fromStorage(0))
        assertEquals(RawBridgeUiPreferences().galleryColumns, state.galleryColumns)
    }

    @Test fun switchingColumnsKeepsFilterAndSelection() {
        val original = state.copy(
            captureFilter = CapturePickerFilter.Raw,
            selectedCaptureIds = setOf(raw.id),
            focusedCaptureId = raw.id,
            isMultiSelectMode = true,
        )
        for (columns in GalleryColumns.entries) {
            val updated = original.copy(galleryColumns = columns)
            assertEquals(listOf(raw), updated.filteredCaptureLibrary)
            assertEquals(listOf(raw), updated.selectedCaptures)
            assertTrue(updated.isMultiSelectMode)
            assertEquals(raw, updated.focusedCapture)
        }
    }
}
