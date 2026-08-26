package com.replay.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Replay's only database.
 *
 * No `fallbackToDestructiveMigration` anywhere: a destroyed database is a QA engineer's entire body
 * of recorded work, and with no backend the only other copy is whatever they remembered to export.
 * Every schema change gets a real migration, starting from version 1.
 */
@Database(
    entities = [CaseEntity::class, SuiteEntity::class, RunEntity::class],
    version = 1,
    exportSchema = true,
)
internal abstract class ReplayDatabase : RoomDatabase() {
    abstract fun cases(): CaseDao
    abstract fun suites(): SuiteDao
    abstract fun runs(): RunDao

    companion object {
        const val NAME = "replay.db"
    }
}
