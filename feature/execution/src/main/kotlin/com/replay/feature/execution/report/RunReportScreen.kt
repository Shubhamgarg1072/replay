package com.replay.feature.execution.report

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.component.AppBarIconButton
import com.replay.core.designsystem.component.BottomBar
import com.replay.core.designsystem.component.FactChip
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.HorizontalRule
import com.replay.core.designsystem.component.MonoTag
import com.replay.core.designsystem.component.PrimaryButton
import com.replay.core.designsystem.component.dashedBorder
import com.replay.core.designsystem.component.SecondaryButton
import com.replay.core.designsystem.component.StatusPill
import com.replay.core.designsystem.component.TonedButton
import com.replay.core.designsystem.component.leftRule
import com.replay.core.designsystem.component.toneFor
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.Status
import kotlinx.collections.immutable.persistentListOf

/**
 * Screen 07 — the run report.
 *
 * The header answers "what happened" in one glance. The timeline collapses passes into a single row
 * so failures are the only thing occupying vertical space, and a failed step expands in place to
 * show expected vs found and the two decisions QA actually has.
 */
@Composable
fun RunReportScreen(
    state: RunReportUiState,
    onEvent: (RunReportEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = { ReportHeader(state, onEvent) },
        bottomBar = {
            BottomBar {
                SecondaryButton(
                    label = "Open case",
                    onClick = { onEvent(RunReportEvent.OpenCaseClicked) },
                    modifier = Modifier.weight(1f),
                    borderColor = colors.borderStrong,
                )
                PrimaryButton(
                    label = "Re-run",
                    onClick = { onEvent(RunReportEvent.ReRunClicked) },
                    modifier = Modifier.weight(1f),
                    leading = { Glyph.Refresh(colors.onAccent, size = 12.dp) },
                )
            }
        },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            items(state.entries.size) { index ->
                when (val entry = state.entries[index]) {
                    is ReportEntry.PassedRange -> PassedRangeRow(entry)
                    is ReportEntry.Step -> ReportStepRow(entry, onEvent)
                }
            }
        }
    }
}

@Composable
private fun ReportHeader(state: RunReportUiState, onEvent: (RunReportEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.background)
            .padding(horizontal = 18.dp)
            .padding(top = 6.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppBarIconButton(onClick = { onEvent(RunReportEvent.BackClicked) }, size = 32.dp) {
                Glyph.ArrowBack(colors.textSecondary)
            }
            Box(Modifier.weight(1f))
            SecondaryButton(
                label = "Export",
                onClick = { onEvent(RunReportEvent.ExportClicked) },
                height = 32.dp,
                contentColor = colors.textPrimary.copy(alpha = 0.85f),
                borderColor = colors.borderStrong,
                leading = { Glyph.ArrowUp(colors.textPrimary.copy(alpha = 0.85f), size = 12.dp) },
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                StatusPill(state.status, compact = true)
                ReplayText(state.runLabel, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textDisabled)
            }
            ReplayText(
                state.title,
                ReplayTheme.typography.pageTitle.copy(fontSize = TextUnit(20f, TextUnitType.Sp)),
                maxLines = 2,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatTile("Passed", state.passed, colors.statusPassedText)
            StatTile("Failed", state.failed, colors.statusFailedText, outlined = state.failed > 0)
            StatTile("Healed", state.healed, colors.statusHealedText)
        }

        FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            state.facts.forEach { FactChip(it) }
        }
        HorizontalRule(color = colors.divider)
    }
}

@Composable
private fun RowScope.StatTile(label: String, value: Int, tone: Color, outlined: Boolean = false) {
    val colors = ReplayTheme.colors
    Column(
        Modifier
            .weight(1f)
            .background(colors.surfaceRaised.copy(alpha = 0.5f), RoundedCornerShape(ReplayTheme.radii.control))
            .border(
                1.dp,
                if (outlined) tone.copy(alpha = 0.4f) else colors.border,
                RoundedCornerShape(ReplayTheme.radii.control),
            )
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ReplayText(value.toString(), ReplayTheme.typography.statValue, color = tone)
        ReplayText(label, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textTertiary)
    }
}

