package com.replay.feature.execution.suites

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.component.AppBarIconButton
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.HorizontalRule
import com.replay.core.designsystem.component.MonoTag
import com.replay.core.designsystem.component.PrimaryButton
import com.replay.core.designsystem.component.SectionLabel
import com.replay.core.designsystem.component.SettingRow
import com.replay.core.designsystem.component.ReplaySwitch
import com.replay.core.designsystem.component.Stepper
import com.replay.core.designsystem.component.TextAction
import com.replay.core.designsystem.component.leftRule
import com.replay.core.designsystem.component.toneFor
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.CaseId
import com.replay.domain.model.Status
import com.replay.domain.model.SuiteId
import kotlinx.collections.immutable.persistentListOf

/**
 * Screen 08b — suite detail.
 *
 * Run settings live here rather than on a separate screen, and each is phrased as a consequence
 * rather than a flag. The shared setup flow is the state-reset mechanism: without adb we cannot
 * clear another app's data, so a recorded sign-in runs before every case instead.
 */
@Composable
fun SuiteDetailScreen(
    state: SuiteDetailUiState,
    onEvent: (SuiteDetailEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = { SuiteHeader(state, onEvent) },
    ) { padding ->
        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            item {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 11.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel("Order", Modifier.weight(1f))
                    TextAction("Add cases", onClick = { onEvent(SuiteDetailEvent.AddCasesClicked) })
                }
            }

            state.setupCaseName?.let { setupName ->
                item {
                    HorizontalRule(color = colors.divider)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .leftRule(colors.accent)
                            .background(colors.accentWash)
                            .padding(start = 10.dp, end = 18.dp, top = 11.dp, bottom = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Glyph.DragHandle(colors.borderStrong, Modifier.padding(horizontal = 3.dp))
                        Box(
                            Modifier.size(26.dp).background(colors.accentSurface, RoundedCornerShape(7.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Glyph.Refresh(colors.accentText, size = 11.dp) }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            ReplayText(setupName, ReplayTheme.typography.stepTitle, maxLines = 1)
                            ReplayText("runs before every case", ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.accentText)
                        }
                        Glyph.Overflow(colors.textDisabled.copy(alpha = 0.7f), size = 15.dp)
                    }
                }
            }

            items(state.cases.size) { index ->
                val case = state.cases[index]
                HorizontalRule(color = colors.divider)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onEvent(SuiteDetailEvent.CaseClicked(case.id)) }
                        .padding(start = 10.dp, end = 18.dp, top = 11.dp, bottom = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Glyph.DragHandle(colors.borderStrong, Modifier.padding(horizontal = 3.dp))
                    ReplayText(
                        case.position.toString(),
                        ReplayTheme.typography.meta,
                        color = colors.textDisabled,
                        modifier = Modifier.width(14.dp),
                        textAlign = TextAlign.End,
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        ReplayText(case.name, ReplayTheme.typography.stepTitle, maxLines = 1)
                        ReplayText(case.meta, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textDisabled)
                    }
                    case.lastStatus?.let {
                        Box(Modifier.size(5.dp).background(colors.toneFor(it).dot, CircleShape))
                    }
                    Box(
                        Modifier.size(20.dp).clickable { onEvent(SuiteDetailEvent.CaseMenuClicked(case.id)) },
                        contentAlignment = Alignment.Center,
                    ) { Glyph.Overflow(colors.textDisabled.copy(alpha = 0.7f), size = 15.dp) }
                }
            }

            item {
                HorizontalRule(color = colors.divider)
                SectionLabel("Run settings", Modifier.padding(horizontal = 18.dp).padding(top = 14.dp, bottom = 10.dp))
            }

            item {
                HorizontalRule(color = colors.divider)
                SettingRow(
                    title = "Stop on first failure",
                    subtitle = "Remaining cases are marked skipped",
                ) {
                    ReplaySwitch(
                        checked = state.stopOnFailure,
                        onCheckedChange = { onEvent(SuiteDetailEvent.StopOnFailureChanged(it)) },
                    )
                }
            }

            item {
                HorizontalRule(color = colors.divider)
                SettingRow(
                    title = "Retry failed steps",
                    subtitle = "Before marking the case failed",
                ) {
                    Stepper(
                        value = state.retries,
                        onChange = { onEvent(SuiteDetailEvent.RetriesChanged(it)) },
                    )
                }
            }

            item {
                HorizontalRule(color = colors.divider)
                SettingRow(
                    title = "Shared setup between cases",
                    subtitle = state.setupSummary,
                ) {
                    ReplaySwitch(
                        checked = state.runSetupBetweenCases,
                        onCheckedChange = { onEvent(SuiteDetailEvent.SharedSetupChanged(it)) },
                    )
                }
                HorizontalRule(color = colors.divider)
            }

            if (state.unexportedCaseCount > 0) {
                item { UnexportedWarning(state.unexportedCaseCount, onEvent) }
            }

            item { Box(Modifier.padding(bottom = 24.dp)) }
        }
    }
}

