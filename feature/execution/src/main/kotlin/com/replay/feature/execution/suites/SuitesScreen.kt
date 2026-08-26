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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.component.BottomBar
import com.replay.core.designsystem.component.EmptyState
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.HorizontalRule
import com.replay.core.designsystem.component.QueueStrip
import com.replay.core.designsystem.component.SecondaryButton
import com.replay.core.designsystem.component.StatusPill
import com.replay.core.designsystem.component.toneFor
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.Status
import com.replay.domain.model.SuiteId
import kotlinx.collections.immutable.persistentListOf

/** Screen 08a — the suites list. Each row shows its shape, not just its verdict. */
@Composable
fun SuitesScreen(
    state: SuitesUiState,
    onEvent: (SuitesEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = colors.background,
        topBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(colors.background)
                    .padding(horizontal = 18.dp)
                    .padding(top = 10.dp, bottom = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ReplayText("Suites", ReplayTheme.typography.screenTitle, modifier = Modifier.weight(1f))
                SecondaryButton(
                    label = "New",
                    onClick = { onEvent(SuitesEvent.NewSuiteClicked) },
                    height = 34.dp,
                    contentColor = colors.textPrimary.copy(alpha = 0.85f),
                    borderColor = colors.borderStrong,
                    leading = { Glyph.Plus(colors.textPrimary.copy(alpha = 0.85f), size = 11.dp) },
                )
            }
        },
        bottomBar = {
            state.primarySuite?.let { suite ->
                BottomBar {
                    SecondaryButton(
                        label = "Run ${suite.name}",
                        onClick = { onEvent(SuitesEvent.RunSuiteClicked(suite.id)) },
                        modifier = Modifier.weight(1f),
                        borderColor = colors.borderStrong,
                        leading = { Glyph.Play(colors.textPrimary, size = 10.dp) },
                    )
                }
            }
        },
    ) { padding ->
        if (state.suites.isEmpty() && !state.loading) {
            EmptyState(
                modifier = Modifier.padding(padding),
                title = "No suites yet",
                body = "A suite runs several cases back to back, unattended. Group the cases you want " +
                    "to run overnight and give the group a name.",
                primaryLabel = "New suite",
                onPrimary = { onEvent(SuitesEvent.NewSuiteClicked) },
            )
            return@Scaffold
        }

        LazyColumn(Modifier.padding(padding).fillMaxSize()) {
            items(state.suites, key = { it.id.value }) { suite ->
                HorizontalRule(color = colors.divider)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onEvent(SuitesEvent.SuiteClicked(suite.id)) }
                        .padding(horizontal = 18.dp, vertical = 15.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ReplayText(
                            suite.name,
                            ReplayTheme.typography.rowTitle.copy(fontSize = TextUnit(15.5f, TextUnitType.Sp)),
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        StatusPill(suite.status, label = suite.statusLabel, compact = true)
                    }
                    if (suite.caseOutcomes.isNotEmpty()) {
                        QueueStrip(suite.caseOutcomes.map { colors.toneFor(it).dot })
                    }
                    ReplayText(suite.meta, ReplayTheme.typography.meta, color = colors.textDisabled)
                }
            }
            item { HorizontalRule(color = colors.divider) }
            item { Box(Modifier.padding(bottom = 24.dp)) }
        }
    }
}

private val previewState = SuitesUiState(
    suites = persistentListOf(
        SuiteRow(
            SuiteId("1"), "Nightly smoke", Status.Failed, "1 failed",
            persistentListOf(Status.Passed, Status.Passed, Status.Failed, Status.Healed, Status.Passed, Status.Passed, Status.Passed),
            "7 cases · 4m 51s · 6h ago",
        ),
        SuiteRow(
            SuiteId("2"), "Payments regression", Status.Passed, "All passed",
            persistentListOf(Status.Passed, Status.Passed, Status.Passed, Status.Passed, Status.Passed),
            "5 cases · 2m 08s · Yesterday",
        ),
        SuiteRow(SuiteId("3"), "Release candidate", Status.Pending, "Never run", persistentListOf(), "12 cases · —"),
        SuiteRow(
            SuiteId("4"), "Onboarding flows", Status.Healed, "2 healed",
            persistentListOf(Status.Healed, Status.Passed, Status.Healed, Status.Passed),
            "4 cases · 1m 44s · 3d ago",
        ),
    ),
)

@Preview(name = "8a · suites list", widthDp = 360, heightDp = 780)
@Composable
private fun SuitesPreview() = ReplayTheme(darkTheme = true) { SuitesScreen(previewState, {}) }
