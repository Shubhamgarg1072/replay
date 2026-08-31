package com.replay.feature.cases.detail

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.replay.core.designsystem.component.StepKind
import com.replay.core.designsystem.component.shortLabel
import com.replay.domain.model.Action
import com.replay.domain.model.CaseId
import com.replay.domain.model.MatchStrategy
import com.replay.domain.model.Selector
import com.replay.domain.model.Status
import com.replay.domain.model.Step
import com.replay.domain.model.TestCase
import com.replay.domain.model.WaitStrategy
import com.replay.domain.port.CredentialVault
import com.replay.domain.port.RunRepository
import com.replay.domain.port.TestCaseRepository
import com.replay.domain.usecase.asSeconds
import com.replay.domain.usecase.describe
import com.replay.domain.usecase.formatRelative
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Transient UI state that must not be derived from the case itself. */
private data class Ephemeral(
    val revealed: Int? = null,
    val menuFor: Int? = null,
    val overflowOpen: Boolean = false,
    val secretFor: Int? = null,
    val waitFor: Int? = null,
    val reordering: Boolean = false,
    val confirm: CaseDetailConfirm? = null,
)

@HiltViewModel
class CaseDetailViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val cases: TestCaseRepository,
    private val vault: CredentialVault,
    runs: RunRepository,
) : ViewModel() {

    private val caseId = CaseId(checkNotNull(savedStateHandle.get<String>(ARG_CASE_ID)) { "caseId missing" })
    private val ephemeral = MutableStateFlow(Ephemeral())

    val state: StateFlow<CaseDetailUiState> = combine(
        cases.observeCase(caseId),
        runs.observeLatestRunFor(caseId),
        ephemeral,
        vault.observeEntryNames(),
    ) { case, lastRun, transient, secretNames ->
        if (case == null) return@combine CaseDetailUiState(loading = true)

        val failedStep = lastRun?.stepResults?.firstOrNull { it.status == Status.Failed }
        case.toUiState(
            lastRunStatus = lastRun?.status,
            lastRunSummary = failedStep?.let { "Failed at step ${it.stepIndex}" },
            failedStepIndex = failedStep?.stepIndex,
            failureMessage = failedStep?.error?.message,
            now = System.currentTimeMillis(),
            filledSecrets = secretNames.toSet(),
        ).copy(
            revealedStepIndex = transient.revealed,
            menuStepIndex = transient.menuFor,
            menuWaitLabel = transient.menuFor
                ?.let { index -> case.steps.firstOrNull { it.index == index } }
                ?.waitLabel()
                .orEmpty(),
            overflowOpen = transient.overflowOpen,
            secretPrompt = transient.secretFor?.let { index ->
                val ref = (case.steps.firstOrNull { it.index == index }?.action as? Action.SensitiveInput)?.vaultRef
                ref?.let { SecretPrompt(index, it, alreadySet = it in secretNames) }
            },
            waitPrompt = transient.waitFor?.let { index ->
                val strategy = case.steps.firstOrNull { it.index == index }?.waitStrategy
                WaitPrompt(
                    stepIndex = index,
                    isSettle = strategy is WaitStrategy.Settle,
                    fixedMillis = (strategy as? WaitStrategy.Fixed)?.millis,
                )
            },
            reordering = transient.reordering,
            confirm = transient.confirm,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CaseDetailUiState(loading = true))

    fun onEvent(event: CaseDetailEvent) {
        when (event) {
            is CaseDetailEvent.StepRevealToggled -> ephemeral.update { it.copy(revealed = event.index) }
            is CaseDetailEvent.StepMenuOpened -> ephemeral.update { it.copy(menuFor = event.index) }
            CaseDetailEvent.StepMenuDismissed -> ephemeral.update { it.copy(menuFor = null) }

            is CaseDetailEvent.DeleteStepRequested -> ephemeral.update {
                it.copy(menuFor = null, confirm = CaseDetailConfirm.DeleteStep(event.index))
            }

            CaseDetailEvent.OverflowClicked -> ephemeral.update { it.copy(overflowOpen = true) }
            CaseDetailEvent.OverflowDismissed -> ephemeral.update { it.copy(overflowOpen = false) }

            CaseDetailEvent.DeleteCaseRequested -> ephemeral.update {
                it.copy(
                    overflowOpen = false,
                    confirm = CaseDetailConfirm.DeleteCase(
                        name = state.value.name,
                        stepCount = state.value.stepCount,
                        neverExported = state.value.neverExported,
                    ),
                )
            }

            is CaseDetailEvent.ReRecordStepRequested -> ephemeral.update {
                it.copy(
                    menuFor = null,
                    confirm = CaseDetailConfirm.ReRecordStep(
                        stepIndex = event.index,
                        // Names the screen the step was recorded on, because "get back to step 12"
                        // is not something a person can act on and "get the Checkout screen up" is.
                        describedAs = state.value.groups
                            .firstOrNull { group -> group.steps.any { it.index == event.index } }
                            ?.title
                            ?.lowercase()
                            ?: "the right screen",
                    ),
                )
            }

            CaseDetailEvent.ConfirmDismissed -> ephemeral.update { it.copy(confirm = null) }

            CaseDetailEvent.ConfirmAccepted -> {
                when (val confirm = ephemeral.value.confirm) {
                    is CaseDetailConfirm.DeleteStep -> deleteStep(confirm.stepIndex)
                    // The route navigates away on the same event; the row vanishing underneath a
                    // screen that is already leaving is why this does not also clear the case id.
                    is CaseDetailConfirm.DeleteCase -> viewModelScope.launch { cases.delete(setOf(caseId)) }
                    // Re-record hands off to :feature:recording via the route.
                    is CaseDetailConfirm.ReRecordStep, null -> Unit
                }
                ephemeral.update { it.copy(confirm = null, revealed = null) }
            }

            is CaseDetailEvent.SetSecretRequested ->
                ephemeral.update { it.copy(menuFor = null, secretFor = event.index) }

            CaseDetailEvent.SecretDismissed -> ephemeral.update { it.copy(secretFor = null) }

            is CaseDetailEvent.SecretEntered -> {
                val prompt = state.value.secretPrompt
                if (prompt != null && event.value.isNotEmpty()) {
                    viewModelScope.launch { vault.put(prompt.vaultRef, event.value) }
                }
                ephemeral.update { it.copy(secretFor = null) }
            }

            is CaseDetailEvent.MarkSensitiveToggled -> {
                markSensitive(event.index)
                ephemeral.update { it.copy(menuFor = null) }
            }

            is CaseDetailEvent.MarkOptionalToggled -> {
                toggleOptional(event.index)
                ephemeral.update { it.copy(menuFor = null) }
            }

            is CaseDetailEvent.MoveStep -> {
                moveStep(event.from, event.to)
                ephemeral.update { it.copy(menuFor = null) }
            }

            CaseDetailEvent.ReorderClicked -> ephemeral.update { it.copy(reordering = !it.reordering, revealed = null) }

            is CaseDetailEvent.EditWaitClicked ->
                ephemeral.update { it.copy(menuFor = null, waitFor = event.index) }

            CaseDetailEvent.WaitDismissed -> ephemeral.update { it.copy(waitFor = null) }

            is CaseDetailEvent.WaitChosen -> {
                ephemeral.value.waitFor?.let { setWait(it, event.strategy) }
                ephemeral.update { it.copy(waitFor = null) }
            }

            else -> Unit
        }
    }

    private fun deleteStep(index: Int) = editSteps { steps ->
        steps.filterNot { it.index == index }
    }

    /**
     * A human overriding the runner's judgement about how long to wait.
     *
     * `Settle` is what the recorder always writes and what the runner should normally use. `Fixed`
     * exists for the screen that never goes quiet — an animation that loops, a spinner that outlives
     * the content behind it — where quiescence never arrives and the step times out instead.
     */
    private fun setWait(index: Int, strategy: WaitStrategy) = editSteps { steps ->
        steps.map { if (it.index == index) it.copy(waitStrategy = strategy) else it }
    }

    private fun toggleOptional(index: Int) = editSteps { steps ->
        steps.map { if (it.index == index) it.copy(isOptional = !it.isOptional) else it }
    }

    /**
     * Replaces a typed value with a vault reference. The old text is dropped, never archived:
     * `isPassword` misses OTP fields and card numbers, so this manual path is the real safety net.
     */
    private fun markSensitive(index: Int) = editSteps { steps ->
        steps.map { step ->
            if (step.index != index) return@map step
            when (val action = step.action) {
                is Action.TypeText -> step.copy(
                    action = Action.SensitiveInput(vaultRef = "case_${'$'}{caseId.value}_step_${'$'}index"),
                    screenshotRef = null,
                )
                is Action.SensitiveInput -> step
                else -> step
            }
        }
    }

    /**
     * Steps are numbered from one and [editSteps] renumbers after every edit, so a step's index is
     * its position — but the caller is a button on a row that may have been re-rendered since, so an
     * out-of-range index is a stale tap, not a bug worth crashing the editor over.
     */
    private fun moveStep(from: Int, to: Int) = editSteps { steps ->
        if (from !in 1..steps.size) return@editSteps steps
        val mutable = steps.toMutableList()
        val moving = mutable.removeAt(from - 1)
        mutable.add((to - 1).coerceIn(0, mutable.size), moving)
        mutable
    }

    /** Every edit renumbers, so a step's index is always its position. */
    private fun editSteps(transform: (List<Step>) -> List<Step>) {
        val current = state.value
        if (current.caseId == null) return
        viewModelScope.launch {
            val case = cases.observeCase(caseId).first() ?: return@launch
            val renumbered = transform(case.steps).mapIndexed { position, step -> step.copy(index = position + 1) }
            cases.replaceSteps(caseId, renumbered)
        }
    }

    private fun MutableStateFlow<Ephemeral>.update(block: (Ephemeral) -> Ephemeral) {
        value = block(value)
    }

    companion object {
        const val ARG_CASE_ID = "caseId"
    }
}

@Composable
fun CaseDetailRoute(
    onBack: () -> Unit,
    onRunCase: (CaseId, String) -> Unit,
    onReRecordStep: (CaseId, Int, com.replay.domain.model.AppRef, String) -> Unit,
    viewModel: CaseDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    CaseDetailScreen(state, onEvent = { event ->
        when {
            event is CaseDetailEvent.BackClicked -> onBack()
            event is CaseDetailEvent.RunCaseClicked -> state.caseId?.let { onRunCase(it, state.name) }
            event is CaseDetailEvent.ConfirmAccepted &&
                state.confirm is CaseDetailConfirm.ReRecordStep -> {
                val index = (state.confirm as CaseDetailConfirm.ReRecordStep).stepIndex
                val target = state.target
                if (state.caseId != null && target != null) {
                    onReRecordStep(state.caseId!!, index, target, state.name)
                }
                viewModel.onEvent(event)
            }

            // The case this screen is *of* is being deleted, so leaving is part of the action rather
            // than something the user does next: the alternative is a detail screen bound to a row
            // that no longer exists, which renders as a permanent loading spinner.
            event is CaseDetailEvent.ConfirmAccepted &&
                state.confirm is CaseDetailConfirm.DeleteCase -> {
                viewModel.onEvent(event)
                onBack()
            }

            else -> viewModel.onEvent(event)
        }
    })
}

// ─────────────────────────── domain → ui mapping ───────────────────────────

internal fun TestCase.toUiState(
    lastRunStatus: Status?,
    lastRunSummary: String?,
    failedStepIndex: Int?,
    failureMessage: String?,
    now: Long,
    filledSecrets: Set<String> = emptySet(),
): CaseDetailUiState {
    val groups = steps
        .groupBy { it.screenGroup ?: "Steps" }
        .map { (title, groupSteps) ->
            StepGroup(
                title = title,
                steps = groupSteps.map { step ->
                    StepRowUi(
                        index = step.index,
                        kind = step.action.kind(),
                        title = step.describe(),
                        selectorTag = step.selector?.strategy()?.shortLabel()
                            ?: "COORD".takeIf { step.fallbackCoords != null },
                        waitLabel = step.waitLabel(),
                        isAssertion = step.action is Action.Assert,
                        isOptional = step.isOptional,
                        isSensitive = step.action is Action.SensitiveInput,
                        secretMissing = (step.action as? Action.SensitiveInput)
                            ?.let { it.vaultRef !in filledSecrets } == true,
                        // Whether one was actually taken, not whether this kind of step could have
                        // had one. The platform rate-limits screenshots to one every 333 ms, so a
                        // flow tapped through quickly has them on some steps and not others, and a
                        // placeholder on a step with no image is a thumbnail that never loads.
                        hasScreenshot = step.screenshotRef != null,
                        failure = failureMessage.takeIf { step.index == failedStepIndex },
                    )
                }.toPersistentList(),
            )
        }
        .toPersistentList()

    return CaseDetailUiState(
        caseId = id,
        name = name,
        target = target,
        appLabel = target.label,
        appVersion = target.versionName.orEmpty(),
        appInitial = target.initial,
        deviceBadge = "${recordedOn.model} · ${recordedOn.androidRelease} · ${recordedOn.resolution}",
        lastRunStatus = lastRunStatus,
        lastRunSummary = lastRunSummary,
        stepCount = steps.size,
        assertionCount = assertionCount,
        exportState = lastExportedAtEpochMs
            ?.let { "exported ${formatRelative(it, now)}" }
            ?: "never exported",
        neverExported = lastExportedAtEpochMs == null,
        groups = groups,
    )
}

/** Which identifier the recorder captured — the resolver decides again at run time. */
internal fun Selector.strategy(): MatchStrategy = when {
    resourceId != null -> MatchStrategy.ByResourceId
    contentDesc != null -> MatchStrategy.ByContentDesc
    text != null -> MatchStrategy.ByText
    else -> MatchStrategy.ByCoordinates
}

internal fun Action.kind(): StepKind = when (this) {
    Action.Tap -> StepKind.Tap
    Action.LongPress -> StepKind.LongPress
    is Action.Swipe -> StepKind.Swipe
    is Action.TypeText -> StepKind.Type
    is Action.SensitiveInput -> StepKind.Sensitive
    is Action.KeyPress -> StepKind.Key
    is Action.Wait -> StepKind.Wait
    is Action.Assert -> StepKind.Assert
    is Action.LaunchApp -> StepKind.Launch
}

internal fun Step.waitLabel(): String = when (val action = action) {
    is Action.Assert -> "timeout ${action.assertion.timeoutMs.asSeconds()}"
    else -> when (val strategy = waitStrategy) {
        is WaitStrategy.Fixed -> "wait ${strategy.millis.asSeconds()}"
        is WaitStrategy.Settle -> "settle ≤ ${strategy.timeoutMs.asSeconds()}"
    }
}
