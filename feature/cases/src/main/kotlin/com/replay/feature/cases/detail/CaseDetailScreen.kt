package com.replay.feature.cases.detail

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.replay.domain.model.WaitStrategy
import com.replay.domain.usecase.asSeconds
import com.replay.core.designsystem.component.AppBarIconButton
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.HorizontalRule
import com.replay.core.designsystem.component.IconTileButton
import com.replay.core.designsystem.component.MetaRow
import com.replay.core.designsystem.component.PrimaryButton
import com.replay.core.designsystem.component.SecondaryButton
import com.replay.core.designsystem.component.StatusPill
import com.replay.core.designsystem.component.StepGroupHeader
import com.replay.core.designsystem.component.StepKind
import com.replay.core.designsystem.component.StepRow
import com.replay.core.designsystem.component.dashedBorder
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.Status
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.launch

/**
 * Screen 05 — case detail and step editor.
 *
 * Built for 50+ steps: sticky screen-group headers chunk the list, the right-edge scrubber jumps
 * between groups, and the run summary stays pinned in the header.
 */
@Composable
fun CaseDetailScreen(
    state: CaseDetailUiState,
    onEvent: (CaseDetailEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    val listState = rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    Box(modifier.fillMaxSize().background(colors.background)) {
        Scaffold(containerColor = colors.background, topBar = { CaseHeader(state, onEvent) }) { padding ->
            Box(Modifier.padding(padding).fillMaxSize()) {
                LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                    state.groups.forEach { group ->
                        item(key = "group-${group.title}") {
                            StepGroupHeader(group.title, group.count)
                        }
                        items(
                            count = group.steps.size,
                            key = { "step-${group.steps[it].index}" },
                        ) { indexInGroup ->
                            val step = group.steps[indexInGroup]
                            if (state.reordering) {
                                ReorderableStepRow(
                                    step = step,
                                    canMoveUp = step.index > 1,
                                    canMoveDown = step.index < state.stepCount,
                                    onMove = { to -> onEvent(CaseDetailEvent.MoveStep(step.index, to)) },
                                )
                            } else {
                                SwipeableStepRow(
                                    step = step,
                                    revealed = state.revealedStepIndex == step.index,
                                    onReveal = { onEvent(CaseDetailEvent.StepRevealToggled(if (it) step.index else null)) },
                                    onDelete = { onEvent(CaseDetailEvent.DeleteStepRequested(step.index)) },
                                    onClick = { onEvent(CaseDetailEvent.StepClicked(step.index)) },
                                    onOverflow = { onEvent(CaseDetailEvent.StepMenuOpened(step.index)) },
                                )
                            }
                            HorizontalRule(color = colors.divider)
                        }
                    }
                    item { Box(Modifier.height(24.dp)) }
                }

                if (state.groups.size > 1) {
                    GroupScrubber(
                        groupCount = state.groups.size,
                        activeIndex = activeGroupIndex(listState.firstVisibleItemIndex, state),
                        modifier = Modifier.align(Alignment.CenterEnd).padding(end = 4.dp),
                        onSelect = { groupIndex ->
                            onEvent(CaseDetailEvent.GroupJumpRequested(groupIndex))
                            scope.launch { listState.animateScrollToItem(itemIndexOfGroup(groupIndex, state)) }
                        },
                    )
                }
            }
        }

        state.menuStepIndex?.let { index ->
            StepOverflowMenu(
                stepIndex = index,
                waitLabel = state.menuWaitLabel,
                onDismiss = { onEvent(CaseDetailEvent.StepMenuDismissed) },
                onEvent = onEvent,
            )
        }

        if (state.overflowOpen) {
            CaseOverflowMenu(onDismiss = { onEvent(CaseDetailEvent.OverflowDismissed) }, onEvent = onEvent)
        }

        state.secretPrompt?.let { prompt ->
            SecretPromptCard(prompt = prompt, onEvent = onEvent, modifier = Modifier.align(Alignment.BottomCenter))
        }

        state.waitPrompt?.let { prompt ->
            WaitPromptCard(prompt = prompt, onEvent = onEvent, modifier = Modifier.align(Alignment.BottomCenter))
        }

        state.confirm?.let { confirm ->
            ConfirmCard(confirm = confirm, onEvent = onEvent, modifier = Modifier.align(Alignment.BottomCenter))
        }
    }
}

