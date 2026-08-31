package com.replay.feature.execution.exploration

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.replay.domain.model.ExplorationId
import com.replay.domain.model.ExplorationReport
import com.replay.domain.model.Finding
import com.replay.domain.model.FindingKind
import com.replay.domain.port.ExplorationRepository
import com.replay.domain.usecase.asSeconds
import com.replay.domain.usecase.formatRelative
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class ExplorationReportViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    reports: ExplorationRepository,
) : ViewModel() {

    private val id = ExplorationId(
        checkNotNull(savedStateHandle.get<String>(ARG_EXPLORATION_ID)) { "explorationId missing" },
    )
    private val skippedExpanded = MutableStateFlow(false)

    val state: StateFlow<ExplorationReportUiState> = combine(
        reports.observeReport(id),
        skippedExpanded,
    ) { report, expanded ->
        report?.toUiState(expanded, now = System.currentTimeMillis())
            ?: ExplorationReportUiState(loading = true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExplorationReportUiState(loading = true))

    fun onEvent(event: ExplorationReportEvent) {
        when (event) {
            ExplorationReportEvent.SkippedToggled -> skippedExpanded.value = !skippedExpanded.value
            else -> Unit
        }
    }

    companion object {
        const val ARG_EXPLORATION_ID = "explorationId"
    }
}

private fun ExplorationReport.toUiState(expanded: Boolean, now: Long) = ExplorationReportUiState(
    appLabel = target.label,
    appInitial = target.label.firstOrNull()?.uppercaseChar() ?: '?',
    deviceBadge = "${device.model} · ${device.resolution}",
    coverage = "$screensVisited ${"screen".s(screensVisited)} · " +
        "$elementsPressed ${"control".s(elementsPressed)} · ${durationMs.asSeconds()}",
    startedLabel = formatRelative(startedAtEpochMs, now),
    endedBecause = endedBecause,
    findings = findings.map { it.toRow() }.toPersistentList(),
    skipped = skipped.map { SkippedRowUi(it.element, it.because) }.toPersistentList(),
    skippedExpanded = expanded,
    running = endedBecause == "running",
    loading = false,
)

private fun Finding.toRow() = FindingRowUi(
    kind = kind,
    label = kind.label(),
    element = element,
    explanation = kind.explanation(),
)

/**
 * What each finding means, in the words a QA engineer would use to decide whether to chase it.
 *
 * Deliberately explains rather than grades. None of these say "critical" or "minor", because a dead
 * button on a settings screen and a dead button on checkout are the same finding and very different
 * problems, and only the person reading knows which this is.
 */
private fun FindingKind.label(): String = when (this) {
    FindingKind.NothingHappened -> "Nothing happened"
    FindingKind.BlankScreen -> "Blank screen"
    FindingKind.ErrorDialog -> "Error shown"
    FindingKind.PlaceholderText -> "Placeholder text"
    FindingKind.AppStopped -> "App stopped responding"
}

private fun FindingKind.explanation(): String = when (this) {
    FindingKind.NothingHappened -> "Pressed it and the screen was afterwards exactly as before."
    FindingKind.BlankScreen -> "Nothing to read and nothing to press."
    FindingKind.ErrorDialog -> "Error wording, with a control to acknowledge it."
    FindingKind.PlaceholderText -> "Text that looks like it was meant to be replaced before release."
    FindingKind.AppStopped -> "The app went away after this press and left nothing to read."
}

private fun String.s(count: Int) = if (count == 1) this else "${this}s"

@Composable
fun ExplorationReportRoute(
    onBack: () -> Unit,
    viewModel: ExplorationReportViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ExplorationReportScreen(state, onEvent = { event ->
        when (event) {
            ExplorationReportEvent.BackClicked -> onBack()
            else -> viewModel.onEvent(event)
        }
    })
}
