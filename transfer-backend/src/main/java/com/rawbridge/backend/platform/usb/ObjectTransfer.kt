package com.rawbridge.backend.platform.usb

import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import java.io.OutputStream

internal fun verifyObjectSize(expected: Long, actual: Long) {
    if (expected <= 0 || actual != expected) {
        throw IOException("相机文件长度不符，预期 $expected 字节，实际 $actual 字节")
    }
}

internal fun readChunks(
    expected: Long,
    chunkSize: Int,
    output: OutputStream,
    checkActive: () -> Unit,
    request: (offset: Long, count: Int) -> ByteArray,
): Long {
    require(chunkSize > 0)
    var offset = 0L
    while (offset < expected) {
        checkActive()
        val count = minOf(expected - offset, chunkSize.toLong()).toInt()
        val payload = request(offset, count)
        checkActive()
        verifyObjectSize(count.toLong(), payload.size.toLong())
        output.write(payload)
        offset += payload.size
    }
    verifyObjectSize(expected, offset)
    return offset
}

// Delivery is synchronous: the file remains owned by this batch until its consumer returns.
internal inline fun importBatch(
    targets: List<UsbCameraCatalogItem>,
    cacheDir: File,
    checkActive: () -> Unit,
    beforeRead: (Int, UsbCameraCatalogItem) -> Unit,
    read: (UsbCameraCatalogItem, File) -> CameraReadResult,
    deliver: (UsbImportSessionEvent) -> Unit,
) {
    targets.forEachIndexed { index, item ->
        checkActive()
        beforeRead(index, item)
        var stagingFile: File? = null
        try {
            val event = try {
                val file = File.createTempFile("rawbridge-import-", ".part", cacheDir)
                stagingFile = file
                val result = read(item, file)
                checkActive()
                verifyObjectSize(item.sizeBytes, result.bytesRead)
                verifyObjectSize(item.sizeBytes, file.length())
                UsbImportSessionEvent.FileImported(item.id, item.fileName, file.absolutePath, result.bytesRead)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                checkActive()
                UsbImportSessionEvent.FileImportFailed(item.id, item.fileName, error.message ?: "导入失败")
            }
            checkActive()
            deliver(event)
        } finally {
            stagingFile?.delete()
        }
    }
}
