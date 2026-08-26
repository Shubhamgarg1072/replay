package com.replay.data.db

import com.replay.data.json.CaseRunPayload
import com.replay.data.json.StepPayload
import com.replay.data.json.StepResultPayload
import com.replay.data.json.toDomain
import com.replay.data.json.toPayload
import com.replay.domain.model.AppRef
import com.replay.domain.model.CaseId
import com.replay.domain.model.CaseRunResult
import com.replay.domain.model.DeviceProfile
import com.replay.domain.model.Precondition
import com.replay.domain.model.RunId
import com.replay.domain.model.RunResult
import com.replay.domain.model.RunTarget
import com.replay.domain.model.Status
import com.replay.domain.model.Step
import com.replay.domain.model.StepResult
import com.replay.domain.model.Suite
import com.replay.domain.model.SuiteId
import com.replay.domain.model.TestCase
import kotlinx.serialization.json.Json

/**
 * Entity to domain, in one place.
 *
 * Reads are deliberately forgiving: a step list that fails to parse yields an empty case rather than
 * an exception, because a crash loop on the case list would take the whole app down over one bad row
 * and there is no server-side copy to restore from. The case still appears, visibly empty, and the
 * user can delete or re-record it.
 */
internal val ReplayJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = false
}

internal fun TestCase.toEntity(createdAtEpochMs: Long) = CaseEntity(
    id = id.value,
    name = name,
    tags = tags.joinToString(SEPARATOR),
    packageName = target.packageName,
    appLabel = target.label,
    appVersionName = target.versionName,
    appVersionCode = target.versionCode,
    precondition = precondition.name,
    stepsJson = steps.encode(),
    deviceModel = recordedOn.model,
    deviceRelease = recordedOn.androidRelease,
    deviceWidthPx = recordedOn.widthPx,
    deviceHeightPx = recordedOn.heightPx,
    deviceDensityDpi = recordedOn.densityDpi,
    deviceLocale = recordedOn.locale,
    lastExportedAtEpochMs = lastExportedAtEpochMs,
    createdAtEpochMs = createdAtEpochMs,
)

internal fun CaseEntity.toDomain() = TestCase(
    id = CaseId(id),
    name = name,
    tags = tags.split(SEPARATOR).filter { it.isNotBlank() },
    target = AppRef(packageName, appLabel, appVersionName, appVersionCode),
    precondition = runCatching { Precondition.valueOf(precondition) }.getOrDefault(Precondition.FreshLaunch),
    steps = stepsJson.decodeSteps(),
    recordedOn = DeviceProfile(
        model = deviceModel,
        androidRelease = deviceRelease,
        widthPx = deviceWidthPx,
        heightPx = deviceHeightPx,
        densityDpi = deviceDensityDpi,
        locale = deviceLocale,
    ),
    lastExportedAtEpochMs = lastExportedAtEpochMs,
)

internal fun List<Step>.encode(): String = ReplayJson.encodeToString(map { it.toPayload() })

internal fun String.decodeSteps(): List<Step> = runCatching {
    ReplayJson.decodeFromString<List<StepPayload>>(this).map { it.toDomain() }
}.getOrDefault(emptyList())

internal fun Suite.toEntity() = SuiteEntity(
    id = id.value,
    name = name,
    packageName = target.packageName,
    appLabel = target.label,
    appVersionName = target.versionName,
    appVersionCode = target.versionCode,
    caseIds = orderedCaseIds.joinToString(SEPARATOR) { it.value },
    stopOnFailure = stopOnFailure,
    retries = retries,
    setupCaseId = setupCaseId?.value,
    runSetupBetweenCases = runSetupBetweenCases,
)

internal fun SuiteEntity.toDomain() = Suite(
    id = SuiteId(id),
    name = name,
    target = AppRef(packageName, appLabel, appVersionName, appVersionCode),
    orderedCaseIds = caseIds.split(SEPARATOR).filter { it.isNotBlank() }.map { CaseId(it) },
    stopOnFailure = stopOnFailure,
    retries = retries,
    setupCaseId = setupCaseId?.let { CaseId(it) },
    runSetupBetweenCases = runSetupBetweenCases,
)

internal fun RunResult.toEntity() = RunEntity(
    id = id.value,
    sequence = sequence,
    targetKind = if (target is RunTarget.WholeSuite) TARGET_SUITE else TARGET_CASE,
    targetId = when (val t = target) {
        is RunTarget.SingleCase -> t.caseId.value
        is RunTarget.WholeSuite -> t.suiteId.value
    },
    targetName = when (val t = target) {
        is RunTarget.SingleCase -> t.caseName
        is RunTarget.WholeSuite -> t.suiteName
    },
    startedAtEpochMs = startedAtEpochMs,
    durationMs = durationMs,
    status = status.name,
    packageName = appUnderTest.packageName,
    appLabel = appUnderTest.label,
    appVersionName = appUnderTest.versionName,
    appVersionCode = appUnderTest.versionCode,
    deviceModel = device.model,
    deviceRelease = device.androidRelease,
    deviceWidthPx = device.widthPx,
    deviceHeightPx = device.heightPx,
    deviceDensityDpi = device.densityDpi,
    deviceLocale = device.locale,
    stepResultsJson = ReplayJson.encodeToString(stepResults.map { it.toPayload() }),
    caseResultsJson = ReplayJson.encodeToString(
        caseResults.map { CaseRunPayload(it.caseId.value, it.caseName, it.status.name, it.durationMs) },
    ),
)

internal fun RunEntity.toDomain() = RunResult(
    id = RunId(id),
    sequence = sequence,
    target = if (targetKind == TARGET_SUITE) {
        RunTarget.WholeSuite(SuiteId(targetId), targetName)
    } else {
        RunTarget.SingleCase(CaseId(targetId), targetName)
    },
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
    appUnderTest = AppRef(packageName, appLabel, appVersionName, appVersionCode),
    status = runCatching { Status.valueOf(status) }.getOrDefault(Status.Pending),
    stepResults = stepResultsJson.decodeStepResults(),
    caseResults = caseResultsJson.decodeCaseResults(),
)

private fun String.decodeStepResults(): List<StepResult> = runCatching {
    ReplayJson.decodeFromString<List<StepResultPayload>>(this).map { it.toDomain() }
}.getOrDefault(emptyList())

private fun String.decodeCaseResults(): List<CaseRunResult> = runCatching {
    ReplayJson.decodeFromString<List<CaseRunPayload>>(this).map {
        CaseRunResult(
            caseId = CaseId(it.caseId),
            caseName = it.caseName,
            status = runCatching { Status.valueOf(it.status) }.getOrDefault(Status.Pending),
            durationMs = it.durationMs,
        )
    }
}.getOrDefault(emptyList())

/** ASCII unit separator: legal in neither a tag nor a package name, so it cannot collide. */
private const val SEPARATOR = "\u001F"

/** Mirrors the literals the run DAO filters on; changing one without the other silently returns nothing. */
internal const val TARGET_CASE = "case"
internal const val TARGET_SUITE = "suite"
