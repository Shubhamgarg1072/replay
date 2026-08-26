package com.replay.feature.recording.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.component.AssertMark
import com.replay.core.designsystem.component.BubbleState
import com.replay.core.designsystem.component.CollapsedBubble
import com.replay.core.designsystem.component.ExpandedBubble
import com.replay.core.designsystem.component.Glyph
import com.replay.core.designsystem.component.HorizontalRule
import com.replay.core.designsystem.component.MonoTag
import com.replay.core.designsystem.component.PrimaryButton
import com.replay.core.designsystem.component.SecondaryButton
import com.replay.core.designsystem.component.SheetHandle
import com.replay.core.designsystem.component.chipLabel
import com.replay.core.designsystem.theme.OverlayColors
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.MatchStrategy
import kotlin.math.roundToInt

/**
 * Screens 03 and 04 — everything Replay draws on top of the app under test.
 *
 * Host-agnostic on purpose. Today a preview and an in-app rehearsal screen host it; the
 * `TYPE_APPLICATION_OVERLAY` window that hosts it for real needs three hand-rolled ViewTree owners
 * and is deliberately deferred to spike 3, which also settles open decision #6. Nothing here
 * assumes a `LifecycleOwner` beyond what any composable already needs.
 *
 * The surface never goes translucent and always uses the dark palette: while it floats over someone
 * else's app it has to read as *not part of* that app.
 */
@Composable
fun RecordingOverlay(
    state: RecordingOverlayUiState,
    onEvent: (RecordingOverlayEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier.fillMaxSize()) {
        when (state.mode) {
            OverlayMode.Collapsed -> DraggableBubble(state, onEvent)

            OverlayMode.Expanded -> ExpandedBubble(
                state = state.bubbleState,
                elapsed = state.elapsedLabel,
                stepCount = state.stepCount,
                lastStep = state.lastStepLabel,
                modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp).padding(top = 150.dp),
                onCollapse = { onEvent(RecordingOverlayEvent.Collapsed) },
                onPauseResume = { onEvent(RecordingOverlayEvent.PauseResumeClicked) },
                onAssert = { onEvent(RecordingOverlayEvent.AssertClicked) },
                onStop = { onEvent(RecordingOverlayEvent.StopClicked) },
            )

            OverlayMode.StopConfirm -> {
                ExpandedBubble(
                    state = state.bubbleState,
                    elapsed = state.elapsedLabel,
                    stepCount = state.stepCount,
                    lastStep = state.lastStepLabel,
                    modifier = Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp).padding(top = 150.dp),
                    onCollapse = { onEvent(RecordingOverlayEvent.Collapsed) },
                    onPauseResume = { onEvent(RecordingOverlayEvent.PauseResumeClicked) },
                    onAssert = { onEvent(RecordingOverlayEvent.AssertClicked) },
                    onStop = { onEvent(RecordingOverlayEvent.StopClicked) },
                )
                StopConfirmCard(
                    stepCount = state.stepCount,
                    caseName = state.caseName,
                    onEvent = onEvent,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(horizontal = 16.dp).padding(bottom = 88.dp),
                )
            }

            OverlayMode.PickElement -> PickElementLayer(state, onEvent)
            OverlayMode.ChooseAssertion -> ChooseAssertionLayer(state, onEvent)
        }
    }
}

/**
 * The collapsed bubble follows the finger and snaps to whichever edge it was released nearest.
 * Drag state is local: it is a property of the window position, not of the recording.
 */