@Composable
private fun PassedRangeRow(entry: ReportEntry.PassedRange) {
    val colors = ReplayTheme.colors
    Column {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Glyph.Chevron(colors.textDisabled, Glyph.ChevronDirection.Down)
            ReplayText(
                "Steps ${entry.firstIndex}–${entry.lastIndex} passed",
                ReplayTheme.typography.bodySmall.copy(fontSize = TextUnit(13f, TextUnitType.Sp)),
                color = colors.textTertiary,
                modifier = Modifier.weight(1f),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Glyph.Check(colors.statusPassedText, size = 10.dp, strokeWidth = 1.6.dp)
                ReplayText(entry.duration, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.statusPassedText)
            }
        }
        HorizontalRule(color = colors.divider)
    }
}

@Composable
private fun ReportStepRow(entry: ReportEntry.Step, onEvent: (RunReportEvent) -> Unit) {
    val colors = ReplayTheme.colors
    val tone = colors.toneFor(entry.status)
    val rule = when (entry.status) {
        Status.Failed -> colors.statusFailed
        else -> null
    }

    Column(
        Modifier
            .fillMaxWidth()
            .then(if (rule != null && entry.expanded) Modifier.leftRule(rule).background(rule.copy(alpha = 0.045f)) else Modifier),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onEvent(RunReportEvent.StepToggled(entry.index)) }
                .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = if (entry.expanded) 10.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Box(Modifier.size(18.dp).background(tone.wash, CircleShape), contentAlignment = Alignment.Center) {
                when (entry.status) {
                    Status.Failed -> Glyph.Cross(tone.label, size = 9.dp)
                    Status.Healed -> Glyph.Refresh(tone.label, size = 11.dp)
                    else -> Glyph.Check(tone.label, size = 10.dp, strokeWidth = 1.8.dp)
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                ReplayText(
                    "${entry.index} · ${entry.title}",
                    ReplayTheme.typography.stepTitle.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                    maxLines = 1,
                )
                entry.detail?.let {
                    ReplayText(
                        it,
                        ReplayTheme.typography.bodySmall.copy(fontSize = TextUnit(11.5f, TextUnitType.Sp)),
                        color = tone.label,
                        maxLines = 1,
                    )
                }
            }
            entry.duration?.let {
                ReplayText(it, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textDisabled)
            }
            Glyph.Chevron(
                colors.textDisabled,
                if (entry.expanded) Glyph.ChevronDirection.Up else Glyph.ChevronDirection.Down,
            )
        }

        if (entry.expanded && entry.failure != null) {
            FailureBody(entry.index, entry.failure, onEvent)
        }
        HorizontalRule(color = colors.divider)
    }
}