@Composable
private fun CaseHeader(state: CaseDetailUiState, onEvent: (CaseDetailEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.background)
            .padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppBarIconButton(onClick = { onEvent(CaseDetailEvent.BackClicked) }, size = 32.dp) {
                Glyph.ArrowBack(colors.textSecondary)
            }
            Box(Modifier.weight(1f))
            AppBarIconButton(onClick = { onEvent(CaseDetailEvent.ReorderClicked) }) { Glyph.Sort(colors.textSecondary) }
            AppBarIconButton(onClick = { onEvent(CaseDetailEvent.OverflowClicked) }) { Glyph.Overflow(colors.textSecondary, size = 18.dp) }
        }

        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            ReplayText(state.name, ReplayTheme.typography.pageTitle, maxLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                AppChip(state.appInitial, state.appLabel, state.appVersion)
                com.replay.core.designsystem.component.DeviceBadge(state.deviceBadge, mismatch = state.deviceMismatch)
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(
                label = "Run case",
                onClick = { onEvent(CaseDetailEvent.RunCaseClicked) },
                modifier = Modifier.weight(1f),
                height = 44.dp,
                leading = { Glyph.Play(colors.onAccent, size = 10.dp) },
            )
            IconTileButton(
                onClick = { onEvent(CaseDetailEvent.AddStepClicked) },
                size = 44.dp,
                borderColor = colors.borderStrong,
            ) { Glyph.Plus(colors.textSecondary, size = 14.dp) }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            state.lastRunSummary?.let { summary ->
                val tone = when (state.lastRunStatus) {
                    Status.Failed -> colors.statusFailedText
                    Status.Healed -> colors.statusHealedText
                    Status.Passed -> colors.statusPassedText
                    else -> colors.textSecondary
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        Modifier
                            .size(5.dp)
                            .background(tone, androidx.compose.foundation.shape.CircleShape),
                    )
                    ReplayText(summary, ReplayTheme.typography.meta, color = tone, maxLines = 1)
                }
            }
            MetaRow(listOf("${state.stepCount} steps", "${state.assertionCount} assertions"))
        }

        // Export is the only backup that exists, so an unexported case says so on its own screen.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            com.replay.core.designsystem.component.MonoTag(
                text = state.exportState.uppercase(),
                background = if (state.neverExported) colors.statusHealedWash else colors.surfaceSunken,
                contentColor = if (state.neverExported) colors.statusHealedText else colors.textTertiary,
            )
            com.replay.core.designsystem.component.TextAction(
                label = "Export",
                onClick = { onEvent(CaseDetailEvent.ExportClicked) },
            )
        }
        HorizontalRule(color = colors.divider)
    }
}

@Composable
private fun AppChip(initial: Char, label: String, version: String) {
    val colors = ReplayTheme.colors
    Row(
        Modifier
            .height(24.dp)
            .background(colors.surfaceSunken, RoundedCornerShape(6.dp))
            .border(1.dp, colors.border, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(14.dp).background(colors.borderStrong, RoundedCornerShape(4.dp)),
            contentAlignment = Alignment.Center,
        ) {
            ReplayText(
                initial.toString(),
                ReplayTheme.typography.tag.copy(fontSize = androidx.compose.ui.unit.TextUnit(8f, androidx.compose.ui.unit.TextUnitType.Sp)),
                color = colors.accentText,
            )
        }
        ReplayText(label, ReplayTheme.typography.bodySmall, color = colors.textPrimary.copy(alpha = 0.85f), maxLines = 1)
        ReplayText(version, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textDisabled)
    }
}

/**
 * Swipe left to reveal delete. The row only tracks a revealed/not-revealed state — the actual
 * deletion is a confirmed event, never a side effect of the gesture.
 */
