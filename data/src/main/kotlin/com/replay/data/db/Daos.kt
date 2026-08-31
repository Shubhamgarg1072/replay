package com.replay.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
internal interface CaseDao {

    /** Newest first: a QA engineer's next action is almost always on what they just recorded. */
    @Query("SELECT * FROM cases ORDER BY created_at DESC")
    fun observeAll(): Flow<List<CaseEntity>>

    @Query("SELECT * FROM cases WHERE id = :id")
    fun observeById(id: String): Flow<CaseEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(case: CaseEntity)

    @Query("DELETE FROM cases WHERE id IN (:ids)")
    suspend fun delete(ids: Set<String>)

    /**
     * Steps are replaced wholesale, which is the only way they are ever edited — see the note on
     * [CaseEntity] about why they are a column rather than a table.
     */
    @Query("UPDATE cases SET steps_json = :stepsJson WHERE id = :id")
    suspend fun replaceSteps(id: String, stepsJson: String)

    @Query("UPDATE cases SET last_exported_at = :atEpochMs WHERE id IN (:ids)")
    suspend fun markExported(ids: Set<String>, atEpochMs: Long)
}

@Dao
internal interface SuiteDao {

    @Query("SELECT * FROM suites ORDER BY name")
    fun observeAll(): Flow<List<SuiteEntity>>

    @Query("SELECT * FROM suites WHERE id = :id")
    fun observeById(id: String): Flow<SuiteEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(suite: SuiteEntity)

    @Query("DELETE FROM suites WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
internal interface RunDao {

    @Query("SELECT * FROM runs ORDER BY started_at DESC")
    fun observeAll(): Flow<List<RunEntity>>

    @Query("SELECT * FROM runs WHERE id = :id")
    fun observeById(id: String): Flow<RunEntity?>

    @Query(
        "SELECT * FROM runs WHERE target_kind = 'case' AND target_id = :caseId " +
            "ORDER BY started_at DESC LIMIT 1",
    )
    fun observeLatestForCase(caseId: String): Flow<RunEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(run: RunEntity)
}

@Dao
internal interface ExplorationDao {

    @Query("SELECT * FROM explorations ORDER BY started_at DESC")
    fun observeAll(): Flow<List<ExplorationEntity>>

    @Query("SELECT * FROM explorations WHERE id = :id")
    fun observeById(id: String): Flow<ExplorationEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(report: ExplorationEntity)
}
