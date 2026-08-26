package com.replay.feature.execution.suites

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.replay.domain.model.RunTarget
import com.replay.domain.model.Status
import com.replay.domain.model.Suite
import com.replay.domain.model.SuiteId
import com.replay.domain.port.RunRepository
import com.replay.domain.port.SuiteRepository
import com.replay.domain.port.TestCaseRepository
import com.replay.domain.usecase.formatDuration
import com.replay.domain.usecase.formatRelative
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SuitesViewModel @Inject constructor(
    suites: SuiteRepository,
    runs: RunRepository,
) : ViewModel() {

    val state: StateFlow<SuitesUiState> = combine(
        suites.observeSuites(),
        runs.observeRuns(),
    ) { allSuites, allRuns ->
        val now = System.currentTimeMillis()
        val latestBySuite = allRuns
            .mapNotNull { run -> (run.target as? RunTarget.WholeSuite)?.let { it.suiteId to run } }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, list) -> list.maxBy { it.startedAtEpochMs } }

        SuitesUiState(
            suites = allSuites.map { suite ->
                val run = latestBySuite[suite.id]
                val outcomes = run?.caseResults?.map { it.status } ?: emptyList()
                SuiteRow(
                    id = suite.id,
                    name = suite.name,
                    status = run?.status ?: Status.Pending,
                    statusLabel = summarise(outcomes, run == null),
                    caseOutcomes = outcomes.toPersistentList(),
                    meta = buildString {
                        append("${suite.orderedCaseIds.size} cases")
                        if (run == null) {
                            append(" · —")
                        } else {
                            append(" · ${formatDuration(run.durationMs)}")
                            append(" · ${formatRelative(run.startedAtEpochMs, now)}")
                        }
                    },
                )
            }.toPersistentList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SuitesUiState(loading = true))

    /** "1 failed" beats "Failed": the count is what tells QA how bad last night was. */
    private fun summarise(outcomes: List<Status>, neverRun: Boolean): String {
        if (neverRun) return "Never run"
        val failed = outcomes.count { it == Status.Failed }
        val healed = outcomes.count { it == Status.Healed }
        return when {
            failed > 0 -> "$failed failed"
            healed > 0 -> "$healed healed"
            else -> "All passed"
        }
    }
}

@Composable
fun SuitesRoute(
    onOpenSuite: (SuiteId) -> Unit,
    onRunSuite: (SuiteId) -> Unit,
    onNewSuite: () -> Unit,
    viewModel: SuitesViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SuitesScreen(state, onEvent = { event ->
        when (event) {
            is SuitesEvent.SuiteClicked -> onOpenSuite(event.id)
            is SuitesEvent.RunSuiteClicked -> onRunSuite(event.id)
            SuitesEvent.NewSuiteClicked -> onNewSuite()
        }
    })
}

@HiltViewModel
class SuiteDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val suites: SuiteRepository,
    private val cases: TestCaseRepository,
    runs: RunRepository,
) : ViewModel() {

    private val suiteId = SuiteId(checkNotNull(savedStateHandle.get<String>(ARG_SUITE_ID)) { "suiteId missing" })

    val state: StateFlow<SuiteDetailUiState> = combine(
        suites.observeSuite(suiteId),
        cases.observeCases(),
        runs.observeRuns(),
    ) { suite, allCases, allRuns ->
        if (suite == null) return@combine SuiteDetailUiState(loading = true)

        val byId = allCases.associateBy { it.id }
        val lastRun = allRuns
            .filter { (it.target as? RunTarget.WholeSuite)?.suiteId == suiteId }
            .maxByOrNull { it.startedAtEpochMs }
        val statusByCase = lastRun?.caseResults?.associate { it.caseId to it.status }.orEmpty()

        val ordered = suite.orderedCaseIds.mapNotNull(byId::get)
        val setupCase = suite.setupCaseId?.let(byId::get)
        val estimate = lastRun?.durationMs ?: 0L

        SuiteDetailUiState(
            id = suite.id,
            name = suite.name,
            subtitle = buildString {
                append("${suite.orderedCaseIds.size} cases")
                if (estimate > 0) append(" · est. ${formatDuration(estimate)}")
                append(" · ${suite.target.label}")
            },
            setupCaseName = setupCase?.name,
            cases = ordered.mapIndexed { index, case ->
                SuiteCaseRow(
                    id = case.id,
                    position = index + 1,
                    name = case.name,
                    meta = "${case.steps.size} steps",
                    lastStatus = statusByCase[case.id],
                )
            }.toPersistentList(),
            stopOnFailure = suite.stopOnFailure,
            retries = suite.retries,
            runSetupBetweenCases = suite.runSetupBetweenCases,
            setupSummary = setupCase?.let { "${it.name.substringAfter("— ").replaceFirstChar(Char::uppercase)} · ${it.steps.size} steps" }
                ?: "No setup flow recorded",
            unexportedCaseCount = ordered.count { it.lastExportedAtEpochMs == null },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SuiteDetailUiState(loading = true))

    fun onEvent(event: SuiteDetailEvent) {
        when (event) {
            is SuiteDetailEvent.StopOnFailureChanged -> edit { it.copy(stopOnFailure = event.enabled) }
            is SuiteDetailEvent.RetriesChanged -> edit { it.copy(retries = event.count) }
            is SuiteDetailEvent.SharedSetupChanged -> edit { it.copy(runSetupBetweenCases = event.enabled) }
            is SuiteDetailEvent.MoveCase -> edit { suite ->
                val ids = suite.orderedCaseIds.toMutableList()
                ids.add(event.to.coerceIn(0, ids.size - 1), ids.removeAt(event.from))
                suite.copy(orderedCaseIds = ids)
            }

            else -> Unit
        }
    }

    private fun edit(transform: (Suite) -> Suite) {
        viewModelScope.launch {
            suites.observeSuite(suiteId).first()?.let { suites.save(transform(it)) }
        }
    }

    companion object {
        const val ARG_SUITE_ID = "suiteId"
    }
}

@Composable
fun SuiteDetailRoute(
    onBack: () -> Unit,
    onRunSuite: (SuiteId) -> Unit,
    onOpenCase: (com.replay.domain.model.CaseId) -> Unit,
    viewModel: SuiteDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    SuiteDetailScreen(state, onEvent = { event ->
        when (event) {
            SuiteDetailEvent.BackClicked -> onBack()
            SuiteDetailEvent.RunSuiteClicked -> state.id?.let(onRunSuite)
            is SuiteDetailEvent.CaseClicked -> onOpenCase(event.id)
            else -> viewModel.onEvent(event)
        }
    })
}