@Composable
private fun DraggableBubble(
    state: RecordingOverlayUiState,
    onEvent: (RecordingOverlayEvent) -> Unit,
) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val density = LocalDensity.current
    val bubbleSize = 60.dp
    val margin = 14.dp
    val maxX = with(density) { (maxWidth - bubbleSize - margin).toPx() }
    val maxY = with(density) { (maxHeight - bubbleSize - margin).toPx() }
    val minX = with(density) { margin.toPx() }

    var offsetX by remember { mutableStateOf(maxX) }
    var offsetY by remember { mutableStateOf(with(density) { 210.dp.toPx() }) }

    Box(
        Modifier
            .offset { androidx.compose.ui.unit.IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = {
                        // Snap to the nearer edge so the bubble never floats mid-screen.
                        offsetX = if (offsetX + size.width / 2 < maxX / 2) minX else maxX
                    },
                ) { change, drag ->
                    change.consume()
                    offsetX = (offsetX + drag.x).coerceIn(minX, maxX)
                    offsetY = (offsetY + drag.y).coerceIn(0f, maxY)
                }
            },
    ) {
        CollapsedBubble(
            state = state.bubbleState,
            stepCount = state.stepCount,
            onClick = { onEvent(RecordingOverlayEvent.BubbleTapped) },
        )
    }
}

@Composable
private fun StopConfirmCard(
    stepCount: Int,
    caseName: String,
    onEvent: (RecordingOverlayEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = OverlayColors
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(16.dp))
            .border(1.dp, colors.borderStrong, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        ReplayText("Stop recording?", ReplayTheme.typography.sectionTitle, color = colors.textPrimary)
        ReplayText(
            "$stepCount steps will be saved as “$caseName”. You can keep recording instead.",
            ReplayTheme.typography.bodySmall,
            color = colors.textTertiary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            SecondaryButton(
                label = "Keep going",
                onClick = { onEvent(RecordingOverlayEvent.KeepRecordingClicked) },
                modifier = Modifier.weight(1f),
                height = 44.dp,
                contentColor = colors.textSecondary,
                borderColor = colors.borderStrong,
            )
            Box(Modifier.weight(1f)) {
                SaveCaseButton(onClick = { onEvent(RecordingOverlayEvent.SaveCaseClicked) })
            }
        }
        ReplayText(
            "Discard recording",
            ReplayTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
            color = colors.statusFailedText,
            modifier = Modifier
                .fillMaxWidth()
                .clickable { onEvent(RecordingOverlayEvent.DiscardClicked) },
            textAlign = TextAlign.Center,
        )
    }
}

/** Save is a light-on-dark button here rather than the accent — the accent means "recording". */
@Composable
private fun SaveCaseButton(onClick: () -> Unit) {
    val colors = OverlayColors
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .background(colors.textPrimary, RoundedCornerShape(ReplayTheme.radii.control))
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ReplayText("Save case", ReplayTheme.typography.button, color = colors.background)
    }
}

/**
 * Screen 04a — the app under test is dimmed, taps pick an element instead of being recorded, and
 * the banner says so out loud. Recording of taps is hard-stopped while this is up.
 */
@Composable
private fun PickElementLayer(
    state: RecordingOverlayUiState,
    onEvent: (RecordingOverlayEvent) -> Unit,
) {
    val colors = OverlayColors
    Box(Modifier.fillMaxSize().background(colors.scrim)) {
        state.picked?.let { SelectionRing(it) }

        Row(
            Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 16.dp)
                .padding(top = 60.dp)
                .fillMaxWidth()
                .background(colors.surface, RoundedCornerShape(14.dp))
                .border(1.dp, colors.borderStrong, RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                Modifier.size(26.dp).background(colors.accentSurface, RoundedCornerShape(7.dp)),
                contentAlignment = Alignment.Center,
            ) { AssertMark(colors.accentText) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ReplayText("Tap the element to verify", ReplayTheme.typography.sectionTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(13.5f, androidx.compose.ui.unit.TextUnitType.Sp)), color = colors.textPrimary)
                ReplayText("Taps aren’t recorded while you’re choosing.", ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textTertiary)
            }
            ReplayText(
                "Cancel",
                ReplayTheme.typography.bodySmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                color = colors.statusFailedText,
                modifier = Modifier.clickable { onEvent(RecordingOverlayEvent.PickCancelled) },
            )
        }
    }
}