@Composable
private fun SwipeableStepRow(
    step: StepRowUi,
    revealed: Boolean,
    onReveal: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onClick: () -> Unit,
    onOverflow: () -> Unit,
) {
    val colors = ReplayTheme.colors
    val offset by animateDpAsState(if (revealed) (-88).dp else 0.dp, label = "swipe-offset")

    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .align(Alignment.CenterEnd)
                .width(88.dp)
                .height(64.dp)
                .background(colors.statusFailedWash)
                .clickable(onClick = onDelete),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Glyph.Trash(colors.statusFailedText)
                ReplayText("Delete", ReplayTheme.typography.tag, color = colors.statusFailedText)
            }
        }
        Box(
            Modifier
                .offset(x = offset)
                .background(colors.background)
                .pointerInput(step.index) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        if (dragAmount < -8f) onReveal(true) else if (dragAmount > 8f) onReveal(false)
                    }
                },
        ) {
            StepRow(
                index = step.index,
                kind = step.kind,
                title = step.title,
                subtitleTag = if (step.isSensitive) "VAULT" else step.selectorTag,
                // A sensitive step with no stored value cannot pass, and it takes every step after
                // it down as Skipped. Saying so on the row turns a mid-run failure into something
                // fixable before the run starts.
                subtitle = step.failure
                    ?: "No value set — the run will fail here".takeIf { step.secretMissing }
                    ?: step.waitLabel,
                subtitleColor = if (step.failure != null || step.secretMissing) {
                    colors.statusFailedText
                } else {
                    null
                },
                accentRule = when {
                    step.failure != null || step.secretMissing -> colors.statusFailed
                    step.isAssertion -> colors.accent
                    else -> null
                },
                dimmed = step.isOptional,
                thumbnail = step.hasScreenshot && !step.isAssertion && !step.isSensitive,
                onClick = onClick,
                onOverflow = onOverflow,
            )
        }
    }
}

/**
 * A step in reorder mode: no swipe, no overflow, one position at a time.
 *
 * Deliberately not drag-and-drop. The list is grouped by the screen each step was recorded on, and a
 * drag that crosses a group header has to decide what that means — does the step change screens, and
 * if so is the grouping still true? Moving past one neighbour never raises the question, and it is
 * what reordering a recorded case actually is: a step that fired a frame too early.
 */
@Composable
private fun ReorderableStepRow(
    step: StepRowUi,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMove: (Int) -> Unit,
) {
    val colors = ReplayTheme.colors
    Box(Modifier.fillMaxWidth().background(colors.background)) {
        StepRow(
            index = step.index,
            kind = step.kind,
            title = step.title,
            subtitleTag = if (step.isSensitive) "VAULT" else step.selectorTag,
            subtitle = step.waitLabel,
            dimmed = step.isOptional,
            // The thumbnail is the first thing to go: in reorder mode the row is a handle, and the
            // only thing that matters about it is which position it is in.
            thumbnail = false,
            onClick = {},
            onOverflow = {},
        )
        Row(
            Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp)
                .background(colors.surfaceRaised, RoundedCornerShape(ReplayTheme.radii.menu))
                .border(1.dp, colors.borderStrong, RoundedCornerShape(ReplayTheme.radii.menu)),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MoveButton(Glyph.ChevronDirection.Up, enabled = canMoveUp) { onMove(step.index - 1) }
            MoveButton(Glyph.ChevronDirection.Down, enabled = canMoveDown) { onMove(step.index + 1) }
        }
    }
}

@Composable
private fun MoveButton(
    direction: Glyph.ChevronDirection,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val colors = ReplayTheme.colors
    Box(
        Modifier
            .size(40.dp)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Glyph.Chevron(
            color = if (enabled) colors.textSecondary else colors.textDisabled,
            direction = direction,
        )
    }
}

/**
 * How long the runner should wait after this step.
 *
 * Settle is offered first and named for what it does, because it is what the recorder writes and
 * what should stay unless a screen has proved it cannot go quiet. The fixed options exist for that
 * screen — a looping animation, a spinner that outlives the content behind it — where quiescence
 * never arrives and the step times out instead of proceeding.
 */
@Composable
private fun WaitPromptCard(
    prompt: WaitPrompt,
    onEvent: (CaseDetailEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable { onEvent(CaseDetailEvent.WaitDismissed) },
    ) {
        Column(
            modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(16.dp)
                .background(colors.surfaceRaised, RoundedCornerShape(ReplayTheme.radii.card))
                .border(1.dp, colors.borderStrong, RoundedCornerShape(ReplayTheme.radii.card))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ReplayText("Wait after step ${prompt.stepIndex}", ReplayTheme.typography.sheetTitle, color = colors.textPrimary)
            ReplayText(
                "Settle waits for the screen to stop changing. Use a fixed wait only where it never does.",
                ReplayTheme.typography.bodySmall,
                color = colors.textSecondary,
            )

            WaitOption(
                label = "Settle",
                detail = "until quiet, up to 5s",
                selected = prompt.isSettle,
            ) { onEvent(CaseDetailEvent.WaitChosen(WaitStrategy.Settle())) }

            FIXED_WAITS.forEach { millis ->
                WaitOption(
                    label = "Fixed ${millis.asSeconds()}",
                    detail = null,
                    selected = prompt.fixedMillis == millis,
                ) { onEvent(CaseDetailEvent.WaitChosen(WaitStrategy.Fixed(millis))) }
            }
        }
    }
}

