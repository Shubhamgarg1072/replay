package com.replay.feature.cases.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.replay.core.designsystem.component.defaultLabel
import com.replay.domain.model.CaseId
import com.replay.domain.model.RunTarget
import com.replay.domain.model.Status
import com.replay.domain.port.PermissionsPort
import com.replay.domain.port.RunRepository
import com.replay.domain.port.TestCaseRepository
import com.replay.domain.usecase.formatDuration
import com.replay.domain.usecase.formatRelative
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toPersistentList
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

private data class Filters(val query: String, val status: Status?, val tags: Set<String>)

/**
 * Filter and selection state live here rather than in the composable, so a configuration change
 * never loses a half-built selection.
 */
@HiltViewModel
class CasesViewModel @Inject constructor(
    private val cases: TestCaseRepository,
    runs: RunRepository,
    permissions: PermissionsPort,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val statusFilter = MutableStateFlow<Status?>(null)
    private val selectedTags = MutableStateFlow(emptySet<String>())
    private val selection = MutableStateFlow(emptySet<CaseId>())

    private val filters = combine(query, statusFilter, selectedTags, ::Filters)

    val state: StateFlow<CasesUiState> = combine(
        cases.observeCases(),
        runs.observeRuns(),
        permissions.observe(),
        filters,
        selection,
    ) { allCases, allRuns, permissionState, activeFilters, selected ->
        val now = System.currentTimeMillis()
        val latestByCase = allRuns
            .mapNotNull { run -> (run.target as? RunTarget.SingleCase)?.let { it.caseId to run } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.maxBy { it.startedAtEpochMs } }

        val rows = allCases
            .filter { case ->
                val matchesQuery = activeFilters.query.isBlank() ||
                    case.name.contains(activeFilters.query, ignoreCase = true)
                val matchesTags = activeFilters.tags.isEmpty() || case.tags.any(activeFilters.tags::contains)
                matchesQuery && matchesTags
            }
            .map { case ->
                val run = latestByCase[case.id]
                val status = run?.status ?: Status.Pending
                CaseRow(
                    id = case.id,
                    name = case.name,
                    status = status,
                    statusLabel = status.defaultLabel(),
                    stepCount = case.steps.size,
                    lastDuration = run?.let { formatDuration(it.durationMs) } ?: "never run",
                    lastRun = run?.let { formatRelative(it.startedAtEpochMs, now) } ?: "—",
                )
            }
            .filter { activeFilters.status == null || it.status == activeFilters.status }

        CasesUiState(
            query = activeFilters.query,
            statusFilter = activeFilters.status,
            statusFilterCount = latestByCase.values.count { it.status == Status.Failed },
            tags = allCases.flatMap { it.tags }.distinct().sorted()
                .map { TagFilter(it, it in activeFilters.tags) }
                .toPersistentList(),
            rows = rows.toPersistentList(),
            totalCases = allCases.size,
            targetAppLabel = allCases.firstOrNull()?.target?.label.orEmpty(),
            selection = selected.toPersistentSet(),
            accessibilityEnabled = permissionState.accessibilityEnabled,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CasesUiState(loading = true))

    fun onEvent(event: CasesEvent) {
        when (event) {
            is CasesEvent.QueryChanged -> query.value = event.query

            is CasesEvent.StatusFilterToggled ->
                statusFilter.value = if (statusFilter.value == event.status) null else event.status

            is CasesEvent.TagToggled -> selectedTags.value = selectedTags.value.toggle(event.label)
            is CasesEvent.CaseLongPressed -> selection.value = selection.value.toggle(event.id)
            CasesEvent.SelectionCleared -> selection.value = emptySet()
            CasesEvent.SelectAllClicked -> selection.value = state.value.rows.map { it.id }.toSet()

            CasesEvent.DeleteSelectedClicked -> {
                val doomed = selection.value
                selection.value = emptySet()
                viewModelScope.launch { cases.delete(doomed) }
            }

            // Navigation and run intents belong to the route; a ViewModel never navigates.
            else -> Unit
        }
    }

    private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value
}

/** The only Hilt-aware part of this screen; [CasesScreen] stays a pure function of its state. */
@Composable
fun CasesRoute(
    onOpenCase: (CaseId) -> Unit,
    onStartRecording: () -> Unit,
    onOpenSuites: () -> Unit,
    onRunAll: () -> Unit,
    onRunSelected: (Set<CaseId>) -> Unit,
    viewModel: CasesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CasesScreen(state, onEvent = { event ->
        when (event) {
            is CasesEvent.CaseClicked -> onOpenCase(event.id)
            CasesEvent.RecordClicked -> onStartRecording()
            CasesEvent.SuitesClicked -> onOpenSuites()
            CasesEvent.RunAllClicked -> onRunAll()
            CasesEvent.RunSelectedClicked -> onRunSelected(state.selection)
            else -> viewModel.onEvent(event)
        }
    })
}
