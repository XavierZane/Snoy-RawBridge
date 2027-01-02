package com.rawbridge.backend.storage

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import com.rawbridge.backend.debug.UsbDebugLogger
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class MediaStoreIncomingFileStore(
    private val appContext: Context,
) : IncomingFileStore {
    override suspend fun saveIncomingFile(
        request: SaveIncomingFileRequest,
        source: InputStream,
        expectedBytes: Long,
        checkActive: () -> Unit,
    ): SavedIncomingFile = withContext(Dispatchers.IO) {
        val fileType = StoragePolicyPlanner.detectFileType(request.originalFileName)
        val relativePath = StoragePolicyPlanner.buildRelativePath(
            settings = request.settings,
            fileType = fileType,
            receivedAt = request.receivedAt,
        )

        checkActive()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStore(request, source, relativePath, fileType, expectedBytes, checkActive)
        } else {
            saveLegacyFallback(request, source, relativePath, fileType, expectedBytes, checkActive)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun saveWithMediaStore(
        request: SaveIncomingFileRequest,
        source: InputStream,
        relativePath: String,
        fileType: StoredFileType,
        byteCount: Long,
        checkActive: () -> Unit,
    ): SavedIncomingFile {
        val resolver = appContext.contentResolver
        val collection = mediaStoreCollection(relativePath, fileType)
        val displayName = StoragePolicyPlanner.resolveConflict(
            originalFileName = request.originalFileName,
            nameExists = { candidate ->
                resolver.query(
                    collection,
                    arrayOf(MediaStore.MediaColumns._ID),
                    "${MediaStore.MediaColumns.RELATIVE_PATH} = ? AND ${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
                    arrayOf(relativePath, candidate),
                    null,
                )?.use { cursor -> cursor.count > 0 } ?: false
            },
            receivedAt = request.receivedAt,
        )

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, request.mimeType ?: defaultMimeType(fileType))
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val uri = resolver.insert(collection, values)
            ?: throw IOException("MediaStore 插入失败，目标目录可能无效。")
        UsbDebugLogger.d(
            DebugTag,
            "save incoming file mediastore-inserted name=$displayName relativePath=$relativePath uri=$uri",
        )

        try {
            resolver.openOutputStream(uri, "w")?.use { output ->
                copyVerified(source, output, byteCount, checkActive)
            } ?: throw IOException("无法打开 MediaStore 输出流。")

            checkActive()
            resolver.openFileDescriptor(uri, "r")?.use { descriptor ->
                val actual = descriptor.statSize
                if (actual >= 0 && actual != byteCount) throw IOException("保存后的文件大小不符")
            }
            checkActive()
            val published = resolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null,
            )
            if (published != 1) throw IOException("无法发布已保存的文件")
            UsbDebugLogger.d(
                DebugTag,
                "save incoming file mediastore-success name=$displayName bytes=$byteCount uri=$uri",
            )
        } catch (error: Throwable) {
            UsbDebugLogger.e(
                DebugTag,
                "save incoming file mediastore-failed name=$displayName uri=$uri",
                error,
            )
            resolver.delete(uri, null, null)
            throw error
        }

        return SavedIncomingFile(
            displayName = displayName,
            relativePath = relativePath,
            contentUri = uri.toString(),
            sizeBytes = byteCount,
            fileType = fileType,
        )
    }

    private fun saveLegacyFallback(
        request: SaveIncomingFileRequest,
        source: InputStream,
        relativePath: String,
        fileType: StoredFileType,
        byteCount: Long,
        checkActive: () -> Unit,
    ): SavedIncomingFile {
        val root = appContext.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            ?: throw IOException("无法访问应用外部图片目录。")
        val targetDirectory = File(root, relativePath.removePrefix("Pictures/").trim('/'))
        if (!targetDirectory.exists() && !targetDirectory.mkdirs()) {
            throw IOException("无法创建目标目录: ${targetDirectory.absolutePath}")
        }

        val displayName = StoragePolicyPlanner.resolveConflict(
            originalFileName = request.originalFileName,
            nameExists = { candidate -> File(targetDirectory, candidate).exists() },
            receivedAt = request.receivedAt,
        )

        val targetFile = File(targetDirectory, displayName)
        if (!targetFile.createNewFile()) throw IOException("目标文件已存在")
        try {
            targetFile.outputStream().use { copyVerified(source, it, byteCount, checkActive) }
            if (targetFile.length() != byteCount) throw IOException("保存后的文件大小不符")
            checkActive()
        } catch (error: Throwable) {
            targetFile.delete()
            throw error
        }
        MediaScannerConnection.scanFile(
            appContext,
            arrayOf(targetFile.absolutePath),
            arrayOf(request.mimeType ?: defaultMimeType(fileType)),
            null,
        )
        UsbDebugLogger.d(
            DebugTag,
            "save incoming file legacy-success name=$displayName path=${targetFile.absolutePath} bytes=$byteCount",
        )

        return SavedIncomingFile(
            displayName = displayName,
            relativePath = targetDirectory.absolutePath,
            contentUri = FileProvider.getUriForFile(
                appContext, "${appContext.packageName}.originals", targetFile,
            ).toString(),
            sizeBytes = byteCount,
            fileType = fileType,
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun mediaStoreCollection(relativePath: String, fileType: StoredFileType): Uri {
        // Android rejects inserts into Pictures via Files, including Sony ARW originals.
        return if (StoragePolicyPlanner.useImageCollection(relativePath, fileType)) {
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
    }

    private fun defaultMimeType(fileType: StoredFileType): String {
        return when (fileType) {
            StoredFileType.JPEG -> "image/jpeg"
            StoredFileType.RAW -> "image/x-sony-arw"
            StoredFileType.OTHER -> "application/octet-stream"
        }
    }

    private companion object {
        private const val DebugTag = "RawBridgeUsbDebug"
    }
}
