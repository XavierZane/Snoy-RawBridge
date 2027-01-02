package com.rawbridge.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.rawbridge.backend.history.db.TransferDatabase
import com.rawbridge.backend.history.db.TransferFileRecordEntity
import com.rawbridge.backend.history.db.TransferSessionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferHistoryTest {
    @Test fun upgradingKeepsExistingHistoryAndDefaultsToExport() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val schema = instrumentation.context.assets.open("${TransferDatabase::class.java.name}/1.json")
            .bufferedReader().use { JSONObject(it.readText()).getJSONObject("database") }
        val name = "history-upgrade-${System.nanoTime()}.db"
        try {
            context.openOrCreateDatabase(name, 0, null).use { old ->
                val tables = schema.getJSONArray("entities")
                for (i in 0 until tables.length()) {
                    val table = tables.getJSONObject(i)
                    fun create(sql: String) = old.execSQL(sql.replace("\${TABLE_NAME}", table.getString("tableName")))
                    create(table.getString("createSql"))
                    val indices = table.optJSONArray("indices") ?: continue
                    for (j in 0 until indices.length()) create(indices.getJSONObject(j).getString("createSql"))
                }
                old.execSQL("INSERT INTO transfer_session VALUES ('s','USB MTP','Completed','Pictures',1,3,1,1,0,42,NULL)")
                old.execSQL("INSERT INTO transfer_file_record VALUES ('f','s','a.ARW','a.ARW','RAW','Success',42,'Pictures/a.ARW',NULL,2)")
                old.version = 1
            }
            val db = Room.databaseBuilder(context, TransferDatabase::class.java, name).build()
            try {
                val record = db.historyDao().observeRecentRecords(100).first().single()
                assertEquals("Export", record.action)
                assertEquals("Pictures/a.ARW", record.savedPath)
                assertEquals("s", db.historyDao().observeRecentSessions(1).first().single().sessionId)
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    @Test fun progressAndCompletionPreserveEveryFileUntilHistoryIsCleared() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, TransferDatabase::class.java).build()
        try {
            val dao = db.historyDao()
            val batch = TransferSessionEntity(
                sessionId = "batch", protocolLabel = "USB MTP", status = "Running",
                targetDirectory = "Pictures", startedAtEpochMillis = 1, finishedAtEpochMillis = null,
                totalCount = 2, successCount = 0, failedCount = 0, totalBytes = 0, lastErrorMessage = null,
            )
            val success = TransferFileRecordEntity(
                recordId = "first", sessionId = batch.sessionId, originalFileName = "a.ARW",
                savedFileName = "a.ARW", fileType = "RAW", status = "Success", sizeBytes = 42,
                savedPath = "Pictures/a.ARW", errorMessage = null, receivedAtEpochMillis = 2,
                action = "Save",
            )
            val failure = success.copy(
                recordId = "second", originalFileName = "b.JPG", savedFileName = "b.JPG",
                fileType = "JPEG", status = "Failed", sizeBytes = 0, savedPath = null,
                errorMessage = "Disconnected", receivedAtEpochMillis = 3,
            )
            dao.upsertSession(batch)
            val progress = batch.copy(successCount = 1, totalBytes = 42)
            dao.recordProgress(progress, success)
            assertEquals(listOf(success), dao.observeRecentRecords(100).first())
            val last = progress.copy(failedCount = 1, lastErrorMessage = failure.errorMessage)
            dao.recordProgress(last, failure)
            dao.upsertSession(last)
            assertEquals(last, dao.observeRecentSessions(1).first().single())
            dao.finishSession(batch.sessionId, "Completed", 2, 1, 1, 42, 4, failure.errorMessage)
            assertEquals(listOf(failure, success), dao.observeRecentRecords(100).first())
            dao.markShareRequested(batch.sessionId)
            dao.markShareRequested(batch.sessionId)
            assertEquals(listOf(failure, success.copy(action = "SaveAndShare")), dao.observeRecentRecords(100).first())
            assertEquals(last.copy(status = "Completed", finishedAtEpochMillis = 4),
                dao.observeRecentSessions(1).first().single())
            dao.clearAllHistory()
            assertTrue(dao.observeRecentRecords(100).first().isEmpty())
            assertTrue(dao.observeRecentSessions(1).first().isEmpty())
        } finally {
            db.close()
        }
    }
}
