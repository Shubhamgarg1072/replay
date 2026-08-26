package com.replay.feature.execution.report

import androidx.compose.runtime.Immutable
import com.replay.domain.model.CaseId
import com.replay.domain.model.RunId
import com.replay.domain.model.Status
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** The two decisions QA actually has when a step fails, and the evidence for making them. */
@Immutable
data class FailureDetail(
    val expectedSelector: String,
    val foundSelector: String?,
    val foundText: String?,
    val matchPercent: Int?,
    val note: String?,
    val hasScreenshot: Boolean = true,
    /** A healed match can be accepted; a screenshot diff or a total miss cannot. */
    val canAcceptHeal: Boolean = true,
)

@Immutable
sealed interface ReportEntry {
    @Immutable
    data class PassedRange(val firstIndex: Int, val lastIndex: Int, val duration: String) : ReportEntry

    @Immutable
    data class Step(
        val index: Int,
        val title: String,
        val status: Status,
        val detail: String?,
        val duration: String?,
        val failure: FailureDetail? = null,
        val expanded: Boolean = false,
    ) : ReportEntry
}

@Immutable
data class RunReportUiState(
    val runId: RunId? = null,
    val caseId: CaseId? = null,
    val status: Status = Status.Passed,
    val runLabel: String = "",
    val title: String = "",
    val passed: Int = 0,
    val failed: Int = 0,
    val healed: Int = 0,
    /**
     * Duration, device, and the app build under test. The app build matters more than usual here:
     * with no auto-update path, version drift across a QA fleet is an operational fact of life.
     */
    val facts: ImmutableList<String> = persistentListOf(),
    val entries: ImmutableList<ReportEntry> = persistentListOf(),
    val loading: Boolean = false,
)

sealed interface RunReportEvent {
    data object BackClicked : RunReportEvent
    data object ExportClicked : RunReportEvent
    data class StepToggled(val index: Int) : RunReportEvent
    data class ReRecordStepClicked(val index: Int) : RunReportEvent
    data class AcceptHealClicked(val index: Int) : RunReportEvent
    data object OpenCaseClicked : RunReportEvent
    data object ReRunClicked : RunReportEvent
}
