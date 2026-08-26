package com.replay.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.replay.core.designsystem.theme.ReplayText
import com.replay.core.designsystem.theme.ReplayTheme
import com.replay.domain.model.MatchStrategy
import kotlin.math.roundToInt

/**
 * How a step matched, and how safely.
 *
 * The confidence meter is three bars rather than a percentage alone, because the number only means
 * something relative to the strategy: a coordinate match is a warning by definition even at 90%.
 */
@Composable
fun SelectorChip(
    strategy: MatchStrategy,
    value: String,
    confidence: Float,
    modifier: Modifier = Modifier,
) {
    val colors = ReplayTheme.colors
    val tone = when (strategy) {
        MatchStrategy.ByResourceId -> colors.statusPassedText
        MatchStrategy.ByContentDesc -> colors.statusPassedText
        MatchStrategy.ByText -> colors.statusHealedText
        MatchStrategy.ByCoordinates -> colors.statusFailedText
    }
    val shape = RoundedCornerShape(9.dp)
    Row(
        modifier
            .fillMaxWidth()
            .background(colors.surfaceSunken, shape)
            .border(1.dp, if (strategy == MatchStrategy.ByCoordinates) colors.statusFailedBorder else colors.border, shape)
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        MonoTag(text = strategy.chipLabel(), background = tone, contentColor = colors.onAccent)
        ReplayText(value, ReplayTheme.typography.meta, color = colors.textPrimary.copy(alpha = 0.82f), modifier = Modifier.weight(1f), maxLines = 1)
        ConfidenceMeter(confidence = confidence, tone = tone)
    }
}

fun MatchStrategy.chipLabel(): String = when (this) {
    MatchStrategy.ByResourceId -> "BY ID"
    MatchStrategy.ByContentDesc -> "BY DESC"
    MatchStrategy.ByText -> "BY TEXT"
    MatchStrategy.ByCoordinates -> "BY COORD"
}

/** Short form used inside a step row: ID / DESC / TEXT / COORD. */
fun MatchStrategy.shortLabel(): String = chipLabel().removePrefix("BY ").trim()

@Composable
fun ConfidenceMeter(confidence: Float, tone: Color, modifier: Modifier = Modifier) {
    val filled = when {
        confidence >= 0.85f -> 3
        confidence >= 0.55f -> 2
        else -> 1
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            repeat(3) { index ->
                Box(
                    Modifier
                        .size(3.dp, 9.dp)
                        .background(
                            if (index < filled) tone else ReplayTheme.colors.borderStrong,
                            RoundedCornerShape(1.dp),
                        ),
                )
            }
        }
        ReplayText("${(confidence * 100).roundToInt()}%", ReplayTheme.typography.tag, color = tone)
    }
}

/** Filled mono micro-tag: "BY ID", "MATCH 71%", "TEXT". */
@Composable
fun MonoTag(
    text: String,
    modifier: Modifier = Modifier,
    background: Color = ReplayTheme.colors.surfaceSunken,
    contentColor: Color = ReplayTheme.colors.textTertiary,
) = Box(
    modifier.background(background, RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
) {
    ReplayText(text, ReplayTheme.typography.tag, color = contentColor, maxLines = 1)
}

/** Device profile badge. Warns in the healed tone when the profile is not the recorded one. */
@Composable
fun DeviceBadge(
    text: String,
    modifier: Modifier = Modifier,
    mismatch: Boolean = false,
) {
    val colors = ReplayTheme.colors
    val tone = if (mismatch) colors.statusHealedText else colors.textSecondary
    val shape = RoundedCornerShape(ReplayTheme.radii.pill)
    Row(
        modifier
            .height(26.dp)
            .then(if (mismatch) Modifier.background(colors.statusHealedWash, shape) else Modifier)
            .border(1.dp, if (mismatch) colors.statusHealedBorder else colors.border, shape)
            .padding(horizontal = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Glyph.Device(color = tone)
        ReplayText(text, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = tone, maxLines = 1)
    }
}

/** Outlined mono fact used in the report header: "1m 12s", "Pixel 7 · A14". */
@Composable
fun FactChip(text: String, modifier: Modifier = Modifier) = Box(
    modifier
        .border(1.dp, ReplayTheme.colors.border, RoundedCornerShape(5.dp))
        .padding(horizontal = 7.dp, vertical = 4.dp),
) {
    ReplayText(text, ReplayTheme.typography.tag.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = ReplayTheme.colors.textTertiary, maxLines = 1)
}
