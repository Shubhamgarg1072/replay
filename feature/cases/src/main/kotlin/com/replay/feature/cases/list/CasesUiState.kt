package com.replay.feature.cases.list

import androidx.compose.runtime.Immutable
import com.replay.domain.model.CaseId
import com.replay.domain.model.Status
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf

/** One row of the cases list: name, last outcome, and the three facts QA scans for. */
@Immutable
data class CaseRow(
    val id: CaseId,
    val name: String,
    val status: Status,
    val statusLabel: String,
    val stepCount: Int,
    val lastDuration: String,
    val lastRun: String,
    /** Rows older than the current filter's focus fade back rather than disappear. */
    val muted: Boolean = false,
)

@Immutable
data class TagFilter(val label: String, val selected: Boolean)

@Immutable
data class CasesUiState(
    val query: String = "",
    val statusFilter: Status? = null,
    val statusFilterCount: Int = 0,
    val tags: ImmutableList<TagFilter> = persistentListOf(),
    val rows: ImmutableList<CaseRow> = persistentListOf(),
    val totalCases: Int = 0,
    val targetAppLabel: String = "",
    val selection: ImmutableSet<CaseId> = persistentSetOf(),
    val accessibilityEnabled: Boolean = true,
    val loading: Boolean = false,
) {
    val inSelectionMode: Boolean get() = selection.isNotEmpty()
    val isEmpty: Boolean get() = !loading && rows.isEmpty() && query.isBlank() && statusFilter == null
    val listHeader: String get() = "$totalCases cases · $targetAppLabel".uppercase()
}

sealed interface CasesEvent {
    data class QueryChanged(val query: String) : CasesEvent
    data class StatusFilterToggled(val status: Status) : CasesEvent
    data class TagToggled(val label: String) : CasesEvent
    data object AddTagClicked : CasesEvent
    data class CaseClicked(val id: CaseId) : CasesEvent
    data class CaseLongPressed(val id: CaseId) : CasesEvent
    data object SelectionCleared : CasesEvent
    data object SelectAllClicked : CasesEvent
    data object RunAllClicked : CasesEvent
    data object RunSelectedClicked : CasesEvent
    data object AddSelectedToSuiteClicked : CasesEvent
    data object DeleteSelectedClicked : CasesEvent
    data object RecordClicked : CasesEvent
    data object SuitesClicked : CasesEvent
    data object SortClicked : CasesEvent
    data object OverflowClicked : CasesEvent
    data object LearnRecordingClicked : CasesEvent
}
