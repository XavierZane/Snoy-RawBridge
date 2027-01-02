package com.rawbridge.backend.history

import com.rawbridge.backend.history.db.TransferFileRecordEntity
import com.rawbridge.backend.history.db.TransferHistoryDao
import com.rawbridge.backend.history.db.TransferSessionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

internal class RoomTransferHistoryRepository(
    private val historyDao: TransferHistoryDao,
) : TransferHistoryRepository {
    override fun observeRecentSessions(limit: Int): Flow<List<TransferSession>> {
        return historyDao.observeRecentSessions(limit).map { rows ->
            rows.map { entity ->
                TransferSession(
                    sessionId = entity.sessionId,
                    protocolLabel = entity.protocolLabel,
                    status = SessionLifecycleStatus.valueOf(entity.status),
                    targetDirectory = entity.targetDirectory,
                    startedAtEpochMillis = entity.startedAtEpochMillis,
                    finishedAtEpochMillis = entity.finishedAtEpochMillis,
                    totalCount = entity.totalCount,
                    successCount = entity.successCount,
                    failedCount = entity.failedCount,
                    totalBytes = entity.totalBytes,
                    lastErrorMessage = entity.lastErrorMessage,
                )
            }
        }
    }

    override fun observeRecentRecords(limit: Int): Flow<List<TransferFileRecord>> {
        return historyDao.observeRecentRecords(limit).map { rows ->
            rows.map { entity ->
                TransferFileRecord(
                    recordId = entity.recordId,
                    sessionId = entity.sessionId,
                    originalFileName = entity.originalFileName,
                    savedFileName = entity.savedFileName,
                    fileType = com.rawbridge.backend.storage.StoredFileType.valueOf(entity.fileType),
                    status = TransferRecordStatus.valueOf(entity.status),
                    sizeBytes = entity.sizeBytes,
                    savedPath = entity.savedPath,
                    errorMessage = entity.errorMessage,
                    receivedAtEpochMillis = entity.receivedAtEpochMillis,
                    action = ExportAction.valueOf(entity.action),
                )
            }
        }
    }

    override suspend fun upsertSession(session: TransferSession) {
        historyDao.upsertSession(session.toEntity())
    }

    private fun TransferSession.toEntity() = TransferSessionEntity(
        sessionId = sessionId,
        protocolLabel = protocolLabel,
        status = status.name,
        targetDirectory = targetDirectory,
        startedAtEpochMillis = startedAtEpochMillis,
        finishedAtEpochMillis = finishedAtEpochMillis,
        totalCount = totalCount,
        successCount = successCount,
        failedCount = failedCount,
        totalBytes = totalBytes,
        lastErrorMessage = lastErrorMessage,
    )

    override suspend fun finishSession(
        sessionId: String,
        status: SessionLifecycleStatus,
        totalCount: Int,
        successCount: Int,
        failedCount: Int,
        totalBytes: Long,
        finishedAtEpochMillis: Long,
        lastErrorMessage: String?,
    ) {
        historyDao.finishSession(
            sessionId = sessionId,
            status = status.name,
            totalCount = totalCount,
            successCount = successCount,
            failedCount = failedCount,
            totalBytes = totalBytes,
            finishedAtEpochMillis = finishedAtEpochMillis,
            lastErrorMessage = lastErrorMessage,
        )
    }

    override suspend fun recordProgress(session: TransferSession, record: TransferFileRecord) {
        historyDao.recordProgress(
            session.toEntity(),
            TransferFileRecordEntity(
                recordId = record.recordId,
                sessionId = record.sessionId,
                originalFileName = record.originalFileName,
                savedFileName = record.savedFileName,
                fileType = record.fileType.name,
                status = record.status.name,
                sizeBytes = record.sizeBytes,
                savedPath = record.savedPath,
                errorMessage = record.errorMessage,
                receivedAtEpochMillis = record.receivedAtEpochMillis,
                action = record.action.name,
            ),
        )
    }

    override suspend fun markShareRequested(sessionId: String) {
        historyDao.markShareRequested(sessionId)
    }

    override suspend fun clearAll() {
        historyDao.clearAllHistory()
    }
}
