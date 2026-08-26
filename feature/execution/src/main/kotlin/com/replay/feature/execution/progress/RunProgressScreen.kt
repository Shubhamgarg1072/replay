package com.replay.feature.execution.progress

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.component.BottomBar
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.HorizontalRule
import com.replay.core.designsystem.component.PulsingDot
import com.replay.core.designsystem.component.QueueStrip
import com.replay.core.designsystem.component.ScreenshotThumb
import com.replay.core.designsystem.component.SectionLabel
import com.replay.core.designsystem.component.SecondaryButton
import com.replay.core.designsystem.component.SegmentedProgressBar
import com.replay.core.designsystem.component.TonedButton
import com.replay.core.designsystem.component.leftRule
import com.replay.core.designsystem.component.toneFor
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.Status
import kotlinx.collections.immutable.persistentListOf

/**
 * Screen 06 — a run in flight.
 *
 * The progress Flow can be attached to and detached from freely: this screen renders whatever the
 * latest state says and holds nothing of its own, so backgrounding it costs the run nothing.
 */
@Composable
fun RunProgressScreen(
    state: RunProgressUiState,
    onEvent: (RunProgressEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = { RunHeader(state) },
        bottomBar = {
            BottomBar {
                SecondaryButton(
                    label = if (state.paused) "Resume" else "Pause",
                    onClick = { onEvent(RunProgressEvent.PauseResumeClicked) },
                    modifier = Modifier.weight(1f),
                    contentColor = colors.textSecondary,
                    borderColor = colors.borderStrong,
                    leading = {
                        if (state.paused) {
                            Glyph.Play(colors.textSecondary, size = 10.dp)
                        } else {
                            Glyph.Pause(colors.textSecondary, height = 11.dp)
                        }
                    },
                )
                TonedButton(
                    label = "Abort run",
                    tone = colors.statusFailedText,
                    onClick = { onEvent(RunProgressEvent.AbortClicked) },
                    modifier = Modifier.weight(1f),
                    leading = { Glyph.Stop(colors.statusFailedText, size = 10.dp) },
                )
            }
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            LazyColumn(Modifier.weight(1f)) {
                items(state.timeline.size) { index ->
                    when (val entry = state.timeline[index]) {
                        is TimelineEntry.PassedRange -> PassedRangeRow(entry, onEvent)
                        is TimelineEntry.Step -> TimelineStepRow(entry, onEvent)
                    }
                }
            }
            if (state.isSuite && state.queue.isNotEmpty()) {
                HorizontalRule(color = colors.divider)
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SectionLabel("Queue")
                    QueueStrip(state.queue.map { colors.toneFor(it).dot })
                }
            }
        }
    }
}

@Composable
private fun RunHeader(state: RunProgressUiState) {
    val colors = ReplayTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.background)
            .padding(horizontal = 18.dp)
            .padding(top = 8.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PulsingDot(colors.accent, size = 8.dp, pulsing = !state.paused)
            ReplayText(
                state.headline.uppercase(),
                ReplayTheme.typography.label.copy(fontSize = TextUnit(13f, TextUnitType.Sp)),
                color = colors.accentText,
            )
            Box(Modifier.weight(1f))
            ReplayText(state.elapsed, ReplayTheme.typography.numeric, color = colors.textSecondary)
        }

        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            ReplayText(
                state.caseName,
                ReplayTheme.typography.pageTitle.copy(fontSize = TextUnit(19f, TextUnitType.Sp)),
                maxLines = 2,
            )
            ReplayText(state.subtitle, ReplayTheme.typography.meta, color = colors.textDisabled)
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SegmentedProgressBar(
                passedFraction = state.passedFraction,
                failedFraction = state.failedFraction,
                runningFraction = state.runningFraction,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                ReplayText("${state.passedCount} passed", ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.statusPassedText)
                if (state.failedCount > 0) {
                    ReplayText("${state.failedCount} failed", ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.statusFailedText)
                }
                ReplayText(state.stepCounter, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textDisabled)
            }
        }
        HorizontalRule(color = colors.divider)
    }
}