@Composable
private fun WaitOption(
    label: String,
    detail: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = ReplayTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .background(
                if (selected) colors.accentWash else colors.surfaceSunken,
                RoundedCornerShape(ReplayTheme.radii.menu),
            )
            .border(
                1.dp,
                if (selected) colors.accent else colors.border,
                RoundedCornerShape(ReplayTheme.radii.menu),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ReplayText(
            label,
            ReplayTheme.typography.bodySmall,
            color = if (selected) colors.accentText else colors.textPrimary,
        )
        detail?.let { ReplayText(it, ReplayTheme.typography.tag, color = colors.textTertiary) }
    }
}

/** The only fixed waits offered. A picker with a free-text field invites 30s "fixes". */
private val FIXED_WAITS = listOf(500L, 1_000L, 2_000L, 5_000L)

/** Right-edge scrubber: one tick per screen group, the active one widened. */
@Composable
private fun GroupScrubber(
    groupCount: Int,
    activeIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) = Column(
    modifier,
    verticalArrangement = Arrangement.spacedBy(5.dp),
    horizontalAlignment = Alignment.End,
) {
    repeat(groupCount) { index ->
        val active = index == activeIndex
        Box(
            Modifier
                .size(if (active) 28.dp else 20.dp, 3.dp)
                .background(
                    if (active) ReplayTheme.colors.accent else ReplayTheme.colors.borderStrong,
                    RoundedCornerShape(2.dp),
                )
                .clickable { onSelect(index) },
        )
    }
}

/**
 * Where a credential actually gets supplied.
 *
 * A sensitive step stores only a vault reference, which is what makes a case safe to share — and,
 * until this existed, what made one impossible to run: the step failed with "No vault entry named …"
 * and there was no screen anywhere on which to create one.
 *
 * The value goes straight to the vault under the step's own reference name. It is never written back
 * onto the step, so it stays out of the database row and out of the M5 JSON export.
 */
