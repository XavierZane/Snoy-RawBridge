package com.rawbridge.backend.platform.usb

import java.io.File
import java.io.IOException
import java.util.UUID

/** Private disk cache. Access from the engine's IO dispatcher under its session mutex. */
internal class PreviewCache(cacheDir: File) {
    private val root = File(cacheDir, "rawbridge")
    private var directory: File? = null

    // A new directory after a clear also invalidates file URIs held by image loaders.
    private fun directory(): File {
        directory?.takeIf { it.isDirectory }?.let { return it }
        val dir = root.listFiles()?.firstOrNull { it.isDirectory && it.name.startsWith(PREFIX) }
            ?: File(root, PREFIX + UUID.randomUUID())
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("无法创建缩略图缓存目录")
        directory = dir
        return dir
    }

    fun getOrLoad(
        camera: String,
        storage: Int,
        name: String,
        orientation: (() -> Int?)? = null,
        read: () -> ByteArray?,
    ): File? {
        // Camera handles are temporary. Never use a camera-provided name as a path.
        val key = UUID.nameUUIDFromBytes("$camera:$storage:$name".toByteArray())
        val original = File(directory(), "$key.jpg")
        val tagged = File(original.parentFile, "$key.exif.jpg")
        if (tagged.isFile && tagged.length() > 0L) return tagged
        val cached = original.isFile && original.length() > 0L
        if (cached && orientation == null) return original
        val jpeg = if (cached) original.readBytes() else read()?.takeIf { it.isNotEmpty() } ?: return null
        val embedded = previewOrientation(jpeg)
        val tag = if (embedded == null && jpeg.isJpeg()) orientation?.invoke() else null
        val target = if (tag != null || embedded != null) tagged else original
        if (cached && target == original) return original
        val bytes = if (tag != null) jpeg.withPreviewOrientation(tag) else jpeg
        val temp = File(target.parentFile, "$key.tmp")
        try {
            temp.writeBytes(bytes)
            if (!temp.renameTo(target)) throw IOException("无法写入缩略图缓存")
            if (cached) original.delete()
        } finally {
            temp.delete()
        }
        return target
    }

    private fun previewDirectories(): List<File> = root.listFiles().orEmpty().mapNotNull { dir ->
        when {
            dir.name.startsWith(PREFIX) -> dir
            dir.name.startsWith("session-") -> File(dir, "thumbnails") // Previous app versions.
            else -> null
        }
    }

    fun sizeBytes(): Long = previewDirectories().sumOf { dir ->
        dir.listFiles().orEmpty().sumOf { it.length() }
    }

    fun clear(): Boolean {
        directory = null
        var success = true
        for (dir in previewDirectories()) {
            if (dir.exists() && !dir.deleteRecursively()) success = false
            if (dir.name == "thumbnails") dir.parentFile?.delete() // Only removes empty legacy folders.
        }
        return success
    }

    private companion object {
        const val PREFIX = "previews-v1-"
    }
}
