package com.rawbridge.backend.platform.usb

import com.rawbridge.backend.storage.copyVerified
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class TransferSafetyTest {
    @Test fun readsFinalPartialBlockExactly() {
        val out = ByteArrayOutputStream()
        val size = readChunks(9, 4, out, {}) { offset, count ->
            ByteArray(count) { (offset + it).toByte() }
        }
        assertEquals(9L, size)
        assertArrayEquals(ByteArray(9) { it.toByte() }, out.toByteArray())
    }

    @Test fun rejectsEmptyShortAndOversizedChunks() {
        for (size in listOf(0, 2, 5)) {
            assertThrows(IOException::class.java) {
                readChunks(8, 4, ByteArrayOutputStream(), {}) { _, _ -> ByteArray(size) }
            }
        }
    }

    @Test fun cancellationStopsBeforeNextRequest() {
        var calls = 0
        val check = { if (calls > 0) throw CancellationException() }
        assertThrows(CancellationException::class.java) {
            readChunks(12, 4, ByteArrayOutputStream(), check) { _, count ->
                calls++
                ByteArray(count)
            }
        }
        assertEquals(1, calls)
    }

    @Test fun saveRequiresExactPositiveSize() {
        for (expected in listOf(0L, 2L, 4L)) {
            assertThrows(IOException::class.java) {
                copyVerified(ByteArray(3).inputStream(), ByteArrayOutputStream(), expected) {}
            }
        }
    }

    @Test fun savesLargeFileInOnePass() {
        val data = ByteArray(170000) { it.toByte() }
        val out = ByteArrayOutputStream()
        copyVerified(data.inputStream(), out, data.size.toLong()) {}
        assertArrayEquals(data, out.toByteArray())
    }

    @Test fun saveCancellationInterruptsCopy() {
        val out = ByteArrayOutputStream()
        assertThrows(CancellationException::class.java) {
            copyVerified(ByteArray(200000).inputStream(), out, 200000L) {
                if (out.size() > 0) throw CancellationException()
            }
        }
        assertTrue(out.size() in 1..199999)
    }
}