@Composable
private fun SecretPromptCard(
    prompt: SecretPrompt,
    onEvent: (CaseDetailEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    var value by androidx.compose.runtime.saveable.rememberSaveable(prompt.vaultRef) {
        androidx.compose.runtime.mutableStateOf("")
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable { onEvent(CaseDetailEvent.SecretDismissed) },
    ) {
        Column(
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 22.dp)
                .background(colors.surfaceRaised, RoundedCornerShape(ReplayTheme.radii.menu))
                .border(1.dp, colors.borderStrong, RoundedCornerShape(ReplayTheme.radii.menu))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ReplayText("Value for step ${prompt.stepIndex}", ReplayTheme.typography.rowTitle)
            ReplayText(
                if (prompt.alreadySet) {
                    "A value is already stored for \"${prompt.vaultRef}\". Entering a new one replaces it."
                } else {
                    "Stored on this device only, under \"${prompt.vaultRef}\". It never enters the case, " +
                        "the database row or an export."
                },
                ReplayTheme.typography.bodySmall,
                color = colors.textTertiary,
            )
            androidx.compose.material3.OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    label = "Cancel",
                    onClick = { onEvent(CaseDetailEvent.SecretDismissed) },
                    modifier = Modifier.weight(1f),
                )
                PrimaryButton(
                    label = "Save value",
                    onClick = { onEvent(CaseDetailEvent.SecretEntered(value)) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CaseOverflowMenu(
    onDismiss: () -> Unit,
    onEvent: (CaseDetailEvent) -> Unit,
) {
    val colors = ReplayTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(onClick = onDismiss),
    ) {
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = 16.dp, top = 64.dp)
                .width(238.dp)
                .background(colors.surfaceRaised, RoundedCornerShape(ReplayTheme.radii.menu))
                .border(1.dp, colors.borderStrong, RoundedCornerShape(ReplayTheme.radii.menu))
                .padding(6.dp),
        ) {
            MenuItem("Export case", onClick = { onEvent(CaseDetailEvent.ExportClicked) }) {
                Glyph.ArrowUp(colors.textSecondary, size = 12.dp)
            }
            Box(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) { HorizontalRule(color = colors.borderStrong) }
            MenuItem(
                "Delete case",
                tint = colors.statusFailedText,
                onClick = { onEvent(CaseDetailEvent.DeleteCaseRequested) },
            ) { Glyph.Trash(colors.statusFailedText, size = 12.dp) }
        }
    }
}

@Composable
private fun StepOverflowMenu(
    stepIndex: Int,
    waitLabel: String,
    onDismiss: () -> Unit,
    onEvent: (CaseDetailEvent) -> Unit,
) {
    val colors = ReplayTheme.colors
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(onClick = onDismiss),
    ) {
        Column(
            Modifier
                .align(Alignment.TopEnd)
                .padding(end = 16.dp, top = 250.dp)
                .width(238.dp)
                .background(colors.surfaceRaised, RoundedCornerShape(ReplayTheme.radii.menu))
                .border(1.dp, colors.borderStrong, RoundedCornerShape(ReplayTheme.radii.menu))
                .padding(6.dp),
        ) {
            MenuItem("Edit wait", trailing = waitLabel, onClick = { onEvent(CaseDetailEvent.EditWaitClicked(stepIndex)) }) {
                Glyph.Clock(colors.textSecondary)
            }
            MenuItem("Mark optional", onClick = { onEvent(CaseDetailEvent.MarkOptionalToggled(stepIndex)) }) {
                Glyph.Chevron(colors.textSecondary, Glyph.ChevronDirection.Right, size = 12.dp)
            }
            MenuItem("Mark sensitive", onClick = { onEvent(CaseDetailEvent.MarkSensitiveToggled(stepIndex)) }) {
                Glyph.Lock(colors.textSecondary, size = 12.dp)
            }
            MenuItem("Set value", onClick = { onEvent(CaseDetailEvent.SetSecretRequested(stepIndex)) }) {
                Glyph.Keyboard(colors.textSecondary, size = 12.dp)
            }
            MenuItem("Insert assertion above", onClick = { onEvent(CaseDetailEvent.InsertAssertionAbove(stepIndex)) }) {
                com.replay.core.designsystem.component.AssertMark(colors.textSecondary)
            }
            MenuItem("Re-record this step", onClick = { onEvent(CaseDetailEvent.ReRecordStepRequested(stepIndex)) }) {
                Glyph.Record(colors.textSecondary, size = 10.dp)
            }
            Box(Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) { HorizontalRule(color = colors.borderStrong) }
            MenuItem(
                "Delete step",
                tint = colors.statusFailedText,
                onClick = { onEvent(CaseDetailEvent.DeleteStepRequested(stepIndex)) },
            ) { Glyph.Trash(colors.statusFailedText, size = 12.dp) }
        }
    }
}

@Composable
private fun MenuItem(
    label: String,
    onClick: () -> Unit,
    trailing: String? = null,
    tint: androidx.compose.ui.graphics.Color = ReplayTheme.colors.textPrimary,
    icon: @Composable () -> Unit,
) = Row(
    Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(9.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 11.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(11.dp),
) {
    Box(Modifier.width(16.dp), contentAlignment = Alignment.Center) { icon() }
    ReplayText(label, ReplayTheme.typography.stepTitle, color = tint, modifier = Modifier.weight(1f, fill = false))
    trailing?.let {
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            ReplayText(it, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = ReplayTheme.colors.textDisabled)
        }
    }
}

