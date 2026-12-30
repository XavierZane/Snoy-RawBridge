package com.rawbridge.backend.platform.usb

import java.io.OutputStream
import kotlin.math.min

internal const val PartialChunkSize = 512 * 1024

internal class UsbTransportException(message: String) : IllegalStateException(message)

internal data class MtpPacket(val header: MtpContainerHeader, val payload: ByteArray)

internal fun readMtpPacket(
    transactionId: Int,
    operationCode: Int,
    destination: OutputStream?,
    checkActive: () -> Unit,
    bulkRead: (ByteArray, Int) -> Int,
): MtpPacket {
    val buffer = ByteArray(16 * 1024)
    fun read(count: Int): Int {
        checkActive()
        val n = bulkRead(buffer, count)
        checkActive()
        if (n !in 1..count) throw UsbTransportException("USB bulk in 读取失败，actual=$n")
        return n
    }

    val first = read(buffer.size)
    if (first < 12) throw UsbTransportException("USB bulk in 报文头不完整")
    val header = UsbBulkMtpProtocol.parseContainerHeader(buffer)
    val isData = header.type == UsbBulkMtpProtocol.ContainerTypeData
    if (header.type != UsbBulkMtpProtocol.ContainerTypeEvent) {
        check(header.transactionId == transactionId) { "MTP 事务编号不匹配" }
        check(!isData || header.code == operationCode) { "MTP 数据操作码不匹配" }
    }
    val size = header.length - 12
    require(first <= header.length) { "MTP 报文超出声明长度" }
    // GetObject can be tens of MB. Stream it straight into the staging file.
    val stream = destination.takeIf { isData }
    if (stream == null) {
        // Only metadata, thumbnails, response parameters and partial reads are buffered.
        val maxPayload = when {
            !isData -> 5 * Int.SIZE_BYTES
            operationCode == UsbBulkMtpProtocol.OperationGetPartialObject ||
                operationCode == UsbBulkMtpProtocol.OperationGetPartialObject64 -> PartialChunkSize
            else -> 32 * 1024 * 1024
        }
        require(size <= maxPayload) { "MTP 数据超过接收上限" }
    }
    val payload = if (stream == null) ByteArray(size) else byteArrayOf()
    var copied = 0
    fun consume(offset: Int, count: Int) {
        if (stream != null) stream.write(buffer, offset, count)
        else buffer.copyInto(payload, copied, offset, offset + count)
        copied += count
    }
    consume(12, first - 12)
    while (copied < size) consume(0, read(min(buffer.size, size - copied)))
    return MtpPacket(header, payload)
}
