package com.replay.domain.port

import com.replay.domain.model.AppRef
import com.replay.domain.model.CaseId
import com.replay.domain.model.RunId
import com.replay.domain.model.RunResult
import com.replay.domain.model.Step
import com.replay.domain.model.Suite
import com.replay.domain.model.SuiteId
import com.replay.domain.model.TestCase
import kotlinx.coroutines.flow.Flow

/**
 * Ports owned by the inner layer. :data and :engine implement them; :app binds the implementations.
 * Feature modules only ever see these interfaces.
 */
interface TestCaseRepository {
    fun observeCases(): Flow<List<TestCase>>
    fun observeCase(id: CaseId): Flow<TestCase?>
    suspend fun save(case: TestCase)
    suspend fun delete(ids: Set<CaseId>)
    suspend fun replaceSteps(id: CaseId, steps: List<Step>)
}

interface SuiteRepository {
    fun observeSuites(): Flow<List<Suite>>
    fun observeSuite(id: SuiteId): Flow<Suite?>
    suspend fun save(suite: Suite)
    suspend fun delete(id: SuiteId)
}

interface RunRepository {
    fun observeRuns(): Flow<List<RunResult>>
    fun observeRun(id: RunId): Flow<RunResult?>
    fun observeLatestRunFor(caseId: CaseId): Flow<RunResult?>
    suspend fun save(result: RunResult)
}

/** Installed-app inventory. Implemented by :engine over PackageManager. */
interface AppInventory {
    suspend fun installedApps(includeSystem: Boolean = false): List<AppRef>
    suspend fun recentlyTargeted(): List<AppRef>
}

/** The two permissions the onboarding gate walks the user through. */
interface PermissionsPort {
    fun observe(): Flow<PermissionState>
    fun openAccessibilitySettings()
    fun openOverlaySettings()
}

data class PermissionState(
    val accessibilityEnabled: Boolean = false,
    val overlayGranted: Boolean = false,
) {
    val allGranted: Boolean get() = accessibilityEnabled && overlayGranted
}

/**
 * Named secrets, resolved at run time so an unattended suite never has to prompt.
 *
 * A [com.replay.domain.model.Action.SensitiveInput] step stores only the entry name. Values live
 * behind a Keystore-backed implementation and never enter the database or a JSON export — which is
 * what lets a case be committed to git or sent over Slack, with the recipient supplying their own
 * values.
 */
interface CredentialVault {
    fun observeEntryNames(): Flow<List<String>>

    /** Null when the entry is missing; the runner fails the step with that, rather than typing "". */
    suspend fun resolve(name: String): String?

    suspend fun put(name: String, value: String)
    suspend fun rename(from: String, to: String)
    suspend fun delete(name: String)
}

/**
 * JSON export/import. With no backend and a Keystore-keyed database, this is the only backup path
 * that exists, so it is a first-class port rather than a settings-screen afterthought.
 */
interface CaseArchive {
    /** Case JSON plus its screenshots in one self-contained archive. */
    suspend fun export(ids: Set<CaseId>): ArchiveRef
    suspend fun import(archive: ArchiveRef): ImportOutcome
}

@JvmInline
value class ArchiveRef(val uri: String)

/**
 * Imports report profile drift rather than failing: a case recorded on another device usually still
 * replays, but the resolver leans harder on text and geometry when it does.
 */
data class ImportOutcome(
    val importedCaseIds: List<CaseId>,
    val profileWarnings: List<String> = emptyList(),
    val missingVaultRefs: List<String> = emptyList(),
)
