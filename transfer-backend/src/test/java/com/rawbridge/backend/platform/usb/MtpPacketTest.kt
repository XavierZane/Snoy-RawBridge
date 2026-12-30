package com.rawbridge.backend.platform.usb

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CancellationException
import org.junit.Assert.*
import org.junit.Test

class MtpPacketTest {
    private val operation = UsbBulkMtpProtocol.OperationGetObject
    private val photo = ByteArray(160000) { it.toByte() }

    private fun packet(tx: Int = 17) = ByteBuffer.allocate(12 + photo.size)
        .order(ByteOrder.LITTLE_ENDIAN)
        .putInt(photo.size + 12).putShort(2).putShort(operation.toShort()).putInt(tx)
        .put(photo).array().inputStream()

    @Test fun fullObjectStreamsWithoutBufferingWholePayload() {
        val source = packet()
        val out = ByteArrayOutputStream()
        val result = readMtpPacket(17, operation, out, {}) { bytes, count -> source.read(bytes, 0, count) }
        assertEquals(0, result.payload.size)
        assertArrayEquals(photo, out.toByteArray())
    }

    @Test fun rejectsPreviousTransactionBeforeWriting() {
        val source = packet(16)
        val out = ByteArrayOutputStream()
        assertThrows(IllegalStateException::class.java) {
            readMtpPacket(17, operation, out, {}) { bytes, count -> source.read(bytes, 0, count) }
        }
        assertEquals(0, out.size())
    }

    @Test fun cancelDuringFullObjectReadDoesNotConsumeNextBuffer() {
        val source = packet()
        val out = ByteArrayOutputStream()
        var reads = 0
        assertThrows(CancellationException::class.java) {
            readMtpPacket(17, operation, out, {
                if (out.size() > 0) throw CancellationException()
            }) { bytes, count ->
                reads++
                source.read(bytes, 0, count)
            }
        }
        assertEquals(1, reads)
        assertTrue(out.size() in 1 until photo.size)
    }

    @Test fun incompletePacketFailsOnDisconnect() {
        val source = packet()
        assertThrows(UsbTransportException::class.java) {
            readMtpPacket(17, operation, ByteArrayOutputStream(), {}) { bytes, count ->
                if (source.available() < photo.size) -1 else source.read(bytes, 0, count)
            }
        }
    }
}
