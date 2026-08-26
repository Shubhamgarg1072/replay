package com.replay.feature.execution.progress

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.replay.domain.model.RunId
import com.replay.domain.model.RunResult
import com.replay.domain.model.RunTarget
import com.replay.domain.model.Status
import com.replay.domain.model.StepResult
import com.replay.domain.port.RunRepository
import com.replay.domain.usecase.formatClock
import com.replay.domain.usecase.formatDuration
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/**
 * Renders whatever the run's progress Flow last emitted and holds nothing itself, so the screen can
 * be attached and detached freely while the run carries on in its own service.
 */
@HiltViewModel
class RunProgressViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    runs: RunRepository,
) : ViewModel() {

    private val runId = RunId(checkNotNull(savedStateHandle.get<String>(ARG_RUN_ID)) { "runId missing" })

    val state: StateFlow<RunProgressUiState> = runs.observeRun(runId)
        .map { it?.toProgressUiState() ?: RunProgressUiState() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RunProgressUiState())

    companion object {
        const val ARG_RUN_ID = "runId"
    }
}

@Composable
fun RunProgressRoute(
    onAbort: () -> Unit,
    onPauseResume: () -> Unit,
    onFinished: (RunId) -> Unit,
    viewModel: RunProgressViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Without this the screen sits on "Running case" forever after the run ends, and the report —
    // which is the only thing anyone actually wants from a run — is unreachable.
    androidx.compose.runtime.LaunchedEffect(state.finished) {
        val id = state.runId
        if (state.finished && id != null) onFinished(id)
    }

    RunProgressScreen(state, onEvent = { event ->
        when (event) {
            RunProgressEvent.AbortClicked -> onAbort()
            RunProgressEvent.PauseResumeClicked -> onPauseResume()
            else -> Unit
        }
    })
}

// ─────────────────────────── domain → ui mapping ───────────────────────────

internal fun RunResult.toProgressUiState(): RunProgressUiState {
    val suite = target as? RunTarget.WholeSuite
    val current = stepResults.firstOrNull { it.status == Status.Running }
    val caseNumber = caseResults.indexOfFirst { it.status == Status.Running }.takeIf { it >= 0 }?.plus(1)

    val finished = status != Status.Running && status != Status.Pending

    return RunProgressUiState(
        runId = id,
        status = status,
        isSuite = suite != null,
        headline = when {
            finished && suite != null -> "Suite finished"
            finished -> "Case finished"
            suite != null -> "Running suite"
            else -> "Running case"
        },
        caseName = caseResults.firstOrNull { it.status == Status.Running }?.caseName
            ?: (target as? RunTarget.SingleCase)?.caseName.orEmpty(),
        subtitle = if (suite != null && caseNumber != null) {
            "${suite.suiteName} · case $caseNumber of ${caseResults.size}"
        } else {
            appUnderTest.let { "${it.label} ${it.versionName.orEmpty()}" }
        },
        elapsed = formatClock(durationMs),
        passedCount = passed,
        failedCount = failed,
        currentStepIndex = current?.stepIndex ?: stepResults.size,
        totalSteps = stepResults.size,
        timeline = stepResults.toTimeline().toPersistentList(),
        queue = caseResults.map { it.status }.toPersistentList(),
    )
}

/** Same fold as the report: passes collapse, everything else gets a row. */
internal fun List<StepResult>.toTimeline(): List<TimelineEntry> {
    val entries = mutableListOf<TimelineEntry>()
    var passRunStart: Int? = null
    var passRunDuration = 0L

    fun flush(lastIndex: Int) {
        val start = passRunStart ?: return
        entries += TimelineEntry.PassedRange(start, lastIndex, formatDuration(passRunDuration))
        passRunStart = null
        passRunDuration = 0L
    }

    forEach { step ->
        if (step.status == Status.Passed) {
            if (passRunStart == null) passRunStart = step.stepIndex
            passRunDuration += step.durationMs
        } else {
            flush(step.stepIndex - 1)
            entries += TimelineEntry.Step(
                index = step.stepIndex,
                title = step.description,
                status = step.status,
                detail = step.progressDetail(),
                duration = step.durationMs.takeIf { it > 0 && step.status != Status.Running }?.let { formatDuration(it) },
                hasScreenshot = step.status == Status.Running,
                progressNote = if (step.status == Status.Running) {
                    "waiting for element · ${formatDuration(step.durationMs)} / 5s"
                } else {
                    null
                },
            )
        }
    }
    flush(lastOrNull()?.stepIndex ?: 0)
    return entries
}

private fun StepResult.progressDetail(): String? = when {
    error != null && attempts > 1 -> "${error!!.message} · retried ${attempts - 1}×"
    error != null -> error!!.message
    status == Status.Healed -> "Healed — matched by text"
    else -> null
}
