package com.replay.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/**
 * Replay's only database.
 *
 * No `fallbackToDestructiveMigration` anywhere: a destroyed database is a QA engineer's entire body
 * of recorded work, and with no backend the only other copy is whatever they remembered to export.
 * Every schema change gets a real migration, starting from version 1.
 */
@Database(
    entities = [CaseEntity::class, SuiteEntity::class, RunEntity::class, ExplorationEntity::class],
    version = 2,
    exportSchema = true,
)
internal abstract class ReplayDatabase : RoomDatabase() {
    abstract fun cases(): CaseDao
    abstract fun suites(): SuiteDao
    abstract fun runs(): RunDao
    abstract fun explorations(): ExplorationDao

    companion object {
        const val NAME = "replay.db"

        /**
         * Adds the crawl-report table (M8). Purely additive, so nothing recorded before this version
         * is touched — which is the only kind of migration worth writing when the database holds a
         * QA engineer's entire body of work and the only other copy is whatever they exported.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `explorations` (
                        `id` TEXT NOT NULL,
                        `package_name` TEXT NOT NULL,
                        `app_label` TEXT NOT NULL,
                        `started_at` INTEGER NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        `screens_visited` INTEGER NOT NULL,
                        `elements_pressed` INTEGER NOT NULL,
                        `findings_json` TEXT NOT NULL,
                        `skipped_json` TEXT NOT NULL,
                        `ended_because` TEXT NOT NULL,
                        `device_model` TEXT NOT NULL,
                        `device_release` TEXT NOT NULL,
                        `device_width_px` INTEGER NOT NULL,
                        `device_height_px` INTEGER NOT NULL,
                        `device_density_dpi` INTEGER NOT NULL,
                        `device_locale` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent(),
                )
            }
        }
    }
}
