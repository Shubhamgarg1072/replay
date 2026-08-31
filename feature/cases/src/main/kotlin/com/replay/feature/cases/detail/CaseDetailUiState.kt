package com.replay.feature.cases.detail

import androidx.compose.runtime.Immutable
import com.replay.core.designsystem.component.StepKind
import com.replay.domain.model.CaseId
import com.replay.domain.model.Status
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

/** A step as the editor draws it. Everything is pre-formatted so the row does no thinking. */
@Immutable
data class StepRowUi(
    val index: Int,
    val kind: StepKind,
    val title: String,
    /** ID / DESC / TEXT / COORD, or null when the step needs no element. */
    val selectorTag: String?,
    val waitLabel: String,
    val isAssertion: Boolean = false,
    val isOptional: Boolean = false,
    /** Value lives in the credential vault; the step stores only the reference name. */
    val isSensitive: Boolean = false,
    /**
     * A sensitive step whose vault entry has no value yet.
     *
     * Surfaced on the row because the alternative is discovering it mid-run: the step fails with
     * "No vault entry named …" and every step after it is skipped, which reads as a broken case
     * rather than an unfilled one.
     */
    val secretMissing: Boolean = false,
    val hasScreenshot: Boolean = true,
    /** Set when the last run failed here; drives the failed rule and the red subtitle. */
    val failure: String? = null,
)

@Immutable
data class StepGroup(val title: String, val steps: ImmutableList<StepRowUi>) {
    val count: Int get() = steps.size
}

/** A destructive or irreversible action waiting on confirmation. */
sealed interface CaseDetailConfirm {
    data class ReRecordStep(val stepIndex: Int, val describedAs: String) : CaseDetailConfirm
    data class DeleteStep(val stepIndex: Int) : CaseDetailConfirm

    /**
     * Deleting the whole case. [neverExported] is carried into the confirmation because it changes
     * what the user is actually agreeing to: with no backend and no auto-backup, an unexported case
     * exists only here, and deleting it destroys the only copy.
     */
    data class DeleteCase(
        val name: String,
        val stepCount: Int,
        val neverExported: Boolean,
    ) : CaseDetailConfirm
}

@Immutable
data class CaseDetailUiState(
    val caseId: CaseId? = null,
    val name: String = "",
    val appLabel: String = "",
    val appVersion: String = "",
    val appInitial: Char = '?',
    val deviceBadge: String = "",
    val deviceMismatch: Boolean = false,
    /** The app this case targets, needed to start a re-record against it. */
    val target: com.replay.domain.model.AppRef? = null,
    val lastRunStatus: Status? = null,
    val lastRunSummary: String? = null,
    val stepCount: Int = 0,
    val assertionCount: Int = 0,
    /**
     * "exported 6d ago" or "never exported". Shown because export is the only backup that exists —
     * QA has to be able to see, at a glance, what an uninstall would destroy.
     */
    val exportState: String = "never exported",
    val neverExported: Boolean = true,
    val groups: ImmutableList<StepGroup> = persistentListOf(),
    /** Index of the row whose delete affordance is revealed by a swipe. */
    val revealedStepIndex: Int? = null,
    /** Index of the row whose overflow menu is open. */
    val menuStepIndex: Int? = null,
    val menuWaitLabel: String = "",
    /** The case-level overflow menu, which is where destructive case actions live. */
    val overflowOpen: Boolean = false,
    /** Step index whose credential is being entered, with the vault name it will be stored under. */
    val secretPrompt: SecretPrompt? = null,
    val waitPrompt: WaitPrompt? = null,
    /**
     * Reorder mode, toggled from the app bar.
     *
     * A mode rather than a drag handle on every row: the list is grouped by screen, and a drag that
     * crosses a group header has to mean something. Moving one position at a time never has to
     * answer that question, and a QA engineer reordering a recorded case is nudging a step past its
     * neighbour, not restructuring fifty of them.
     */
    val reordering: Boolean = false,
    val confirm: CaseDetailConfirm? = null,
    val loading: Boolean = false,
) {
    val groupTitles: List<String> get() = groups.map { it.title }
}

/** An open "enter the value for this step" prompt. */
@Immutable
data class SecretPrompt(val stepIndex: Int, val vaultRef: String, val alreadySet: Boolean)

/**
 * An open "how long should this step wait" prompt.
 *
 * [isSettle] rather than the strategy itself, because the picker only ever has to say which of the
 * offered choices is the current one, and a `Settle` carries two timeouts the picker does not offer.
 */
@Immutable
data class WaitPrompt(
    val stepIndex: Int,
    val isSettle: Boolean,
    val fixedMillis: Long?,
)

sealed interface CaseDetailEvent {
    data object BackClicked : CaseDetailEvent
    data object ReorderClicked : CaseDetailEvent
    data object OverflowClicked : CaseDetailEvent
    data object OverflowDismissed : CaseDetailEvent
    data object DeleteCaseRequested : CaseDetailEvent
    data object RunCaseClicked : CaseDetailEvent
    data object AddStepClicked : CaseDetailEvent
    data class StepClicked(val index: Int) : CaseDetailEvent
    data class StepMenuOpened(val index: Int) : CaseDetailEvent
    data object StepMenuDismissed : CaseDetailEvent
    data class StepRevealToggled(val index: Int?) : CaseDetailEvent
    data class MoveStep(val from: Int, val to: Int) : CaseDetailEvent
    data class DeleteStepRequested(val index: Int) : CaseDetailEvent
    data class EditWaitClicked(val index: Int) : CaseDetailEvent
    data class WaitChosen(val strategy: com.replay.domain.model.WaitStrategy) : CaseDetailEvent
    data object WaitDismissed : CaseDetailEvent
    data class MarkOptionalToggled(val index: Int) : CaseDetailEvent
    data class MarkSensitiveToggled(val index: Int) : CaseDetailEvent
    data class SetSecretRequested(val index: Int) : CaseDetailEvent
    data class SecretEntered(val value: String) : CaseDetailEvent
    data object SecretDismissed : CaseDetailEvent
    data object ExportClicked : CaseDetailEvent
    data class InsertAssertionAbove(val index: Int) : CaseDetailEvent
    data class ReRecordStepRequested(val index: Int) : CaseDetailEvent
    data object ConfirmDismissed : CaseDetailEvent
    data object ConfirmAccepted : CaseDetailEvent
    data class GroupJumpRequested(val groupIndex: Int) : CaseDetailEvent
}
