package com.replay.domain.port

import com.replay.domain.model.ExplorationId
import com.replay.domain.model.ExplorationReport
import kotlinx.coroutines.flow.Flow

/**
 * Where crawl reports live.
 *
 * Separate from [RunRepository] for the same reason [com.replay.domain.model.ExplorationReport] is
 * separate from a run result: they are different kinds of evidence, and keeping them apart is what
 * stops one quietly acquiring the other's vocabulary.
 */
interface ExplorationRepository {

    fun observeReports(): Flow<List<ExplorationReport>>

    fun observeReport(id: ExplorationId): Flow<ExplorationReport?>

    /** Written repeatedly while a crawl runs, so the report screen can watch it fill in. */
    suspend fun save(report: ExplorationReport)
}
