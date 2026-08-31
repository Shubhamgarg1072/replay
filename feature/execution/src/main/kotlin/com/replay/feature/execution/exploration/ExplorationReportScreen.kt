package com.replay.feature.execution.exploration

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.component.AppBarIconButton
import com.replay.core.designsystem.component.EmptyState
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.HorizontalRule
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.FindingKind
import kotlinx.collections.immutable.persistentListOf

/**
 * What a crawl found.
 *
 * **The most important thing about this screen is what it does not have** (REPLAY.md decision 22):
 * no status pill, no PASSED, no green. A run report is built around a verdict because a run repeats;
 * a crawl goes somewhere different every time, so the honest thing it can show is a list of things
 * worth a look and an honest account of what it did not touch.
 *
 * "Nothing stood out" is the empty state rather than "Passed", because a crawl that found nothing
 * means nobody has looked at the rest of the app — not that the rest of the app is good.
 */
@Composable
fun ExplorationReportScreen(
    state: ExplorationReportUiState,
    onEvent: (ExplorationReportEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors

    Scaffold(
        containerColor = colors.background,
        topBar = { Header(state, onEvent) },
        modifier = modifier,
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            if (state.findings.isEmpty() && !state.loading) {
                item {
                    EmptyState(
                        title = "Nothing stood out",
                        // Says what was and was not covered, so the absence of findings is not read
                        // as a clean bill of health.
                        body = "${state.coverage}. That is what was explored — not the whole app.",
                    )
                }
            }

            items(state.findings.size) { index ->
                FindingRow(state.findings[index])
                HorizontalRule(color = colors.divider)
            }

            if (state.skipped.isNotEmpty()) {
                item { SkippedSection(state, onEvent) }
            }

            item { Box(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun Header(state: ExplorationReportUiState, onEvent: (ExplorationReportEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.background)
            .padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppBarIconButton(onClick = { onEvent(ExplorationReportEvent.BackClicked) }, size = 32.dp) {
                Glyph.ArrowBack(colors.textSecondary)
            }
            Box(Modifier.weight(1f))
            if (state.running) {
                com.replay.core.designsystem.component.TextAction(
                    label = "Stop",
                    onClick = { onEvent(ExplorationReportEvent.StopClicked) },
                )
            }
        }

        // The count, never a verdict.
        ReplayText(state.headline, ReplayTheme.typography.pageTitle, color = colors.textPrimary)

        ReplayText(
            "${state.appLabel} · ${state.coverage}",
            ReplayTheme.typography.bodySmall,
            color = colors.textSecondary,
        )
        ReplayText(
            "${state.startedLabel} · ended: ${state.endedBecause}",
            ReplayTheme.typography.meta,
            color = colors.textTertiary,
        )
        HorizontalRule(color = colors.divider)
    }
}

@Composable
private fun FindingRow(finding: FindingRowUi) {
    val colors = ReplayTheme.colors
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // A neutral mark, not a severity dot. Grading its own findings would invite them to be
        // believed rather than checked.
        Box(
            Modifier
                .size(8.dp)
                .background(colors.accent, RoundedCornerShape(4.dp))
                .padding(top = 6.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            ReplayText(finding.label, ReplayTheme.typography.rowTitle, color = colors.textPrimary)
            ReplayText("“${finding.element}”", ReplayTheme.typography.bodySmall, color = colors.textSecondary)
            ReplayText(finding.explanation, ReplayTheme.typography.meta, color = colors.textTertiary)
        }
    }
}

/**
 * What the guardrails refused.
 *
 * Collapsed but always present, because a crawl of a point-of-sale system deliberately does not
 * press "Pay", and a report that quietly omitted that would overstate its own coverage.
 */
@Composable
private fun SkippedSection(state: ExplorationReportUiState, onEvent: (ExplorationReportEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onEvent(ExplorationReportEvent.SkippedToggled) }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ReplayText(
                "${state.skipped.size} not pressed",
                ReplayTheme.typography.sectionLabel,
                color = colors.textSecondary,
            )
            Glyph.Chevron(
                colors.textTertiary,
                if (state.skippedExpanded) Glyph.ChevronDirection.Up else Glyph.ChevronDirection.Down,
            )
        }

        if (state.skippedExpanded) {
            state.skipped.forEach { skipped ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    ReplayText("“${skipped.element}”", ReplayTheme.typography.bodySmall, color = colors.textPrimary)
                    ReplayText(skipped.because, ReplayTheme.typography.meta, color = colors.textTertiary)
                }
            }
        }
        HorizontalRule(color = colors.divider)
    }
}

@Preview
@Composable
private fun ExplorationReportPreview() = ReplayTheme {
    ExplorationReportScreen(
        state = ExplorationReportUiState(
            appLabel = "RestroPOS",
            appInitial = 'R',
            coverage = "14 screens · 25 controls · 2m 04s",
            startedLabel = "12m ago",
            endedBecause = "step budget reached",
            findings = persistentListOf(
                FindingRowUi(
                    kind = FindingKind.NothingHappened,
                    label = "Nothing happened",
                    element = "Reconciliation",
                    explanation = "Pressed it and the screen was afterwards exactly as before.",
                ),
                FindingRowUi(
                    kind = FindingKind.ErrorDialog,
                    label = "Error shown",
                    element = "You're offline",
                    explanation = "Error wording, with a control to acknowledge it.",
                ),
            ),
            skipped = persistentListOf(
                SkippedRowUi("Pay", "looks destructive: matched \"pay\""),
            ),
            loading = false,
        ),
        onEvent = {},
    )
}
