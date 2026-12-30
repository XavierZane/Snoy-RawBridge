package com.rawbridge.backend.platform.usb

import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PreviewCacheTest {
    @get:Rule val folder = TemporaryFolder()
    private val jpeg = byteArrayOf(1, 2, 3)

    @Test fun newSessionReusesCachedPreviewsWithoutCameraRead() {
        val first = PreviewCache(folder.root).getOrLoad("camera", 1, "DSC001.ARW") { jpeg }!!
        val second = PreviewCache(folder.root).getOrLoad("camera", 1, "DSC001.ARW") { error("cache miss") }
        assertEquals(first, second)
        assertArrayEquals(jpeg, second!!.readBytes())
        assertEquals(jpeg.size.toLong(), PreviewCache(folder.root).sizeBytes())
    }

    @Test fun emptyMissingOrEvictedPreviewCanBeRetried() {
        val cache = PreviewCache(folder.root)
        fun fetch(bytes: ByteArray?) = cache.getOrLoad("camera", 1, "DSC001.ARW") { bytes }
        assertNull(fetch(null))
        assertNull(fetch(byteArrayOf()))
        val file = fetch(jpeg)!!
        file.writeBytes(byteArrayOf())
        assertArrayEquals(jpeg, fetch(jpeg)!!.readBytes())
        assertTrue(file.delete())
        assertArrayEquals(jpeg, fetch(jpeg)!!.readBytes())
    }

    @Test fun clearRemovesNewAndLegacyPreviewsOnlyAndAllowsFreshReads() {
        val cache = PreviewCache(folder.root)
        val old = File(folder.root, "rawbridge/session-123/thumbnails/1_2_thumb.jpg")
        old.parentFile!!.mkdirs()
        old.writeBytes(jpeg)
        val staged = folder.newFile("rawbridge-import-001.part")
        val original = folder.newFile("original.ARW")
        val first = cache.getOrLoad("camera", 1, "DSC001.ARW") { jpeg }!!
        assertEquals(6L, cache.sizeBytes())
        assertTrue(cache.clear())
        assertTrue(cache.clear())
        assertFalse(first.exists())
        assertFalse(old.exists())
        assertTrue(staged.exists() && original.exists())
        assertEquals(0L, cache.sizeBytes())
        val fresh = cache.getOrLoad("camera", 1, "DSC001.ARW") { byteArrayOf(4) }!!
        assertNotEquals(first, fresh)
        assertArrayEquals(byteArrayOf(4), fresh.readBytes())
    }
}
