package com.replay.feature.cases.list

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.component.AppBarIconButton
import com.replay.core.designsystem.component.BottomBar
import com.replay.core.designsystem.component.EmptyState
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.HorizontalRule
import com.replay.core.designsystem.component.IconTileButton
import com.replay.core.designsystem.component.MetaRow
import com.replay.core.designsystem.component.PrimaryButton
import com.replay.core.designsystem.component.ReplayChip
import com.replay.core.designsystem.component.SearchField
import com.replay.core.designsystem.component.SecondaryButton
import com.replay.core.designsystem.component.SectionLabel
import com.replay.core.designsystem.component.ServiceStatusFooter
import com.replay.core.designsystem.component.StatusPill
import com.replay.core.designsystem.component.TextAction
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.CaseId
import com.replay.domain.model.Status
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toPersistentList

/**
 * Screen 01 — the home list.
 *
 * Stateless on purpose: every variant in the canvas (filtered, multi-select, empty) is one
 * [CasesUiState] away, which is also what makes it previewable and screenshot-testable.
 */
@Composable
fun CasesScreen(
    state: CasesUiState,
    onEvent: (CasesEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            if (state.inSelectionMode) {
                SelectionTopBar(state, onEvent)
            } else {
                CasesTopBar(state, onEvent)
            }
        },
        bottomBar = {
            when {
                state.inSelectionMode -> SelectionBottomBar(onEvent)
                state.isEmpty -> Unit
                else -> CasesBottomBar(onEvent)
            }
        },
        floatingActionButton = {
            if (!state.inSelectionMode && !state.isEmpty) RecordFab(onClick = { onEvent(CasesEvent.RecordClicked) })
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            when {
                state.isEmpty -> Column(Modifier.fillMaxSize()) {
                    EmptyState(
                        modifier = Modifier.weight(1f),
                        title = "No test cases yet",
                        body = "Open the app you want to test, hit record, and walk through it the way a user would. " +
                            "Replay saves every tap as a step you can replay later.",
                        primaryLabel = "Record first case",
                        onPrimary = { onEvent(CasesEvent.RecordClicked) },
                        secondaryLabel = "See how recording works",
                        onSecondary = { onEvent(CasesEvent.LearnRecordingClicked) },
                    )
                    ServiceStatusFooter(enabled = state.accessibilityEnabled)
                }

                else -> CaseList(state, onEvent)
            }
        }
    }
}

@Composable
private fun CasesTopBar(state: CasesUiState, onEvent: (CasesEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(Modifier.background(colors.background)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReplayText("Test cases", ReplayTheme.typography.screenTitle, modifier = Modifier.weight(1f))
            AppBarIconButton(onClick = { onEvent(CasesEvent.SortClicked) }) {
                Glyph.Sort(colors.textSecondary)
            }
            AppBarIconButton(onClick = { onEvent(CasesEvent.OverflowClicked) }) {
                Glyph.Overflow(colors.textSecondary, size = 18.dp)
            }
        }
        Box(Modifier.padding(horizontal = 18.dp).padding(bottom = 12.dp)) {
            SearchField(
                value = state.query,
                placeholder = "Search cases and steps",
                onValueChange = { onEvent(CasesEvent.QueryChanged(it)) },
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ReplayChip(
                label = "Failed",
                selected = state.statusFilter == Status.Failed,
                trailingCount = state.statusFilterCount.takeIf { it > 0 },
                onClick = { onEvent(CasesEvent.StatusFilterToggled(Status.Failed)) },
            )
            state.tags.forEach { tag ->
                ReplayChip(
                    label = tag.label,
                    selected = tag.selected,
                    onClick = { onEvent(CasesEvent.TagToggled(tag.label)) },
                )
            }
            ReplayChip(label = "+ Tag", dashed = true, onClick = { onEvent(CasesEvent.AddTagClicked) })
        }
    }
}

@Composable
private fun SelectionTopBar(state: CasesUiState, onEvent: (CasesEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.surface)
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(24.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                AppBarIconButton(onClick = { onEvent(CasesEvent.SelectionCleared) }, size = 24.dp) {
                    Glyph.Cross(colors.textSecondary, size = 14.dp)
                }
            }
            ReplayText(
                "${state.selection.size} selected",
                ReplayTheme.typography.sectionTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(17f, androidx.compose.ui.unit.TextUnitType.Sp)),
                modifier = Modifier.weight(1f),
            )
            TextAction("Select all", onClick = { onEvent(CasesEvent.SelectAllClicked) })
        }
        HorizontalRule(color = colors.border)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CaseList(state: CasesUiState, onEvent: (CasesEvent) -> Unit) {
    val colors = ReplayTheme.colors
    LazyColumn(Modifier.fillMaxSize()) {
        if (!state.inSelectionMode) {
            item {
                SectionLabel(
                    state.listHeader,
                    Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 8.dp),
                )
            }
        }
        items(state.rows, key = { it.id.value }) { row ->
            val selected = row.id in state.selection
            Column(
                Modifier
                    .fillMaxWidth()
                    .then(if (selected) Modifier.background(colors.accentWash) else Modifier)
                    .combinedClickable(
                        onClick = {
                            if (state.inSelectionMode) {
                                onEvent(CasesEvent.CaseLongPressed(row.id))
                            } else {
                                onEvent(CasesEvent.CaseClicked(row.id))
                            }
                        },
                        onLongClick = { onEvent(CasesEvent.CaseLongPressed(row.id)) },
                    ),
            ) {
                HorizontalRule(color = colors.divider)
                Row(
                    Modifier.padding(horizontal = 18.dp, vertical = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    if (state.inSelectionMode) SelectionCheckbox(selected)
                    Column(
                        Modifier.weight(1f).alpha(if (row.muted) 0.75f else 1f),
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ReplayText(row.name, ReplayTheme.typography.rowTitle, modifier = Modifier.weight(1f), maxLines = 1)
                            StatusPill(row.status, label = row.statusLabel, compact = true)
                        }
                        MetaRow(listOf("${row.stepCount} steps", row.lastDuration, row.lastRun))
                    }
                }
            }
        }
        item { Box(Modifier.height(96.dp)) }
    }
}

