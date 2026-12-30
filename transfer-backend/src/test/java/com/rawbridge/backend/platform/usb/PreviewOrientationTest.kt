package com.rawbridge.backend.platform.usb

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PreviewOrientationTest {
    @get:Rule val folder = TemporaryFolder()
    private val thumb = byteArrayOf(-1, -40, -1, -37, 0, 3, 1, -1, -39)

    private fun raw(orientation: Int, order: ByteOrder = ByteOrder.LITTLE_ENDIAN): ByteArray =
        ByteBuffer.allocate(64).order(order).apply {
            putShort(if (order == ByteOrder.LITTLE_ENDIAN) 0x4949 else 0x4d4d)
            putShort(42).putInt(16).position(16)
            putShort(20) // The rest of the directory need not fit in the partial read.
            putShort(0x112).putShort(3).putInt(1).putShort(orientation.toShort()).putShort(0)
        }.array()

    @Test fun readsPartialArwAndJpegInBothByteOrders() {
        for (order in listOf(ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN)) {
            for (orientation in 1..8) {
                assertEquals(orientation, previewOrientation(raw(orientation, order)))
                val tagged = thumb.withPreviewOrientation(orientation)
                assertEquals(orientation, previewOrientation(tagged))
                assertArrayEquals(thumb.drop(2).toByteArray(), tagged.takeLast(thumb.size - 2).toByteArray())
            }
        }
    }

    @Test fun invalidMetadataNeverBreaksBrowsing() {
        assertNull(previewOrientation(raw(9)))
        assertNull(previewOrientation(raw(6).apply { fill(-1, 4, 8) }))
        assertNull(previewOrientation(thumb))
        for (size in 0..25) assertNull(previewOrientation(raw(6).copyOf(size)))
        for (size in 0..38) previewOrientation(thumb.withPreviewOrientation(8).copyOf(size))
    }

    @Test fun upgradesCachedThumbnailOnceWithoutDownloadingItAgain() {
        val cache = PreviewCache(folder.root)
        val old = cache.getOrLoad("sony", 1, "A.ARW") { thumb }!!
        var reads = 0
        repeat(2) {
            val photo = PreviewCache(folder.root).getOrLoad("sony", 1, "A.ARW", orientation = { reads++; 8 }) {
                error("Unexpected GetThumb")
            }!!
            assertEquals(8, previewOrientation(photo.readBytes()))
        }
        assertFalse(old.exists())
        assertEquals(1, reads)
    }

    @Test fun respectsEmbeddedOrientationAndKeepsPreviewOnFailedRead() {
        val cache = PreviewCache(folder.root)
        val rotated = thumb.withPreviewOrientation(6)
        val a = cache.getOrLoad("sony", 1, "A.JPG", orientation = { error("Already oriented") }) { rotated }!!
        assertArrayEquals(rotated, a.readBytes())
        val b = cache.getOrLoad("sony", 1, "B.ARW", orientation = { null }) { thumb }!!
        assertArrayEquals(thumb, b.readBytes())
    }
}
