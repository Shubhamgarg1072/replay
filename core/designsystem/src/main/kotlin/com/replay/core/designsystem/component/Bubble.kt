package com.replay.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.TextUnitType
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.theme.OverlayColors
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme

/** What the bubble is currently doing. Drives its icon and its border. */
enum class BubbleState { Recording, Paused, Replaying }

/**
 * The only Replay surface visible while another app is in front, so it never goes translucent:
 * a solid surface, a 1dp edge, and 44dp minimum targets in the expanded card.
 *
 * The bubble always renders on the dark palette regardless of the host app's theme — it has to read
 * as *not part of* the app under test.
 */
@Composable
fun CollapsedBubble(
    state: BubbleState,
    stepCount: Int,
    modifier: Modifier = Modifier,
    badgeBorderColor: Color = OverlayColors.background,
    onClick: () -> Unit = {},
) {
    val colors = OverlayColors
    Box(modifier.size(60.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(48.dp)
                .background(colors.surface, CircleShape)
                .border(
                    1.dp,
                    if (state == BubbleState.Replaying) colors.accent.copy(alpha = 0.5f) else colors.borderStrong,
                    CircleShape,
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            when (state) {
                BubbleState.Recording -> PulsingDot(colors.recordingDot, size = 13.dp, pulsing = true)
                BubbleState.Paused -> Glyph.Pause(colors.statusHealedText, height = 12.dp)
                BubbleState.Replaying -> Glyph.Spinner(colors.accent, colors.accent.copy(alpha = 0.25f), size = 20.dp)
            }
        }
        if (stepCount > 0) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
                    .background(colors.accent, CircleShape)
                    .border(2.dp, badgeBorderColor, CircleShape)
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                ReplayText(
                    stepCount.toString(),
                    ReplayTheme.typography.tag.copy(fontSize = TextUnit(11f, TextUnitType.Sp)),
                    color = colors.onAccent,
                )
            }
        }
    }
}

/** Expanded bubble: timer, step count, last step, and the three controls. */
@Composable
fun ExpandedBubble(
    state: BubbleState,
    elapsed: String,
    stepCount: Int,
    lastStep: String?,
    modifier: Modifier = Modifier,
    onCollapse: () -> Unit = {},
    onPauseResume: () -> Unit = {},
    onAssert: () -> Unit = {},
    onStop: () -> Unit = {},
) {
    val colors = OverlayColors
    Column(
        modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(ReplayTheme.radii.bubble))
            .border(1.dp, colors.borderStrong, RoundedCornerShape(ReplayTheme.radii.bubble))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            PulsingDot(
                color = if (state == BubbleState.Paused) colors.statusHealed else colors.recordingDot,
                size = 9.dp,
                pulsing = state == BubbleState.Recording,
            )
            ReplayText(
                elapsed,
                ReplayTheme.typography.numeric.copy(
                    fontSize = TextUnit(20f, TextUnitType.Sp),
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                ),
                color = colors.textPrimary,
            )
            Box(Modifier.size(1.dp, 18.dp).background(colors.borderStrong))
            ReplayText("$stepCount steps", ReplayTheme.typography.numeric, color = colors.textSecondary)
            Box(Modifier.weight(1f))
            Box(Modifier.size(24.dp).clickable(onClick = onCollapse), contentAlignment = Alignment.Center) {
                Glyph.Chevron(colors.textDisabled, Glyph.ChevronDirection.Down, size = 14.dp)
            }
        }
        if (lastStep != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ReplayText("last", ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = colors.textDisabled)
                ReplayText(lastStep, ReplayTheme.typography.bodySmall, color = colors.textTertiary, maxLines = 1)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            BubbleControl(
                modifier = Modifier.weight(1f),
                label = if (state == BubbleState.Paused) "Resume" else "Pause",
                tone = colors.textSecondary,
                borderColor = colors.borderStrong,
                background = Color.Transparent,
                onClick = onPauseResume,
            ) {
                if (state == BubbleState.Paused) {
                    Glyph.Play(colors.textPrimary, size = 10.dp)
                } else {
                    Glyph.Pause(colors.textPrimary, height = 11.dp)
                }
            }
            BubbleControl(
                modifier = Modifier.weight(1f),
                label = "Assert",
                tone = colors.accentText,
                borderColor = colors.accentBorder,
                background = colors.accentSurface,
                onClick = onAssert,
            ) { AssertMark(colors.accentText) }
            BubbleControl(
                modifier = Modifier.weight(1f),
                label = "Stop",
                tone = colors.statusFailedText,
                borderColor = colors.statusFailedBorder,
                background = colors.statusFailedWash,
                onClick = onStop,
            ) { Glyph.Stop(colors.statusFailedText, size = 10.dp) }
        }
    }
}

@Composable
private fun BubbleControl(
    label: String,
    tone: Color,
    borderColor: Color,
    background: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(ReplayTheme.radii.control)
    Column(
        modifier
            .height(48.dp)
            .background(background, shape)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon()
        ReplayText(label, ReplayTheme.typography.tag.copy(fontSize = TextUnit(10.5f, TextUnitType.Sp), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = tone)
    }
}