@Composable
private fun PassedRangeRow(entry: TimelineEntry.PassedRange, onEvent: (RunProgressEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onEvent(RunProgressEvent.PassedRangeToggled) }
                .padding(horizontal = 18.dp, vertical = 11.dp),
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
private fun TimelineStepRow(entry: TimelineEntry.Step, onEvent: (RunProgressEvent) -> Unit) {
    val colors = ReplayTheme.colors
    val running = entry.status == Status.Running
    val pending = entry.status == Status.Pending

    Column(
        Modifier
            .fillMaxWidth()
            .then(if (running) Modifier.leftRule(colors.accent).background(colors.accentWash) else Modifier)
            .clickable { onEvent(RunProgressEvent.StepClicked(entry.index)) }
            .alpha(if (pending) 0.4f else 1f),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = if (running) 15.dp else 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (running) 12.dp else 11.dp),
        ) {
            StatusMark(entry.status)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (running) 4.dp else 3.dp)) {
                ReplayText(
                    "${entry.index} · ${entry.title}",
                    if (running) {
                        ReplayTheme.typography.rowTitle.copy(fontSize = TextUnit(14.5f, TextUnitType.Sp))
                    } else {
                        ReplayTheme.typography.stepTitle
                    },
                    color = if (pending) colors.textSecondary else colors.textPrimary,
                    maxLines = 1,
                )
                val note = entry.progressNote ?: entry.detail
                if (note != null) {
                    ReplayText(
                        note,
                        if (running) ReplayTheme.typography.meta else ReplayTheme.typography.bodySmall.copy(fontSize = TextUnit(11.5f, TextUnitType.Sp)),
                        color = when {
                            running -> colors.accentText
                            entry.status == Status.Failed -> colors.statusFailedText
                            entry.status == Status.Healed -> colors.statusHealedText
                            else -> colors.textDisabled
                        },
                        maxLines = 1,
                    )
                }
            }
            entry.duration?.let {
                ReplayText(it, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textDisabled)
            }
            if (entry.hasScreenshot) ScreenshotThumb(width = 34.dp, height = 58.dp)
        }
        HorizontalRule(color = if (running) colors.accentBorder else colors.divider)
    }
}

/** Circular mark: spinner while running, tick/cross/refresh once settled, hollow while pending. */
@Composable
private fun StatusMark(status: Status) {
    val colors = ReplayTheme.colors
    when (status) {
        Status.Running -> Glyph.Spinner(colors.accent, colors.accent.copy(alpha = 0.25f), size = 22.dp)

        Status.Pending -> Box(Modifier.size(18.dp).border(1.5.dp, colors.borderStrong, CircleShape))

        else -> {
            val tone = colors.toneFor(status)
            Box(Modifier.size(18.dp).background(tone.wash, CircleShape), contentAlignment = Alignment.Center) {
                when (status) {
                    Status.Failed -> Glyph.Cross(tone.label, size = 9.dp)
                    Status.Healed -> Glyph.Refresh(tone.label, size = 11.dp)
                    else -> Glyph.Check(tone.label, size = 10.dp, strokeWidth = 1.8.dp)
                }
            }
        }
    }
}

// ─────────────────────────────── preview ───────────────────────────────

private val previewState = RunProgressUiState(
    isSuite = true,
    headline = "Running suite",
    caseName = "Guest checkout — card payment",
    subtitle = "Nightly smoke · case 3 of 7",
    elapsed = "02:18",
    passedCount = 11,
    failedCount = 1,
    currentStepIndex = 13,
    totalSteps = 28,
    timeline = persistentListOf(
        TimelineEntry.PassedRange(1, 10, "24.1s"),
        TimelineEntry.Step(11, "Tap “Save card for later”", Status.Failed, "Element not found · retried 2×", "5.0s"),
        TimelineEntry.Step(12, "Tap “Pay now”", Status.Healed, "Healed — matched by text", "1.8s"),
        TimelineEntry.Step(
            13,
            "Assert “Order confirmed” visible",
            Status.Running,
            null,
            null,
            hasScreenshot = true,
            progressNote = "waiting for element · 2.1s / 5s",
        ),
        TimelineEntry.Step(14, "Tap “View receipt”", Status.Pending, null, null),
        TimelineEntry.Step(15, "Scroll down 480 px", Status.Pending, null, null),
        TimelineEntry.Step(16, "Assert receipt screenshot", Status.Pending, null, null),
    ),
    queue = persistentListOf(
        Status.Passed, Status.Passed, Status.Running,
        Status.Pending, Status.Pending, Status.Pending, Status.Pending,
    ),
)

@Preview(name = "6 · run in progress", widthDp = 360, heightDp = 780)
@Composable
private fun RunProgressPreview() = ReplayTheme(darkTheme = true) { RunProgressScreen(previewState, {}) }
