package com.rawbridge.backend.platform.usb

import java.nio.ByteBuffer
import java.nio.ByteOrder

private const val SOI = 0xffd8
private const val APP1 = 0xffe1
private const val EXIF = 0x45786966
private const val ORIENTATION = 0x0112

internal fun ByteArray.isJpeg() = size >= 2 && this[0] == (-1).toByte() && this[1] == 0xd8.toByte()

/** Read just IFD0 in a bounded TIFF/ARW or JPEG prefix. Never follow image data offsets. */
internal fun previewOrientation(bytes: ByteArray): Int? {
    val data = ByteBuffer.wrap(bytes)
    fun short(at: Int) = data.getShort(at).toInt() and 0xffff
    var start = 0
    var end = bytes.size
    if (bytes.isJpeg()) {
        var marker = 2
        while (marker <= end - 4) {
            val type = short(marker)
            val length = short(marker + 2)
            if (type !in 0xff00..0xffff || type == 0xffda || type == 0xffd9 || length < 2) return null
            if (type == APP1 && length >= 8 && marker <= end - 10 &&
                data.getInt(marker + 4) == EXIF && short(marker + 8) == 0
            ) {
                start = marker + 10
                end = minOf(end, marker + 2 + length)
                break
            }
            marker += 2 + length
        }
        if (start == 0) return null
    }
    if (end - start < 8) return null
    when (short(start)) {
        0x4949 -> data.order(ByteOrder.LITTLE_ENDIAN)
        0x4d4d -> data.order(ByteOrder.BIG_ENDIAN)
        else -> return null
    }
    if (short(start + 2) != 42) return null
    val offset = data.getInt(start + 4)
    if (offset !in 8..(end - start - 2)) return null
    val directory = start + offset
    val count = minOf(short(directory), (end - directory - 2) / 12)
    repeat(count) { index ->
        val entry = directory + 2 + index * 12
        if (short(entry) == ORIENTATION && short(entry + 2) == 3 && data.getInt(entry + 4) == 1) {
            return short(entry + 8).takeIf { it in 1..8 }
        }
    }
    return null
}

/** Add a single EXIF tag to the cached JPEG without decoding or recompressing its pixels. */
internal fun ByteArray.withPreviewOrientation(orientation: Int): ByteArray {
    require(isJpeg() && orientation in 1..8)
    return ByteBuffer.allocate(size + 36).apply {
        putShort(SOI.toShort())
        putShort(APP1.toShort()).putShort(34).putInt(EXIF).putShort(0)
        putShort(0x4d4d).putShort(42).putInt(8)
        putShort(1).putShort(ORIENTATION.toShort()).putShort(3).putInt(1)
        putShort(orientation.toShort()).putShort(0).putInt(0)
        put(this@withPreviewOrientation, 2, size - 2)
    }.array()
}
