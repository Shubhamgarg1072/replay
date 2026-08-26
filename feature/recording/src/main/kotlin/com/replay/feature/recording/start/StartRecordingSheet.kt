package com.replay.feature.recording.start

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.component.AppIconTile
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.HorizontalRule
import com.replay.core.designsystem.component.PrimaryButton
import com.replay.core.designsystem.component.ReplayChip
import com.replay.core.designsystem.component.ReplayTextField
import com.replay.core.designsystem.component.SearchField
import com.replay.core.designsystem.component.SectionLabel
import com.replay.core.designsystem.component.SheetHandle
import com.replay.core.designsystem.component.TextAction
import com.replay.core.designsystem.component.dashedBorder
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.AppRef
import com.replay.domain.model.Precondition
import kotlinx.collections.immutable.persistentListOf

/**
 * Screen 02 — one bottom sheet, four decisions, in the order QA actually makes them: which app,
 * what to call it, what state to start from, how to file it.
 */
@Composable
fun StartRecordingSheet(
    state: StartRecordingUiState,
    onEvent: (StartRecordingEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    Box(
        modifier
            .fillMaxSize()
            .background(colors.scrim)
            .clickable(onClick = { onEvent(StartRecordingEvent.Dismissed) }),
    ) {
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = ReplayTheme.radii.sheet, topEnd = ReplayTheme.radii.sheet))
                .background(colors.surface)
                .clickable(enabled = false, onClick = {})
                .padding(top = 14.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            SheetHandle(Modifier.align(Alignment.CenterHorizontally))
            when (state.page) {
                StartRecordingPage.Form -> SheetForm(state, onEvent)
                StartRecordingPage.AppPicker -> AppPicker(state, onEvent)
            }
        }
    }
}