/** Accent ring plus the identifier the resolver would use, drawn over the candidate element. */
@Composable
private fun SelectionRing(picked: PickedElement) = BoxWithConstraints(Modifier.fillMaxSize()) {
    val colors = OverlayColors
    val top = maxHeight * picked.topFraction
    val height = maxHeight * picked.heightFraction
    Box(
        Modifier
            .padding(horizontal = 14.dp)
            .offset(y = top)
            .fillMaxWidth()
            .height(height)
            .background(colors.accentSurface, RoundedCornerShape(10.dp))
            .border(2.dp, colors.accent, RoundedCornerShape(10.dp)),
    )
    Box(Modifier.offset(y = top + height + 6.dp).padding(start = 14.dp)) {
        MonoTag(picked.label, background = colors.accent, contentColor = colors.onAccent)
    }
}

/** Screen 04b — what to assert about the element that was just picked. */
@Composable
private fun ChooseAssertionLayer(
    state: RecordingOverlayUiState,
    onEvent: (RecordingOverlayEvent) -> Unit,
) {
    val colors = OverlayColors
    Box(Modifier.fillMaxSize().background(colors.scrim)) {
        state.picked?.let { SelectionRing(it) }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(colors.surface, RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .padding(top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SheetHandle(Modifier.align(Alignment.CenterHorizontally))

            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                ReplayText("Add assertion", ReplayTheme.typography.sheetTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(18f, androidx.compose.ui.unit.TextUnitType.Sp)), color = colors.textPrimary)
                state.picked?.let { picked ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .background(colors.surfaceSunken, RoundedCornerShape(9.dp))
                            .border(1.dp, colors.border, RoundedCornerShape(9.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        MonoTag(picked.strategy.chipLabel(), background = colors.accent, contentColor = colors.onAccent)
                        ReplayText(
                            picked.text?.let { "${picked.describedAs} “$it”" } ?: picked.describedAs,
                            ReplayTheme.typography.meta,
                            color = colors.textSecondary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                        )
                        ReplayText("${(picked.confidence * 100).roundToInt()}%", ReplayTheme.typography.tag, color = colors.statusPassedText)
                    }
                }
            }

            Column {
                AssertionOption(
                    choice = AssertionChoice.Visible,
                    selected = state.assertionChoice == AssertionChoice.Visible,
                    title = "Element is visible",
                    body = "Fails if it’s missing or off-screen",
                    onEvent = onEvent,
                )
                AssertionOption(
                    choice = AssertionChoice.Absent,
                    selected = state.assertionChoice == AssertionChoice.Absent,
                    title = "Element is gone",
                    body = "For dismissals and spinners",
                    onEvent = onEvent,
                )
                AssertionOption(
                    choice = AssertionChoice.TextMatches,
                    selected = state.assertionChoice == AssertionChoice.TextMatches,
                    title = "Text matches",
                    body = state.picked?.text.orEmpty(),
                    bodyIsMono = true,
                    onEvent = onEvent,
                )
                AssertionOption(
                    choice = AssertionChoice.Screenshot,
                    selected = state.assertionChoice == AssertionChoice.Screenshot,
                    title = "Screenshot matches",
                    body = "Pixel diff, 2% tolerance",
                    onEvent = onEvent,
                )
                HorizontalRule(color = colors.border)
            }

            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(
                    label = "Cancel",
                    onClick = { onEvent(RecordingOverlayEvent.AssertionCancelled) },
                    modifier = Modifier.weight(1f),
                    height = 50.dp,
                    contentColor = colors.textSecondary,
                    borderColor = colors.borderStrong,
                )
                PrimaryButton(
                    label = "Add as step ${state.stepCount + 1}",
                    onClick = { onEvent(RecordingOverlayEvent.AssertionConfirmed) },
                    modifier = Modifier.weight(1.4f),
                    height = 50.dp,
                )
            }
        }
    }
}

