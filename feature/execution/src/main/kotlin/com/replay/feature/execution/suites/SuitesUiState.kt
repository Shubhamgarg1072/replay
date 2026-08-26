package com.replay.feature.execution.suites

import androidx.compose.runtime.Immutable
import com.replay.domain.model.CaseId
import com.replay.domain.model.Status
import com.replay.domain.model.SuiteId
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class SuiteRow(
    val id: SuiteId,
    val name: String,
    val status: Status,
    val statusLabel: String,
    /** One tick per case, coloured by its last outcome. Empty for a suite that never ran. */
    val caseOutcomes: ImmutableList<Status> = persistentListOf(),
    val meta: String,
)

@Immutable
data class SuitesUiState(
    val suites: ImmutableList<SuiteRow> = persistentListOf(),
    val loading: Boolean = false,
) {
    val primarySuite: SuiteRow? get() = suites.firstOrNull()
}

sealed interface SuitesEvent {
    data object NewSuiteClicked : SuitesEvent
    data class SuiteClicked(val id: SuiteId) : SuitesEvent
    data class RunSuiteClicked(val id: SuiteId) : SuitesEvent
}

// ─────────────────────────────── detail ───────────────────────────────

@Immutable
data class SuiteCaseRow(
    val id: CaseId,
    val position: Int,
    val name: String,
    val meta: String,
    val lastStatus: Status?,
)

@Immutable
data class SuiteDetailUiState(
    val id: SuiteId? = null,
    val name: String = "",
    val subtitle: String = "",
    /** Runs before every case; Replay's answer to state reset without adb. */
    val setupCaseName: String? = null,
    val cases: ImmutableList<SuiteCaseRow> = persistentListOf(),
    val stopOnFailure: Boolean = false,
    val retries: Int = 2,
    val runSetupBetweenCases: Boolean = true,
    val setupSummary: String = "",
    /**
     * Set when the suite holds cases that have never been exported. Deleting or losing the device
     * would destroy them, so the UI has to say so before a destructive action.
     */
    val unexportedCaseCount: Int = 0,
    val loading: Boolean = false,
)

sealed interface SuiteDetailEvent {
    data object BackClicked : SuiteDetailEvent
    data object OverflowClicked : SuiteDetailEvent
    data object RunSuiteClicked : SuiteDetailEvent
    data object AddCasesClicked : SuiteDetailEvent
    data class CaseClicked(val id: CaseId) : SuiteDetailEvent
    data class CaseMenuClicked(val id: CaseId) : SuiteDetailEvent
    data class MoveCase(val from: Int, val to: Int) : SuiteDetailEvent
    data class StopOnFailureChanged(val enabled: Boolean) : SuiteDetailEvent
    data class RetriesChanged(val count: Int) : SuiteDetailEvent
    data class SharedSetupChanged(val enabled: Boolean) : SuiteDetailEvent
    data object ExportSuiteClicked : SuiteDetailEvent
}
