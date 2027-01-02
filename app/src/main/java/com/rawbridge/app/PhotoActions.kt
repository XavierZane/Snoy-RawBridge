package com.rawbridge.app

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.widget.Toast
import com.rawbridge.backend.storage.StoragePolicyPlanner
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun originalShareIntent(uri: Uri, fileName: String): Intent {
    require(uri.scheme == "content" && !uri.authority.isNullOrBlank())
    return Intent(Intent.ACTION_SEND).apply {
        type = when (fileName.substringAfterLast('.').lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "arw" -> "image/x-sony-arw"
            "dng" -> "image/x-adobe-dng"
            else -> "image/*"
        }
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("原片", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
}

internal fun directoryIntent(relativePath: String): Intent {
    val uri = DocumentsContract.buildDocumentUri(
        "com.android.externalstorage.documents", "primary:$relativePath",
    )
    // The file manager uses its own directory access. Never grant an entire tree.
    return Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
        putExtra(DocumentsContract.EXTRA_INITIAL_URI, uri)
    }
}

internal suspend fun openExportFolder(context: Context, saveRoot: String) {
    val root = StoragePolicyPlanner.normalizeSaveRoot(saveRoot)
    val path = withContext(Dispatchers.IO) {
        val storage = Environment.getExternalStorageDirectory()
        val folder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            File(storage, root)
        } else {
            val pictures = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                ?: return@withContext null
            File(pictures, (root + "/").removePrefix("Pictures/").trim('/'))
        }
        try {
            if (folder.isDirectory || folder.mkdirs()) folder.relativeTo(storage).path else null
        } catch (_: SecurityException) {
            null
        }
    }
    if (path == null) {
        Toast.makeText(context, "无法打开 $root，请先导出照片或检查保存目录", Toast.LENGTH_LONG).show()
        return
    }
    val view = directoryIntent(path)
    if (!context.launchChooser(view, "打开文件夹")) {
        Toast.makeText(context, "无法直接打开，请在文件管理器中查看 $path", Toast.LENGTH_LONG).show()
    }
}

internal fun Context.launchChooser(target: Intent, title: String): Boolean = try {
    if (target.resolveActivity(packageManager) == null) false else {
        startActivity(Intent.createChooser(target, title))
        true
    }
} catch (_: android.content.ActivityNotFoundException) {
    false
} catch (_: SecurityException) {
    false
}
