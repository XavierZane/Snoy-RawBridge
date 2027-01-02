package com.rawbridge.backend.history.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        TransferSessionEntity::class,
        TransferFileRecordEntity::class,
    ],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
    exportSchema = true,
)
abstract class TransferDatabase : RoomDatabase() {
    abstract fun historyDao(): TransferHistoryDao
}
