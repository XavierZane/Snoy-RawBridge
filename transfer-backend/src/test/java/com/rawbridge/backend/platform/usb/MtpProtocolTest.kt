package com.rawbridge.backend.platform.usb

import org.junit.Assert.*
import org.junit.Test

class MtpProtocolTest {
    private val protocol = UsbBulkMtpProtocol

    @Test fun commandRoundTrip() {
        val command = protocol.buildCommandContainer(0x1009, 7, intArrayOf(42))
        assertEquals(MtpContainerHeader(16, 1, 0x1009, 7), protocol.parseContainerHeader(command))
        assertArrayEquals(intArrayOf(42), protocol.parseResponseParameters(command.copyOfRange(12, 16)))
    }

    @Test fun rejectsMisalignedResponse() {
        assertThrows(IllegalArgumentException::class.java) {
            protocol.parseResponseParameters(ByteArray(5))
        }
    }

    @Test fun rejectsInvalidLength() {
        assertThrows(IllegalArgumentException::class.java) {
            protocol.parseContainerHeader(ByteArray(12))
        }
    }

    @Test fun storageIdsPreserveUnsignedBits() {
        assertArrayEquals(intArrayOf(-1), protocol.parseStorageIds(byteArrayOf(1,0,0,0,-1,-1,-1,-1)))
    }
}
