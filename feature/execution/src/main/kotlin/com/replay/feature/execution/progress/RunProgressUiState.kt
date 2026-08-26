package com.replay.feature.execution.progress

import androidx.compose.runtime.Immutable
import com.replay.domain.model.RunId
import com.replay.domain.model.Status
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/**
 * A run of consecutive passed steps, collapsed into one row.
 *
 * Failures are the only thing worth vertical space during a run, so passes are folded away by
 * default rather than scrolled past.
 */
@Immutable
sealed interface TimelineEntry {
    @Immutable
    data class PassedRange(val firstIndex: Int, val lastIndex: Int, val duration: String) : TimelineEntry

    @Immutable
    data class Step(
        val index: Int,
        val title: String,
        val status: Status,
        val detail: String?,
        val duration: String?,
        val hasScreenshot: Boolean = false,
        /** Only set while running: "waiting for element · 2.1s / 5s". */
        val progressNote: String? = null,
    ) : TimelineEntry
}

@Immutable
data class RunProgressUiState(
    val runId: RunId? = null,
    val status: Status = Status.Pending,
    val isSuite: Boolean = false,
    val headline: String = "",
    val caseName: String = "",
    val subtitle: String = "",
    val elapsed: String = "00:00",
    val passedCount: Int = 0,
    val failedCount: Int = 0,
    val currentStepIndex: Int = 0,
    val totalSteps: Int = 0,
    val paused: Boolean = false,
    val timeline: ImmutableList<TimelineEntry> = persistentListOf(),
    /** One tick per case in the suite, in run order. */
    val queue: ImmutableList<Status> = persistentListOf(),
) {
    val passedFraction: Float get() = if (totalSteps == 0) 0f else passedCount.toFloat() / totalSteps
    val failedFraction: Float get() = if (totalSteps == 0) 0f else failedCount.toFloat() / totalSteps
    val runningFraction: Float get() = if (totalSteps == 0) 0f else 1f / totalSteps
    val stepCounter: String get() = "step $currentStepIndex / $totalSteps"

    /**
     * True once the run has a verdict. The screen is a live view of a run, not a destination in its
     * own right — when the run ends there is nothing left to watch, and the report is what the user
     * actually wants — so the route hands off on this.
     */
    val finished: Boolean get() = runId != null && status != Status.Running && status != Status.Pending
}

sealed interface RunProgressEvent {
    data object PauseResumeClicked : RunProgressEvent
    data object AbortClicked : RunProgressEvent
    data class StepClicked(val index: Int) : RunProgressEvent
    data object PassedRangeToggled : RunProgressEvent
}
