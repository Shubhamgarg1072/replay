package com.replay.feature.execution.exploration

import androidx.compose.runtime.Immutable
import com.replay.domain.model.FindingKind
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** One thing a crawl noticed, pre-formatted so the row does no thinking. */
@Immutable
data class FindingRowUi(
    val kind: FindingKind,
    /** "Nothing happened", "Blank screen" — what a person calls it. */
    val label: String,
    /** What was pressed, or what was on screen. */
    val element: String,
    /** Why this is worth a look, in one line. */
    val explanation: String,
)

/** A control the guardrails refused, so coverage is never overstated. */
@Immutable
data class SkippedRowUi(val element: String, val because: String)

/**
 * A crawl report as the screen draws it.
 *
 * **Deliberately has no status** (REPLAY.md decision 22). A run report is built around PASSED /
 * FAILED / HEALED; this one is built around a count of findings, and there is nowhere in this state
 * for a verdict to be added by accident. That absence is the design.
 */
@Immutable
data class ExplorationReportUiState(
    val appLabel: String = "",
    val appInitial: Char = '?',
    val deviceBadge: String = "",
    /** "14 screens · 25 controls · 2m 04s" */
    val coverage: String = "",
    val startedLabel: String = "",
    val endedBecause: String = "",
    val findings: ImmutableList<FindingRowUi> = persistentListOf(),
    val skipped: ImmutableList<SkippedRowUi> = persistentListOf(),
    val skippedExpanded: Boolean = false,
    val running: Boolean = false,
    val loading: Boolean = true,
) {
    val findingCount: Int get() = findings.size

    /**
     * What the header says when a crawl found nothing.
     *
     * Not "passed". A crawl that found nothing means nobody has looked at the rest of the app, not
     * that the rest of the app is good.
     */
    val headline: String
        get() = when {
            loading -> "Exploring…"
            findings.isEmpty() -> "Nothing stood out"
            findings.size == 1 -> "1 thing to look at"
            else -> "${findings.size} things to look at"
        }
}

sealed interface ExplorationReportEvent {
    data object BackClicked : ExplorationReportEvent
    data object SkippedToggled : ExplorationReportEvent
    data object StopClicked : ExplorationReportEvent
}
