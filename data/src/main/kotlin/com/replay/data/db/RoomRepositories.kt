package com.replay.data.db

import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.CaseId
import com.replay.domain.model.RunId
import com.replay.domain.model.RunResult
import com.replay.domain.model.Step
import com.replay.domain.model.Suite
import com.replay.domain.model.SuiteId
import com.replay.domain.model.TestCase
import com.replay.domain.port.RunRepository
import com.replay.domain.port.SuiteRepository
import com.replay.domain.port.ScreenshotStore
import com.replay.domain.port.TestCaseRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The `:domain` ports, over Room.
 *
 * These replace the fixture-backed repositories the screens were built against. Because both sides
 * implement the same ports, that swap was a change to one Hilt module and nothing else — no feature
 * module knows which one it is talking to, which is the whole point of architecture rule 1.
 */
@Singleton
internal class RoomTestCaseRepository @Inject constructor(
    private val dao: CaseDao,
    private val screenshots: ScreenshotStore,
    private val dispatchers: DispatcherProvider,
) : TestCaseRepository {

    override fun observeCases(): Flow<List<TestCase>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeCase(id: CaseId): Flow<TestCase?> = dao.observeById(id.value).map { it?.toDomain() }

    override suspend fun save(case: TestCase) = withContext(dispatchers.io) {
        dao.upsert(case.toEntity(createdAtEpochMs = System.currentTimeMillis()))
    }

    /**
     * The row and the images together, because nothing else ever will.
     *
     * Screenshots live on disk with only a path in the row (see [ScreenshotStore]), so deleting the
     * row on its own orphans every image the case ever took — invisibly, and permanently, since
     * after the delete there is nothing left that names them. Files first would leave a case whose
     * thumbnails are gone if the row delete then failed; this way a failure leaves the case whole.
     */
    override suspend fun delete(ids: Set<CaseId>) = withContext(dispatchers.io) {
        dao.delete(ids.map { it.value }.toSet())
        screenshots.deleteFor(ids)
    }

    /**
     * Steps go in as one JSON document, which is also what makes this atomic: a recording that ends
     * halfway through the write leaves the previous steps, never a half-renumbered list.
     */
    override suspend fun replaceSteps(id: CaseId, steps: List<Step>) = withContext(dispatchers.io) {
        dao.replaceSteps(id.value, steps.encode())
    }
}

@Singleton
internal class RoomSuiteRepository @Inject constructor(
    private val dao: SuiteDao,
    private val dispatchers: DispatcherProvider,
) : SuiteRepository {

    override fun observeSuites(): Flow<List<Suite>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeSuite(id: SuiteId): Flow<Suite?> = dao.observeById(id.value).map { it?.toDomain() }

    override suspend fun save(suite: Suite) = withContext(dispatchers.io) { dao.upsert(suite.toEntity()) }

    override suspend fun delete(id: SuiteId) = withContext(dispatchers.io) { dao.delete(id.value) }
}

@Singleton
internal class RoomRunRepository @Inject constructor(
    private val dao: RunDao,
    private val dispatchers: DispatcherProvider,
) : RunRepository {

    override fun observeRuns(): Flow<List<RunResult>> = dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeRun(id: RunId): Flow<RunResult?> = dao.observeById(id.value).map { it?.toDomain() }

    override fun observeLatestRunFor(caseId: CaseId): Flow<RunResult?> =
        dao.observeLatestForCase(caseId.value).map { it?.toDomain() }

    /**
     * Called once per step while a run is in flight, which is what makes the progress screen a plain
     * observer of the database. Room's own change notifications then push each step to whatever is
     * collecting, with no second live channel to keep in sync.
     */
    override suspend fun save(result: RunResult) = withContext(dispatchers.io) { dao.upsert(result.toEntity()) }
}