/**
 * There is no cloud copy and no restore. A suite holding never-exported cases is one uninstall away
 * from being gone, and the UI says so where the damage would be done.
 */
@Composable
private fun UnexportedWarning(count: Int, onEvent: (SuiteDetailEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .background(colors.statusHealedWash, RoundedCornerShape(11.dp))
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Glyph.Lock(colors.statusHealedText, size = 13.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            ReplayText(
                "$count ${if (count == 1) "case has" else "cases have"} never been exported",
                ReplayTheme.typography.bodySmall,
                color = colors.statusHealedText,
            )
            ReplayText(
                "Nothing is backed up off this device. An export is the only copy that survives it.",
                ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                color = colors.textTertiary,
            )
        }
        TextAction("Export", onClick = { onEvent(SuiteDetailEvent.ExportSuiteClicked) }, color = colors.statusHealedText)
    }
}

@Composable
private fun SuiteHeader(state: SuiteDetailUiState, onEvent: (SuiteDetailEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.background)
            .padding(start = 18.dp, end = 12.dp, top = 6.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppBarIconButton(onClick = { onEvent(SuiteDetailEvent.BackClicked) }, size = 32.dp) {
                Glyph.ArrowBack(colors.textSecondary)
            }
            Box(Modifier.weight(1f))
            AppBarIconButton(onClick = { onEvent(SuiteDetailEvent.OverflowClicked) }) {
                Glyph.Overflow(colors.textSecondary, size = 18.dp)
            }
        }
        ReplayText(state.name, ReplayTheme.typography.pageTitle, maxLines = 2)
        ReplayText(state.subtitle, ReplayTheme.typography.meta, color = colors.textDisabled)
        PrimaryButton(
            label = "Run suite",
            onClick = { onEvent(SuiteDetailEvent.RunSuiteClicked) },
            modifier = Modifier.fillMaxWidth(),
            height = 44.dp,
            leading = { Glyph.Play(colors.onAccent, size = 10.dp) },
        )
        HorizontalRule(color = colors.divider)
    }
}

private val previewState = SuiteDetailUiState(
    id = SuiteId("1"),
    name = "Nightly smoke",
    subtitle = "7 cases · est. 4m 50s · Shop Demo",
    setupCaseName = "Shared setup — sign in",
    cases = persistentListOf(
        SuiteCaseRow(CaseId("a"), 1, "Add to cart from search", "14 steps · 38s", Status.Passed),
        SuiteCaseRow(CaseId("b"), 2, "Apply promo code", "9 steps · 24s", Status.Healed),
        SuiteCaseRow(CaseId("c"), 3, "Guest checkout — card payment", "28 steps · 1m 12s", Status.Failed),
    ),
    retries = 2,
    setupSummary = "Sign in · 6 steps",
    unexportedCaseCount = 2,
)

@Preview(name = "8b · suite detail", widthDp = 360, heightDp = 780)
@Composable
private fun SuiteDetailPreview() = ReplayTheme(darkTheme = true) { SuiteDetailScreen(previewState, {}) }
