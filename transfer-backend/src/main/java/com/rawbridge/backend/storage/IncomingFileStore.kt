package com.rawbridge.backend.storage

import java.io.InputStream
import java.io.OutputStream
import java.io.IOException

interface IncomingFileStore {
    suspend fun saveIncomingFile(
        request: SaveIncomingFileRequest,
        source: InputStream,
        expectedBytes: Long,
        checkActive: () -> Unit,
    ): SavedIncomingFile
}

internal fun copyVerified(
    source: InputStream,
    destination: OutputStream,
    expectedBytes: Long,
    checkActive: () -> Unit,
) {
    val buffer = ByteArray(64 * 1024)
    var written = 0L
    while (true) {
        checkActive()
        val count = source.read(buffer)
        if (count < 0) break
        if (count == 0 || written + count > expectedBytes) throw IOException("源文件长度异常")
        destination.write(buffer, 0, count)
        written += count
    }
    if (written != expectedBytes || written == 0L) {
        throw IOException("保存不完整，预期 $expectedBytes 字节，实际 $written 字节")
    }
    checkActive()
}
