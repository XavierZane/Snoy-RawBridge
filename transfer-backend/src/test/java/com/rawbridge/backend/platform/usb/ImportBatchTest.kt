package com.rawbridge.backend.platform.usb

import com.rawbridge.backend.storage.StoredFileType
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportBatchTest {
    @get:Rule val dir = TemporaryFolder()
    private val photos = List(65) { n ->
        UsbCameraCatalogItem("1:$n", n, 1, "$n.ARW", StoredFileType.RAW, 4, 100, null, "")
    }

    @Test fun everyPhotoIsDeliveredOnceAndOnlyOnePartExists() {
        val received = mutableListOf<String>()
        val failed = mutableListOf<String>()
        importBatch(photos, dir.root, {}, { _, _ -> }, { item, file ->
            if (item.objectHandle == 2) throw IOException("camera disconnected")
            file.writeBytes(ByteArray(if (item.objectHandle == 3) 1 else 4))
            CameraReadResult(4, "fake")
        }) { event ->
            when (event) {
                is UsbImportSessionEvent.FileImported -> {
                    assertEquals(1, dir.root.listFiles()!!.size)
                    assertEquals(4L, File(event.stagingPath).length())
                    received.add(event.captureId)
                }
                is UsbImportSessionEvent.FileImportFailed -> {
                    failed.add(event.captureId)
                    received.add(event.captureId)
                }
            }
        }
        assertEquals(listOf("1:2", "1:3"), failed)
        assertEquals(photos.map { it.id }, received)
        assertTrue(dir.root.listFiles()!!.isEmpty())
    }

    @Test fun stopDuringReadSkipsPublicationAndNextFile() {
        var reads = 0
        assertThrows(CancellationException::class.java) {
            importBatch(photos, dir.root, {
                if (reads > 0) throw CancellationException()
            }, { _, _ -> }, { _, file ->
                reads++
                file.writeBytes(ByteArray(4))
                CameraReadResult(4, "fake")
            }) { fail("cancelled file was delivered") }
        }
        assertEquals(1, reads)
        assertTrue(dir.root.listFiles()!!.isEmpty())
    }

    @Test fun failureDuringPublicationCleansUp() {
        assertThrows(IOException::class.java) {
            importBatch(photos, dir.root, {}, { _, _ -> }, { _, file ->
                file.writeBytes(ByteArray(4))
                CameraReadResult(4, "fake")
            }) { throw IOException("storage full") }
        }
        assertTrue(dir.root.listFiles()!!.isEmpty())
    }
}
