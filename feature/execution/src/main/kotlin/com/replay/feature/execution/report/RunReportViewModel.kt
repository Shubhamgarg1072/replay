package com.replay.feature.execution.report

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.replay.domain.model.CaseId
import com.replay.domain.model.RunId
import com.replay.domain.model.RunResult
import com.replay.domain.model.RunTarget
import com.replay.domain.model.Status
import com.replay.domain.model.StepError
import com.replay.domain.model.StepResult
import com.replay.domain.port.RunRepository
import com.replay.domain.usecase.formatDuration
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class RunReportViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    runs: RunRepository,
    /** Surfaced in the report because there is no auto-update path; fleet version drift is real. */
    private val appVersion: AppVersion,
) : ViewModel() {

    private val runId = RunId(checkNotNull(savedStateHandle.get<String>(ARG_RUN_ID)) { "runId missing" })
    private val expanded = MutableStateFlow(setOf<Int>())

    val state: StateFlow<RunReportUiState> = combine(
        runs.observeRun(runId),
        expanded,
    ) { run, open ->
        run?.toUiState(open, appVersion.name) ?: RunReportUiState(loading = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RunReportUiState(loading = true))

    fun onEvent(event: RunReportEvent) {
        when (event) {
            is RunReportEvent.StepToggled ->
                expanded.value = expanded.value.let { if (event.index in it) it - event.index else it + event.index }

            else -> Unit
        }
    }

    companion object {
        const val ARG_RUN_ID = "runId"
    }
}

/** Injected so the report can name the build that produced it without reaching for a Context. */
data class AppVersion(val name: String)

@Composable
fun RunReportRoute(
    onBack: () -> Unit,
    onOpenCase: (CaseId) -> Unit,
    /**
     * Re-run takes the *case*, not the run being viewed: a run is a past event and cannot be
     * repeated, only the case it was a run of can. A suite report carries no `caseId`, so re-running
     * one does nothing until M4 builds the suite runner — which is honest, where handing back a
     * finished [RunId] and hoping the caller worked it out was not.
     */
    onReRun: (CaseId, String) -> Unit,
    onReRecordStep: (CaseId, Int) -> Unit,
    viewModel: RunReportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    RunReportScreen(state, onEvent = { event ->
        when (event) {
            RunReportEvent.BackClicked -> onBack()
            RunReportEvent.OpenCaseClicked -> state.caseId?.let(onOpenCase)
            RunReportEvent.ReRunClicked -> state.caseId?.let { onReRun(it, state.title) }
            is RunReportEvent.ReRecordStepClicked -> state.caseId?.let { onReRecordStep(it, event.index) }
            else -> viewModel.onEvent(event)
        }
    })
}

// ─────────────────────────── domain → ui mapping ───────────────────────────

internal fun RunResult.toUiState(expanded: Set<Int>, appVersionName: String): RunReportUiState {
    val caseId = (target as? RunTarget.SingleCase)?.caseId
    return RunReportUiState(
        runId = id,
        caseId = caseId,
        status = status,
        runLabel = "run #$sequence",
        title = when (val t = target) {
            is RunTarget.SingleCase -> t.caseName
            is RunTarget.WholeSuite -> t.suiteName
        },
        passed = passed,
        failed = failed,
        healed = healed,
        facts = listOfNotNull(
            formatDuration(durationMs),
            "${device.model} · ${device.androidRelease}",
            "${appUnderTest.label} ${appUnderTest.versionName}" +
                (appUnderTest.versionCode?.let { " ($it)" } ?: ""),
            "Replay $appVersionName",
        ).toPersistentList(),
        entries = stepResults.toEntries(expanded).toPersistentList(),
    )
}

/**
 * Folds consecutive passes into one row. A 28-step run with two failures should be two rows and a
 * summary, not 28 rows the reader has to scan.
 */
internal fun List<StepResult>.toEntries(expanded: Set<Int>): List<ReportEntry> {
    val entries = mutableListOf<ReportEntry>()
    var passRunStart: Int? = null
    var passRunDuration = 0L

    fun flushPassRun(lastIndex: Int) {
        val start = passRunStart ?: return
        entries += ReportEntry.PassedRange(start, lastIndex, formatDuration(passRunDuration))
        passRunStart = null
        passRunDuration = 0L
    }

    forEach { step ->
        if (step.status == Status.Passed) {
            if (passRunStart == null) passRunStart = step.stepIndex
            passRunDuration += step.durationMs
        } else {
            flushPassRun(step.stepIndex - 1)
            entries += ReportEntry.Step(
                index = step.stepIndex,
                title = step.description,
                status = step.status,
                detail = step.detailLine(),
                duration = step.durationMs.takeIf { it > 0 }?.let { formatDuration(it) },
                failure = step.error?.toFailureDetail(),
                expanded = step.stepIndex in expanded,
            )
        }
    }
    flushPassRun(lastOrNull()?.stepIndex ?: 0)
    return entries
}

private fun StepResult.detailLine(): String? = when {
    error != null -> error!!.message
    status == Status.Healed -> "Healed — matched by ${resolvedBy.humanName()}"
    status == Status.Skipped -> "Skipped"
    else -> null
}

private fun com.replay.domain.model.MatchStrategy?.humanName(): String = when (this) {
    com.replay.domain.model.MatchStrategy.ByResourceId -> "id"
    com.replay.domain.model.MatchStrategy.ByContentDesc -> "description"
    com.replay.domain.model.MatchStrategy.ByText -> "text"
    com.replay.domain.model.MatchStrategy.ByCoordinates -> "coordinates"
    null -> "fallback"
}

private fun StepError.toFailureDetail(): FailureDetail? = when (this) {
    is StepError.ElementNotFound -> FailureDetail(
        expectedSelector = expected.display,
        foundSelector = closestMatch?.display,
        foundText = closestMatch?.text,
        matchPercent = closestConfidence?.let { (it * 100).toInt() },
        note = closestNote,
        // Only offer "accept & heal" when there is actually a candidate to accept.
        canAcceptHeal = closestMatch != null,
    )

    is StepError.ScreenshotMismatch -> FailureDetail(
        expectedSelector = "reference screenshot",
        foundSelector = null,
        foundText = null,
        matchPercent = (100 - differencePercent).toInt(),
        note = message,
        canAcceptHeal = false,
    )

    else -> null
}
