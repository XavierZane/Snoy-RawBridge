package com.rawbridge.backend.platform.usb

import com.rawbridge.backend.storage.StoredFileType
import org.junit.Assert.*
import org.junit.Test

class CameraCatalogTest {
    @Test fun clearingPreviewsResetsCompanionAndReadAttemptsWithoutLosingPhotos() {
        val catalog = CameraCatalog()
        catalog.add(row(1, "A.ARW"), 2)
        catalog.add(row(2, "A.JPG"), 2)
        catalog.resolve("1:1") { "old" }
        catalog.clearPreviews()
        assertEquals(2, catalog.size)
        assertTrue(catalog.snapshot().all { it.thumbnailUri == null })
        catalog.resolve("1:1") { "new" }
        assertTrue(catalog.snapshot().all { it.thumbnailUri == "new" })
    }

    private fun row(n: Int, name: String = "$n.JPG", storage: Int = 1) = UsbCameraCatalogItem(
        "$storage:$n", n, storage, name,
        if (name.endsWith(".ARW")) StoredFileType.RAW else StoredFileType.JPEG,
        100, n.toLong(), null, "待加载",
    )

    @Test fun newestFirstAndOnlyVisiblePreviewsRead() {
        val catalog = CameraCatalog()
        repeat(10000) { catalog.add(row(it), 0) }
        val requests = mutableListOf<Int>()
        val ids = catalog.snapshot().take(8).map { it.id }
        repeat(2) {
            for (id in ids) catalog.resolve(id) { requests.add(it.objectHandle); it.id }
        }
        assertEquals((9999 downTo 9992).toList(), requests)
        assertEquals(8, catalog.snapshot().count { it.thumbnailUri != null })
    }

    @Test fun choosesCompanionOnlyInSameDirectoryAndStorage() {
        val catalog = CameraCatalog()
        catalog.add(row(1, "A.ARW"), 2)
        catalog.add(row(2, "A.JPG"), 2)
        catalog.add(row(3, "A.JPG"), 3)
        catalog.add(row(4, "A.JPG", 2), 2)
        catalog.resolve("1:1") { it.id }
        assertEquals("1:2", catalog.snapshot().first { it.id == "1:1" }.thumbnailUri)
    }

    @Test fun fallsBackToRawAndCachesMissingPreview() {
        val catalog = CameraCatalog()
        catalog.add(row(1, "A.ARW"), 0)
        catalog.add(row(2, "A.JPG"), 0)
        val requests = mutableListOf<Int>()
        repeat(2) { catalog.resolve("1:1") { requests.add(it.objectHandle); null } }
        assertEquals(listOf(2, 1), requests)
        assertEquals("无预览", catalog.snapshot().last().previewSourceLabel)
    }

    @Test fun repeatedSonyMetadataIsNotAnotherPhoto() {
        val catalog = CameraCatalog()
        val first = row(1, "A.ARW")
        catalog.add(first, 12)
        catalog.add(first.copy(id = "1:2", objectHandle = 2), 12)
        catalog.add(first.copy(id = "1:3", objectHandle = 3), 13)
        catalog.add(first.copy(id = "1:4", objectHandle = 4, sizeBytes = 101), 12)
        assertEquals(listOf("1:1", "1:3", "1:4"), catalog.snapshot().map { it.id })
    }
}
