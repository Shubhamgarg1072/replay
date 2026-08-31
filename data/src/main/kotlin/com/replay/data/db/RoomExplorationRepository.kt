package com.replay.data.db

import com.replay.core.common.DispatcherProvider
import com.replay.data.json.decodeFindings
import com.replay.data.json.decodeSkipped
import com.replay.data.json.encode
import com.replay.domain.model.AppRef
import com.replay.domain.model.DeviceProfile
import com.replay.domain.model.ExplorationId
import com.replay.domain.model.ExplorationReport
import com.replay.domain.port.ExplorationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
internal class RoomExplorationRepository @Inject constructor(
    private val dao: ExplorationDao,
    private val dispatchers: DispatcherProvider,
) : ExplorationRepository {

    override fun observeReports(): Flow<List<ExplorationReport>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override fun observeReport(id: ExplorationId): Flow<ExplorationReport?> =
        dao.observeById(id.value).map { it?.toDomain() }

    /**
     * Written repeatedly while a crawl runs — every press, not just at the end.
     *
     * The same reasoning as decision 4 for recordings: a crawl is backgrounded for all of it and the
     * process can be killed at any moment, and a report that only exists at the end takes the whole
     * twenty-minute session with it.
     */
    override suspend fun save(report: ExplorationReport) = withContext(dispatchers.io) {
        dao.upsert(report.toEntity())
    }
}

private fun ExplorationEntity.toDomain() = ExplorationReport(
    id = ExplorationId(id),
    target = AppRef(packageName = packageName, label = appLabel),
    startedAtEpochMs = startedAtEpochMs,
    durationMs = durationMs,
    device = DeviceProfile(
        model = deviceModel,
        androidRelease = deviceRelease,
        widthPx = deviceWidthPx,
        heightPx = deviceHeightPx,
        densityDpi = deviceDensityDpi,
        locale = deviceLocale,
    ),
    screensVisited = screensVisited,
    elementsPressed = elementsPressed,
    findings = decodeFindings(findingsJson),
    skipped = decodeSkipped(skippedJson),
    endedBecause = endedBecause,
)

private fun ExplorationReport.toEntity() = ExplorationEntity(
    id = id.value,
    packageName = target.packageName,
    appLabel = target.label,
    startedAtEpochMs = startedAtEpochMs,
    durationMs = durationMs,
    screensVisited = screensVisited,
    elementsPressed = elementsPressed,
    findingsJson = findings.encode(),
    skippedJson = skipped.encode(),
    endedBecause = endedBecause,
    deviceModel = device.model,
    deviceRelease = device.androidRelease,
    deviceWidthPx = device.widthPx,
    deviceHeightPx = device.heightPx,
    deviceDensityDpi = device.densityDpi,
    deviceLocale = device.locale,
)