@Composable
private fun AssertionOption(
    choice: AssertionChoice,
    selected: Boolean,
    title: String,
    body: String,
    onEvent: (RecordingOverlayEvent) -> Unit,
    bodyIsMono: Boolean = false,
) {
    val colors = OverlayColors
    Column {
        HorizontalRule(color = colors.border)
        Row(
            Modifier
                .fillMaxWidth()
                .then(if (selected) Modifier.background(colors.accentWash) else Modifier)
                .clickable { onEvent(RecordingOverlayEvent.AssertionChoiceChanged(choice)) }
                .padding(horizontal = 20.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(13.dp),
        ) {
            RadioMark(selected)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                ReplayText(
                    title,
                    ReplayTheme.typography.rowTitle.copy(fontSize = androidx.compose.ui.unit.TextUnit(14.5f, androidx.compose.ui.unit.TextUnitType.Sp)),
                    color = if (selected) colors.textPrimary else colors.textPrimary.copy(alpha = 0.82f),
                )
                if (body.isNotBlank()) {
                    ReplayText(
                        body,
                        if (bodyIsMono) ReplayTheme.typography.meta else ReplayTheme.typography.bodySmall,
                        color = if (selected) colors.textTertiary else colors.textDisabled,
                    )
                }
            }
        }
    }
}

@Composable
private fun RadioMark(selected: Boolean, size: Dp = 20.dp) {
    val colors = OverlayColors
    Box(
        Modifier
            .size(size)
            .border(2.dp, if (selected) colors.accent else colors.borderStrong, androidx.compose.foundation.shape.CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Box(Modifier.size(size / 2).background(colors.accent, androidx.compose.foundation.shape.CircleShape))
        }
    }
}

// ─────────────────────────────── previews ───────────────────────────────

private val pickedTotal = PickedElement(
    strategy = MatchStrategy.ByResourceId,
    describedAs = "id/order_total",
    text = "$128.40",
    confidence = 0.98f,
    topFraction = 0.32f,
    heightFraction = 0.056f,
    label = "TextView · id/order_total",
)

private val baseState = RecordingOverlayUiState(
    bubbleState = BubbleState.Recording,
    elapsedLabel = "02:47",
    stepCount = 14,
    lastStepLabel = "Tap “Add to cart”",
    caseName = "Guest checkout — card payment",
)

@Preview(name = "3a · collapsed", widthDp = 360, heightDp = 780)
@Composable
private fun CollapsedPreview() = ReplayTheme(darkTheme = true) {
    MockAppUnderTest { RecordingOverlay(baseState, {}) }
}

@Preview(name = "3b · expanded + stop confirm", widthDp = 360, heightDp = 780)
@Composable
private fun StopConfirmPreview() = ReplayTheme(darkTheme = true) {
    MockAppUnderTest { RecordingOverlay(baseState.copy(mode = OverlayMode.StopConfirm), {}) }
}

@Preview(name = "4a · pick element", widthDp = 360, heightDp = 780)
@Composable
private fun PickPreview() = ReplayTheme(darkTheme = true) {
    MockAppUnderTest {
        RecordingOverlay(baseState.copy(mode = OverlayMode.PickElement, picked = pickedTotal), {})
    }
}

@Preview(name = "4b · assertion type", widthDp = 360, heightDp = 780)
@Composable
private fun AssertionPreview() = ReplayTheme(darkTheme = true) {
    MockAppUnderTest {
        RecordingOverlay(baseState.copy(mode = OverlayMode.ChooseAssertion, picked = pickedTotal), {})
    }
}

/** A stand-in for the app under test, so the overlay is judged against a light host, as in life. */
@Composable
private fun MockAppUnderTest(overlay: @Composable () -> Unit) = Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFFFFFFF))) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Glyph.ArrowBack(androidx.compose.ui.graphics.Color(0xFF8B909A))
            ReplayText("Checkout", ReplayTheme.typography.sectionTitle, color = androidx.compose.ui.graphics.Color(0xFF1A1C20))
        }
        HorizontalRule(color = androidx.compose.ui.graphics.Color(0xFFEDEEF1))
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(2) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .background(androidx.compose.ui.graphics.Color(0xFFF2F3F6), RoundedCornerShape(10.dp)),
                )
            }
        }
    }
    overlay()
}