@Composable
private fun ConfirmCard(
    confirm: CaseDetailConfirm,
    onEvent: (CaseDetailEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    val (title, body, accept) = when (confirm) {
        is CaseDetailConfirm.ReRecordStep -> Triple(
            "Re-record step ${confirm.stepIndex}?",
            // Says what happens, including the part the user has to do. The previous copy promised
            // that steps 1 to N-1 would replay first to get them back to the right screen; nothing
            // did that, and a confirmation that describes a feature which does not exist is worse
            // than no confirmation at all.
            "Get ${confirm.describedAs} on screen, then record the action again. Whatever you record " +
                "replaces this step — one action or several — and the rest of the case is untouched. " +
                "Recording nothing deletes the step.",
            "Record",
        )

        is CaseDetailConfirm.DeleteStep -> Triple(
            "Delete step ${confirm.stepIndex}?",
            "The remaining steps are renumbered. This cannot be undone.",
            "Delete",
        )

        is CaseDetailConfirm.DeleteCase -> Triple(
            "Delete “${confirm.name}”?",
            buildString {
                append("All ${confirm.stepCount} steps and this case's run history go with it. ")
                // There is no backend and no auto-backup, so an export is the only other copy that
                // can exist. Saying so at the moment of deletion is the only place it still helps.
                append(
                    if (confirm.neverExported) {
                        "It has never been exported, so this is the only copy."
                    } else {
                        "Your last export is unaffected."
                    },
                )
            },
            "Delete case",
        )
    }

    Column(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 22.dp)
            .background(colors.surfaceRaised, RoundedCornerShape(ReplayTheme.radii.menu))
            .border(1.dp, colors.borderStrong, RoundedCornerShape(ReplayTheme.radii.menu))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        ReplayText(title, ReplayTheme.typography.sectionTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp)))
        ReplayText(body, ReplayTheme.typography.bodySmall, color = colors.textTertiary)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            SecondaryButton(
                label = "Cancel",
                onClick = { onEvent(CaseDetailEvent.ConfirmDismissed) },
                modifier = Modifier.weight(1f),
                height = 42.dp,
                contentColor = colors.textSecondary,
            )
            PrimaryButton(
                label = accept,
                onClick = { onEvent(CaseDetailEvent.ConfirmAccepted) },
                modifier = Modifier.weight(1f),
                height = 42.dp,
            )
        }
    }
}

private fun activeGroupIndex(firstVisibleItem: Int, state: CaseDetailUiState): Int {
    var cursor = 0
    state.groups.forEachIndexed { index, group ->
        val next = cursor + 1 + group.steps.size
        if (firstVisibleItem < next) return index
        cursor = next
    }
    return state.groups.lastIndex.coerceAtLeast(0)
}

private fun itemIndexOfGroup(groupIndex: Int, state: CaseDetailUiState): Int {
    var cursor = 0
    for (index in 0 until groupIndex) cursor += 1 + state.groups[index].steps.size
    return cursor
}

// ─────────────────────────────── previews ───────────────────────────────

private val previewState = CaseDetailUiState(
    name = "Guest checkout — card payment",
    appLabel = "Shop Demo",
    appVersion = "4.8.2",
    appInitial = 'S',
    deviceBadge = "Pixel 7 · A14 · 1080×2400",
    lastRunStatus = Status.Failed,
    lastRunSummary = "Failed at step 19",
    stepCount = 28,
    assertionCount = 3,
    exportState = "exported 6d ago",
    neverExported = false,
    groups = persistentListOf(
        StepGroup(
            "Cart",
            persistentListOf(
                StepRowUi(1, StepKind.Tap, "Tap “Cart”", "ID", "wait 0.4s"),
                StepRowUi(2, StepKind.Swipe, "Scroll down 640 px", "COORD", "wait 0.3s"),
                StepRowUi(3, StepKind.Assert, "Assert “2 items” is visible", "TEXT", "timeout 5s", isAssertion = true, hasScreenshot = false),
                StepRowUi(4, StepKind.Tap, "Tap “Checkout”", "ID", "wait 0.9s"),
            ).toPersistentList(),
        ),
        StepGroup(
            "Checkout",
            persistentListOf(
                StepRowUi(5, StepKind.Tap, "Tap “Continue to payment”", "ID", "wait 1.2s"),
                StepRowUi(6, StepKind.Type, "Type “4242 4242 4242 4242”", "ID", "wait 0.2s"),
                StepRowUi(7, StepKind.Tap, "Tap “Save card for later”", "ID", "wait 0.3s"),
                StepRowUi(8, StepKind.Sensitive, "Type shopdemo_test_card_cvv (from vault)", null, "wait 0.2s", isSensitive = true),
            ).toPersistentList(),
        ),
    ),
)

@Preview(name = "5a · step list", widthDp = 360, heightDp = 780)
@Composable
private fun CaseDetailPreview() = ReplayTheme(darkTheme = true) { CaseDetailScreen(previewState, {}) }

@Preview(name = "5b · overflow + confirm", widthDp = 360, heightDp = 780)
@Composable
private fun CaseDetailMenuPreview() = ReplayTheme(darkTheme = true) {
    CaseDetailScreen(
        previewState.copy(
            menuStepIndex = 6,
            menuWaitLabel = "0.2s",
            confirm = CaseDetailConfirm.ReRecordStep(stepIndex = 6, describedAs = "the checkout screen"),
        ),
        {},
    )
}