@Composable
private fun SelectionCheckbox(selected: Boolean) {
    val colors = ReplayTheme.colors
    Box(
        Modifier
            .size(20.dp)
            .then(
                if (selected) {
                    Modifier.background(colors.accent, RoundedCornerShape(5.dp))
                } else {
                    Modifier.border(1.5.dp, colors.borderStrong, RoundedCornerShape(5.dp))
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Glyph.Check(colors.onAccent, size = 12.dp, strokeWidth = 2.dp)
    }
}

@Composable
private fun CasesBottomBar(onEvent: (CasesEvent) -> Unit) = BottomBar {
    SecondaryButton(
        label = "Run all",
        onClick = { onEvent(CasesEvent.RunAllClicked) },
        modifier = Modifier.weight(1f),
        borderColor = ReplayTheme.colors.borderStrong,
        leading = { Glyph.Play(ReplayTheme.colors.textPrimary, size = 10.dp) },
    )
    IconTileButton(onClick = { onEvent(CasesEvent.SuitesClicked) }) {
        SuitesGlyph()
    }
}

@Composable
private fun SelectionBottomBar(onEvent: (CasesEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        HorizontalRule(color = colors.border)
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 12.dp, bottom = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PrimaryButton(
                label = "Run selected",
                onClick = { onEvent(CasesEvent.RunSelectedClicked) },
                modifier = Modifier.weight(1f),
                leading = { Glyph.Play(colors.onAccent, size = 10.dp) },
            )
            IconTileButton(
                onClick = { onEvent(CasesEvent.AddSelectedToSuiteClicked) },
                borderColor = colors.borderStrong,
            ) { SuitesGlyph() }
            IconTileButton(
                onClick = { onEvent(CasesEvent.DeleteSelectedClicked) },
                borderColor = colors.statusFailedBorder,
            ) { Glyph.Trash(colors.statusFailedText) }
        }
    }
}

/** Stacked-rows mark standing for "suites". */
@Composable
private fun SuitesGlyph() {
    val color = ReplayTheme.colors.textSecondary
    Column(verticalArrangement = Arrangement.spacedBy(2.5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        repeat(3) { Box(Modifier.size(14.dp, 2.5.dp).background(color, RoundedCornerShape(1.dp))) }
    }
}

@Composable
private fun RecordFab(onClick: () -> Unit) {
    val colors = ReplayTheme.colors
    Box(
        Modifier
            .size(58.dp)
            .background(colors.accent, CircleShape)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(16.dp).background(colors.background, CircleShape))
    }
}

// ─────────────────────────────── previews ───────────────────────────────

private val previewState = CasesUiState(
    statusFilter = Status.Failed,
    statusFilterCount = 2,
    tags = persistentListOf(TagFilter("checkout", false), TagFilter("smoke", false)),
    totalCases = 12,
    targetAppLabel = "Shop Demo",
    rows = persistentListOf(
        CaseRow(CaseId("1"), "Guest checkout — card payment", Status.Failed, "Failed", 28, "1m 12s", "4h ago"),
        CaseRow(CaseId("2"), "Add to cart from search", Status.Passed, "Passed", 14, "38s", "4h ago"),
        CaseRow(CaseId("3"), "Apply promo code", Status.Healed, "Healed", 9, "24s", "Yesterday"),
        CaseRow(CaseId("4"), "Sign in with saved account", Status.Skipped, "Skipped", 11, "—", "Yesterday"),
        CaseRow(CaseId("5"), "Wishlist → cart handoff", Status.Pending, "Draft", 6, "never run", "2d ago"),
        CaseRow(CaseId("6"), "Address book — edit default", Status.Passed, "Passed", 19, "52s", "3d ago", muted = true),
    ),
)

@Preview(name = "1a · default, filtered", widthDp = 360, heightDp = 780)
@Composable
private fun CasesPreview() = ReplayTheme(darkTheme = true) { CasesScreen(previewState, {}) }

@Preview(name = "1b · multi-select", widthDp = 360, heightDp = 780)
@Composable
private fun CasesSelectionPreview() = ReplayTheme(darkTheme = true) {
    CasesScreen(previewState.copy(selection = persistentSetOf(CaseId("1"), CaseId("2"), CaseId("4"))), {})
}

@Preview(name = "1c · empty", widthDp = 360, heightDp = 780)
@Composable
private fun CasesEmptyPreview() = ReplayTheme(darkTheme = true) {
    CasesScreen(CasesUiState(rows = persistentListOf<CaseRow>().toPersistentList()), {})
}

@Preview(name = "1d · light", widthDp = 360, heightDp = 780)
@Composable
private fun CasesLightPreview() = ReplayTheme(darkTheme = false) { CasesScreen(previewState, {}) }
