package com.rawbridge.backend.platform.usb

import com.rawbridge.backend.storage.StoredFileType
import java.util.TreeSet

/** Session-local index. All mutations are serialized by the engine's session mutex. */
internal class CameraCatalog {
    private data class PreviewKey(val storage: Int, val parent: Int, val stem: String)

    // Some Sony virtual folders repeat the last valid descriptor for missing handles.
    private data class FileKey(val storage: Int, val parent: Int, val name: String, val size: Long, val date: Long)
    private val files = hashSetOf<FileKey>()
    private val order = TreeSet(compareByDescending<UsbCameraCatalogItem> { it.capturedAtEpochMillis }
        .thenBy { it.id })
    private val items = hashMapOf<String, UsbCameraCatalogItem>()
    private val rawKeys = hashMapOf<String, PreviewKey>()
    private val jpegIds = hashMapOf<PreviewKey, String>()
    private val attempted = hashSetOf<String>()

    val size get() = items.size

    fun add(item: UsbCameraCatalogItem, parent: Int) {
        val identity = FileKey(item.storageId, parent, item.fileName, item.sizeBytes, item.capturedAtEpochMillis)
        if (item.id in items || !files.add(identity)) return
        items[item.id] = item
        order.add(item)
        val key = PreviewKey(item.storageId, parent, item.fileName.substringBeforeLast('.').lowercase())
        when (item.fileType) {
            StoredFileType.JPEG -> jpegIds[key] = item.id
            StoredFileType.RAW -> rawKeys[item.id] = key
            else -> Unit
        }
    }

    fun snapshot(): List<UsbCameraCatalogItem> = order.map { items.getValue(it.id) }

    fun clearPreviews() {
        attempted.clear()
        items.replaceAll { _, item -> item.copy(thumbnailUri = null, previewSourceLabel = "待加载") }
    }

    fun resolve(id: String, read: (UsbCameraCatalogItem) -> String?): Boolean {
        val item = items[id] ?: return false
        var changed = false
        fun load(source: UsbCameraCatalogItem): String? {
            if (source.id in attempted) return source.thumbnailUri
            val uri = read(source)
            attempted.add(source.id)
            items[source.id] = source.copy(
                thumbnailUri = uri,
                previewSourceLabel = when {
                    uri == null -> "无预览"
                    source.fileType == StoredFileType.RAW -> "RAW 内嵌预览"
                    else -> "JPEG 缩略图"
                },
            )
            changed = true
            return uri
        }
        val jpeg = rawKeys[id]?.let { jpegIds[it] }?.let { items[it] }
        val uri = jpeg?.let { load(it) }
        if (uri == null) {
            load(item)
        } else if (item.thumbnailUri != uri) {
            items[id] = item.copy(thumbnailUri = uri, previewSourceLabel = "配套 JPEG 预览")
            changed = true
        }
        return changed
    }
}