@Composable
private fun FailureBody(stepIndex: Int, failure: FailureDetail, onEvent: (RunReportEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(
        Modifier.padding(start = 47.dp, end = 18.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            if (failure.hasScreenshot) FailureScreenshot()
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                LabelledCode("Expected", failure.expectedSelector, colors.textPrimary.copy(alpha = 0.82f), colors.surfaceSunken, colors.border)
                failure.foundSelector?.let { found ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ReplayText("FOUND INSTEAD", ReplayTheme.typography.tag, color = colors.textDisabled)
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .background(colors.statusFailedWash.copy(alpha = 0.35f), RoundedCornerShape(6.dp))
                                .border(1.dp, colors.statusFailedBorder.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            ReplayText(found, ReplayTheme.typography.meta, color = colors.statusFailedText)
                            failure.foundText?.let {
                                ReplayText("text “$it”", ReplayTheme.typography.meta, color = colors.textTertiary)
                            }
                        }
                    }
                }
                if (failure.matchPercent != null || failure.note != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        failure.matchPercent?.let {
                            MonoTag("MATCH $it%", background = colors.statusHealedWash, contentColor = colors.statusHealedText)
                        }
                        failure.note?.let {
                            ReplayText(it, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textTertiary)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(
                label = "Re-record step",
                onClick = { onEvent(RunReportEvent.ReRecordStepClicked(stepIndex)) },
                modifier = Modifier.weight(1f),
                height = 40.dp,
                contentColor = colors.textPrimary.copy(alpha = 0.85f),
                borderColor = colors.borderStrong,
            )
            if (failure.canAcceptHeal) {
                TonedButton(
                    label = "Accept & heal",
                    tone = colors.statusHealedText,
                    onClick = { onEvent(RunReportEvent.AcceptHealClicked(stepIndex)) },
                    modifier = Modifier.weight(1f),
                    wash = colors.statusHealedWash,
                    height = 40.dp,
                )
            }
        }
    }
}

/** Wireframe stand-in for the screenshot at failure, with the missing element's box dashed in. */
@Composable
private fun FailureScreenshot() {
    val colors = ReplayTheme.colors
    Box(
        Modifier
            .size(70.dp, 112.dp)
            .background(colors.surfaceSunken, RoundedCornerShape(8.dp))
            .border(1.dp, colors.borderStrong, RoundedCornerShape(8.dp)),
    ) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth().height(7.dp).background(colors.borderStrong, RoundedCornerShape(2.dp)))
            repeat(2) {
                Box(Modifier.fillMaxWidth().height(30.dp).background(colors.surfaceRaised, RoundedCornerShape(4.dp)))
            }
        }
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 6.dp, vertical = 8.dp)
                .fillMaxWidth()
                .height(14.dp)
                .dashedBorder(1.5.dp, colors.statusFailed, RoundedCornerShape(3.dp)),
        )
    }
}

@Composable
private fun LabelledCode(label: String, value: String, textColor: Color, background: Color, border: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ReplayText(label.uppercase(), ReplayTheme.typography.tag, color = ReplayTheme.colors.textDisabled)
        Box(
            Modifier
                .fillMaxWidth()
                .background(background, RoundedCornerShape(6.dp))
                .border(1.dp, border, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            ReplayText(value, ReplayTheme.typography.meta, color = textColor, maxLines = 1)
        }
    }
}

// ─────────────────────────────── previews ───────────────────────────────

private val previewState = RunReportUiState(
    status = Status.Failed,
    runLabel = "run #184 · 10:04",
    title = "Guest checkout — card payment",
    passed = 24,
    failed = 2,
    healed = 2,
    facts = persistentListOf("1m 12s", "Pixel 7 · A14", "Shop Demo 4.9.0 (2903)", "Replay 0.1.0"),
    entries = persistentListOf(
        ReportEntry.PassedRange(1, 10, "24.1s"),
        ReportEntry.Step(
            index = 11,
            title = "Tap “Save card for later”",
            status = Status.Failed,
            detail = "Element not found after 5s",
            duration = null,
            expanded = true,
            failure = FailureDetail(
                expectedSelector = "id/save_card_switch",
                foundSelector = "id/remember_card",
                foundText = "Remember this card",
                matchPercent = 71,
                note = "renamed in 4.9.0",
            ),
        ),
        ReportEntry.Step(12, "Tap “Pay now”", Status.Healed, "Healed — matched by text", "1.8s"),
        ReportEntry.Step(
            index = 27,
            title = "Assert receipt screenshot",
            status = Status.Failed,
            detail = "6.4% pixels differ · limit 2%",
            duration = null,
        ),
    ),
)

@Preview(name = "7a · report, failure expanded", widthDp = 360, heightDp = 780)
@Composable
private fun RunReportPreview() = ReplayTheme(darkTheme = true) { RunReportScreen(previewState, {}) }

@Preview(name = "7b · light", widthDp = 360, heightDp = 780)
@Composable
private fun RunReportLightPreview() = ReplayTheme(darkTheme = false) { RunReportScreen(previewState, {}) }
