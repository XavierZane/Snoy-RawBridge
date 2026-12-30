package com.rawbridge.app

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.rawbridge.backend.history.db.TransferDatabase
import com.rawbridge.backend.history.db.TransferFileRecordEntity
import com.rawbridge.backend.history.db.TransferSessionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferHistoryTest {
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
