package com.replay.data.di

import android.content.Context
import androidx.room.Room
import com.replay.data.db.CaseDao
import com.replay.data.db.ReplayDatabase
import com.replay.data.db.RoomRunRepository
import com.replay.data.db.RoomSuiteRepository
import com.replay.data.db.RoomTestCaseRepository
import com.replay.data.db.ExplorationDao
import com.replay.data.db.RoomExplorationRepository
import com.replay.data.db.RunDao
import com.replay.data.db.SuiteDao
import com.replay.data.vault.DataStoreCredentialVault
import com.replay.data.screenshot.FileScreenshotStore
import com.replay.domain.port.CredentialVault
import com.replay.domain.port.RunRepository
import com.replay.domain.port.ExplorationRepository
import com.replay.domain.port.ScreenshotStore
import com.replay.domain.port.SuiteRepository
import com.replay.domain.port.TestCaseRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * `:data`'s own wiring.
 *
 * The database and its DAOs are internal to this module — nothing outside it should be able to reach
 * a Room type — so the bindings live here rather than in `:app`. What `:app` sees is the same set of
 * `:domain` ports it saw when these were fixtures.
 */
@Module
@InstallIn(SingletonComponent::class)
internal abstract class DataBindingsModule {

    @Binds
    @Singleton
    abstract fun testCases(impl: RoomTestCaseRepository): TestCaseRepository

    @Binds
    @Singleton
    abstract fun suites(impl: RoomSuiteRepository): SuiteRepository

    @Binds
    @Singleton
    abstract fun runs(impl: RoomRunRepository): RunRepository

    @Binds
    @Singleton
    abstract fun vault(impl: DataStoreCredentialVault): CredentialVault

    @Binds
    @Singleton
    abstract fun screenshots(impl: FileScreenshotStore): ScreenshotStore

    @Binds
    @Singleton
    abstract fun explorations(impl: RoomExplorationRepository): ExplorationRepository
}

@Module
@InstallIn(SingletonComponent::class)
internal object DatabaseModule {

    @Provides
    @Singleton
    fun database(@ApplicationContext context: Context): ReplayDatabase =
        Room.databaseBuilder(context, ReplayDatabase::class.java, ReplayDatabase.NAME)
            // No fallbackToDestructiveMigration: the database is a QA engineer's entire body of
            // recorded work and the only other copy is whatever they remembered to export.
            .addMigrations(ReplayDatabase.MIGRATION_1_2)
            .build()

    @Provides fun cases(database: ReplayDatabase): CaseDao = database.cases()

    @Provides fun suites(database: ReplayDatabase): SuiteDao = database.suites()

    @Provides fun runs(database: ReplayDatabase): RunDao = database.runs()

    @Provides fun explorations(database: ReplayDatabase): ExplorationDao = database.explorations()
}