@Composable
private fun SheetForm(state: StartRecordingUiState, onEvent: (StartRecordingEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(
        Modifier.heightIn(max = 640.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            ReplayText("New recording", ReplayTheme.typography.sheetTitle)
            ReplayText(
                "Replay watches the app you pick and saves every tap as a step.",
                ReplayTheme.typography.bodySmall.copy(fontSize = androidx.compose.ui.unit.TextUnit(13.5f, androidx.compose.ui.unit.TextUnitType.Sp)),
                color = colors.textTertiary,
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("Target app", Modifier.weight(1f))
                TextAction("All apps", onClick = { onEvent(StartRecordingEvent.AllAppsClicked) })
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.quickApps.forEach { app ->
                    val selected = app.packageName == state.selectedApp?.packageName
                    Column(
                        Modifier
                            .width(64.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onEvent(StartRecordingEvent.AppSelected(app)) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        AppIconTile(app.initial, size = 56.dp, selected = selected)
                        ReplayText(
                            app.label,
                            ReplayTheme.typography.bodySmall,
                            color = if (selected) colors.textPrimary else colors.textTertiary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                        )
                    }
                }
                Box(
                    Modifier
                        .size(56.dp)
                        .dashedBorder(1.dp, colors.borderStrong, RoundedCornerShape(15.dp))
                        .clickable { onEvent(StartRecordingEvent.AllAppsClicked) },
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph.Overflow(colors.textDisabled, size = 14.dp, modifier = Modifier.rotate90())
                }
            }
            state.selectedApp?.let { app ->
                Row(
                    Modifier
                        .padding(horizontal = 20.dp)
                        .fillMaxWidth()
                        .background(colors.surfaceSunken, RoundedCornerShape(9.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(9.dp),
                ) {
                    ReplayText(app.packageName, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textTertiary, maxLines = 1)
                    ReplayText("·", ReplayTheme.typography.tag, color = colors.textDisabled)
                    ReplayText(
                        "v${app.versionName} (${app.versionCode})",
                        ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                        color = colors.textTertiary,
                    )
                }
            }
        }

        Box(Modifier.padding(horizontal = 0.dp)) { HorizontalRule(color = colors.border) }

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionLabel("Case name")
            ReplayTextField(
                value = state.caseName,
                onValueChange = { onEvent(StartRecordingEvent.NameChanged(it)) },
                focused = true,
                placeholder = "What does this case prove?",
            )
        }

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionLabel("Precondition")
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                PreconditionCard(
                    modifier = Modifier.weight(1f),
                    title = "Fresh launch",
                    body = "Force-stop, clear task, then start",
                    selected = state.precondition == Precondition.FreshLaunch,
                    onClick = { onEvent(StartRecordingEvent.PreconditionChanged(Precondition.FreshLaunch)) },
                )
                PreconditionCard(
                    modifier = Modifier.weight(1f),
                    title = "Continue",
                    body = "Record from the current screen",
                    selected = state.precondition == Precondition.Continue,
                    onClick = { onEvent(StartRecordingEvent.PreconditionChanged(Precondition.Continue)) },
                )
            }
        }

        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            SectionLabel("Tags · optional")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                state.availableTags.forEach { tag ->
                    val selected = tag in state.selectedTags
                    ReplayChip(
                        label = tag,
                        selected = selected,
                        onClick = { onEvent(StartRecordingEvent.TagToggled(tag)) },
                        onRemove = if (selected) ({ onEvent(StartRecordingEvent.TagToggled(tag)) }) else null,
                    )
                }
                ReplayChip(label = "+ New", dashed = true, onClick = { onEvent(StartRecordingEvent.NewTagClicked) })
            }
        }

        Column(
            Modifier.padding(horizontal = 20.dp).padding(top = 4.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PrimaryButton(
                label = "Start recording",
                onClick = { onEvent(StartRecordingEvent.StartClicked) },
                modifier = Modifier.fillMaxWidth(),
                enabled = state.canStart,
                height = 52.dp,
                leading = { Glyph.Record(colors.onAccent, size = 12.dp) },
            )
            ReplayText(
                // Promising a bubble the app does not have yet is worse than promising nothing: the user
                // goes looking for it, does not find it, and assumes recording failed. The overlay
                // lands in M2 behind spike 3; until then the control lives in the notification.
                state.selectedApp?.let { "${it.label} opens next. Stop from the notification any time." }
                    ?: "Pick the app you want to record.",
                ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                color = colors.textDisabled,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PreconditionCard(
    title: String,
    body: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    val shape = RoundedCornerShape(ReplayTheme.radii.control)
    Column(
        modifier
            .clip(shape)
            .then(if (selected) Modifier.background(colors.accentWash) else Modifier)
            .border(1.dp, if (selected) colors.accent else colors.borderStrong, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ReplayText(
            title,
            ReplayTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, fontSize = androidx.compose.ui.unit.TextUnit(13.5f, androidx.compose.ui.unit.TextUnitType.Sp)),
            color = if (selected) colors.textPrimary else colors.textSecondary,
        )
        ReplayText(
            body,
            ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
            color = if (selected) colors.textTertiary else colors.textDisabled,
        )
    }
}

/** Screen 02b — the full installed-app list. */
@Composable
private fun AppPicker(state: StartRecordingUiState, onEvent: (StartRecordingEvent) -> Unit) {
    val colors = ReplayTheme.colors
    Column(Modifier.height(660.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(
            Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(24.dp).clip(CircleShape).clickable { onEvent(StartRecordingEvent.BackToFormClicked) }, contentAlignment = Alignment.Center) {
                Glyph.ArrowBack(colors.textSecondary)
            }
            ReplayText("Pick target app", ReplayTheme.typography.sectionTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(19f, androidx.compose.ui.unit.TextUnitType.Sp)))
        }
        Box(Modifier.padding(horizontal = 20.dp)) {
            SearchField(
                value = state.appQuery,
                placeholder = "Search installed apps",
                onValueChange = { onEvent(StartRecordingEvent.AppQueryChanged(it)) },
                height = 42.dp,
            )
        }
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            AppFilter.entries.forEach { filter ->
                ReplayChip(
                    label = filter.name,
                    selected = state.appFilter == filter,
                    height = 28.dp,
                    onClick = { onEvent(StartRecordingEvent.AppFilterChanged(filter)) },
                )
            }
        }
        LazyColumn(Modifier.weight(1f)) {
            items(state.allApps, key = { it.packageName }) { app ->
                val selected = app.packageName == state.selectedApp?.packageName
                HorizontalRule(color = colors.divider)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .then(if (selected) Modifier.background(colors.accentWash) else Modifier)
                        .clickable { onEvent(StartRecordingEvent.AppSelected(app)) }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    AppIconTile(app.initial, size = 42.dp)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        ReplayText(app.label, ReplayTheme.typography.rowTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(14.5f, androidx.compose.ui.unit.TextUnitType.Sp)), maxLines = 1)
                        ReplayText(
                            "${app.packageName} · v${app.versionName}",
                            ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                            color = colors.textDisabled,
                            maxLines = 1,
                        )
                    }
                    if (selected) {
                        Box(Modifier.size(19.dp).background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
                            Glyph.Check(colors.onAccent, size = 11.dp, strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }
        Box(Modifier.padding(horizontal = 20.dp)) {
            PrimaryButton(
                label = state.selectedApp?.let { "Use ${it.label}" } ?: "Pick an app",
                onClick = { onEvent(StartRecordingEvent.BackToFormClicked) },
                modifier = Modifier.fillMaxWidth(),
                enabled = state.selectedApp != null,
                height = 50.dp,
            )
        }
    }
}

private fun Modifier.rotate90() = this.rotate(90f)

// ─────────────────────────────── previews ───────────────────────────────

private val sampleApps = persistentListOf(
    AppRef("com.shopdemo.android", "Shop Demo", "4.8.2", 2841),
    AppRef("com.market.mobile", "Market", "2.1.0", 210),
    AppRef("com.paylite.wallet", "PayLite", "9.4", 940),
    AppRef("com.feed.reader", "Feed", "1.12.3", 1123),
    AppRef("com.tickets.app", "Tickets", "3.0.1", 301),
    AppRef("com.notes.simple", "Notes", "5.5", 550),
)

private val previewState = StartRecordingUiState(
    quickApps = persistentListOf(sampleApps[0], sampleApps[1], sampleApps[2], sampleApps[3]),
    allApps = sampleApps,
    selectedApp = sampleApps[0],
    caseName = "Guest checkout — card payment",
    availableTags = persistentListOf("checkout", "smoke", "regression"),
    selectedTags = persistentListOf("checkout"),
)

@Preview(name = "2a · sheet, filled", widthDp = 360, heightDp = 780)
@Composable
private fun StartRecordingPreview() = ReplayTheme(darkTheme = true) { StartRecordingSheet(previewState, {}) }

@Preview(name = "2b · installed apps", widthDp = 360, heightDp = 780)
@Composable
private fun AppPickerPreview() = ReplayTheme(darkTheme = true) {
    StartRecordingSheet(previewState.copy(page = StartRecordingPage.AppPicker), {})
}
