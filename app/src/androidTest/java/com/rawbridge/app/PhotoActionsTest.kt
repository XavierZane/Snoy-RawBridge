package com.rawbridge.app

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.IntentCompat
import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoActionsTest {
    @Test fun opensTheConfiguredRootWithoutGrantingTheDirectory() {
        val path = "DCIM/测试 & RAW"
        val view = directoryIntent(path)
        assertEquals(Intent.ACTION_VIEW, view.action)
        assertEquals(DocumentsContract.Document.MIME_TYPE_DIR, view.type)
        assertEquals("primary:$path", DocumentsContract.getDocumentId(view.data!!))
        assertEquals(view.data, IntentCompat.getParcelableExtra(view, DocumentsContract.EXTRA_INITIAL_URI, Uri::class.java))
        assertEquals(0, view.flags)
    }

    @Test fun sendsOnlyTheSavedOriginalWithReadAccess() {
        val uri = Uri.parse("content://media/external_primary/images/media/42")
        for ((file, mime) in mapOf("photo.jpeg" to "image/jpeg", "raw.ARW" to "image/x-sony-arw", "a.DNG" to "image/x-adobe-dng")) {
            val send = originalShareIntent(uri, file)
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals(mime, send.type)
            assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags)
            assertEquals(uri, IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
            assertEquals(1, send.clipData!!.itemCount)
            assertEquals(uri, send.clipData!!.getItemAt(0).uri)
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun neverSharesAFilePath() {
        originalShareIntent(Uri.parse("file:///private/staging.part"), "DSC.ARW")
    }
}
